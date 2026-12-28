package com.reborn.shinobicore.ko;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.ko.ata.AtaManager;
import com.reborn.shinobicore.util.FichierDiffere;
import com.reborn.shinobicore.util.ModeDeJeu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The central KO registry.
 *
 * <p>Owns the {@link KoState} table, the persistence file
 * ({@code ko-state.yml}), and the ticker. Since lot KO-2
 * (docs/gameplay/KO_ET_MORT_RP.md) a KO has two phases:
 * <ol>
 *   <li><b>À terre</b> ({@link KoState.Phase#DOWNED}, HP cause only) — the
 *       body crawls (forced swimming pose, no jump), whispers, can call for
 *       help ({@code /aide}). Any new hit, or the timer
 *       ({@code ko.a-terre-secondes}), knocks the player out.</li>
 *   <li><b>Inconscient</b> ({@link KoState.Phase#UNCONSCIOUS}) — the body
 *       lies pinned, still sees (darkness, not blindness), whispers and uses
 *       {@code /me}. At the end of the timer ({@code ko.inconscient-secondes}) an HP-cause KO stays
 *       unconscious and {@code /hopital} is offered (repatriation to the village hospital at the HP floor). A chakra-cause KO
 *       still wakes on the spot.</li>
 * </ol>
 *
 * <p>Every HP-cause wake hands the character to the {@link AtaManager}
 * (PainRP / FearRP state, lot KO-3): {@code PLEINE} after the hospital,
 * {@code ALLEGEE} when someone healed the body on site.
 *
 * <p>Note: {@link #isKo} stays true in both phases, so every existing gate
 * (jutsu, mobility, combat, inventory) keeps blocking a downed player.
 */
public final class KoManager implements com.reborn.shinobicore.api.KoService {

    /** Minimum 5-minute KO floor before auto-wake can fire when the
     *  KO was triggered by HP loss (took a killing blow). Overridden by
     *  {@code ko.inconscient-secondes}. */
    public static final long MIN_KO_MILLIS_HP     = 5L * 60L * 1000L;
    /** Shorter 3-minute floor (2 minutes + 60 seconds) when the KO
     *  was triggered by chakra exhaustion. Fainting from chakra fatigue
     *  is less catastrophic than near-death from a sword blow, so the
     *  body recovers faster. */
    public static final long MIN_KO_MILLIS_CHAKRA = (2L * 60L + 60L) * 1000L;

    /** HP restored on a HP-cause auto-wake. Chakra is left untouched. */
    public static final double AUTO_WAKE_HP        = 20.0;
    /** Chakra restored on a chakra-cause auto-wake. HP is left untouched. */
    public static final double AUTO_WAKE_CHAKRA    = 50.0;

    /** Heal-revive trigger: HP must reach max(maxHealth * 0.01, 100). */
    public static final double HEAL_REVIVE_PCT     = 0.01;
    public static final double HEAL_REVIVE_FLOOR   = 100.0;

    /** Window during which a hit counts as "part of the fight" that
     *  dropped the victim (FearRP protagonists). */
    private static final long ATTACKER_WINDOW_MILLIS = 60_000L;

    private final ShinobiCore plugin;
    private final File         file;
    /** Écrit {@link #file} hors du fil principal. */
    private final FichierDiffere ecriture;
    private final NamespacedKey noJumpKey;

    /** playerId → KoState. Concurrent because the auto-save ticker
     *  runs on async + main; reads can happen from chat / GUI clicks
     *  on either side. */
    private final Map<UUID, KoState> active = new ConcurrentHashMap<>();

    /** victim → (attacker → last hit millis). Feeds {@link KoState#attackers()}. */
    private final Map<UUID, Map<UUID, Long>> recentHits = new ConcurrentHashMap<>();

    /** playerId → wall-clock millis at which a freshly-revived player
     *  becomes eligible for the chakra-zero KO scan again. Without
     *  this, an auto-wake at chakra=50 could be re-KO'd the very next
     *  tick if anything (mobility consumption, an Iryō technique
     *  bug, race) drops chakra back below threshold before the player
     *  can react. 10-second floor matches the title-card visibility
     *  window so the wake actually feels like waking up. */
    private final Map<UUID, Long> reviveGraceUntil = new ConcurrentHashMap<>();
    public static final long REVIVE_GRACE_MILLIS = 10_000L;

    private BukkitTask ticker;

    /* Tunables (ko.* in config.yml). */
    private boolean downedEnabled = true;
    private long    downedMillis = 45_000L;
    private long    unconsciousHpMillis = MIN_KO_MILLIS_HP;
    private long    hospitalOfferMillis = 120_000L;
    private double  floorPct = 0.30;

    public KoManager(ShinobiCore plugin) {
        this.plugin = plugin;
        this.file   = new File(plugin.getDataFolder(), "ko-state.yml");
        this.ecriture = new FichierDiffere(plugin, "ko-state.yml");
        this.noJumpKey = new NamespacedKey(plugin, "ko_no_jump");
    }

    /* ============================================================ lifecycle */

    public void start() {
        reloadConfig();
        load();
        if (ticker != null) ticker.cancel();
        // 1-second resolution is plenty for effects refresh, action
        // bar text, and pin-to-lock-location enforcement.
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stop() {
        if (ticker != null) { ticker.cancel(); ticker = null; }
        // Arrêt du serveur : tous les minuteurs sont figés (le KO ne s'écoule pas pendant l'arrêt).
        long now = System.currentTimeMillis();
        for (KoState st : active.values()) st.pause(now);
        ecriture.fermer(contenu());
    }

    public void reloadConfig() {
        var cfg = plugin.getConfig();
        downedEnabled       = cfg.getBoolean("ko.a-terre", true);
        downedMillis        = Math.max(5, cfg.getLong("ko.a-terre-secondes", 45)) * 1000L;
        unconsciousHpMillis = Math.max(10, cfg.getLong("ko.inconscient-secondes", 300)) * 1000L;
        hospitalOfferMillis = Math.max(0, cfg.getLong("ko.hopital-propose-apres", 120)) * 1000L;
        floorPct            = Math.max(0.01, Math.min(1.0, cfg.getDouble("ko.plancher-pct", 0.30)));
    }

    /** Fraction of max HP that rest can restore and the hospital wakes you at. */
    public double floorPct() { return floorPct; }

    /* ----------------------------------------------------------- persistence */

    private void load() {
        active.clear();
        if (!file.isFile()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("ko");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                UUID pid = UUID.fromString(key);
                UUID cid = UUID.fromString(s.getString("character", ""));
                KoState.Cause cause;
                try { cause = KoState.Cause.valueOf(s.getString("cause", "HP")); }
                catch (IllegalArgumentException ex) { cause = KoState.Cause.HP; }
                long start = s.getLong("start", System.currentTimeMillis());
                long blind = s.getLong("blind-until", start + minKoMillisFor(cause));
                Location loc = KoState.parseLoc(
                        s.getString("loc.world", ""),
                        s.getDouble("loc.x"), s.getDouble("loc.y"), s.getDouble("loc.z"),
                        (float) s.getDouble("loc.yaw"), (float) s.getDouble("loc.pitch"));
                if (loc == null) continue;
                KoState st = new KoState(pid, cid, cause, start, blind, loc);
                KoState.Phase phase;
                try { phase = KoState.Phase.valueOf(s.getString("phase", "UNCONSCIOUS")); }
                catch (IllegalArgumentException ex) { phase = KoState.Phase.UNCONSCIOUS; }
                st.setPhase(phase, s.getLong("phase-start", start));
                st.setHospitalOffered(s.getBoolean("hospital-offered", false));
                // Minuteur figé (déconnexion, arrêt) ; une ligne d'avant ce champ est figée au chargement.
                st.pause(s.getLong("paused-at", System.currentTimeMillis()));
                for (String a : s.getStringList("attackers")) {
                    try { st.attackers().add(UUID.fromString(a)); } catch (IllegalArgumentException ignored) { }
                }
                active.put(pid, st);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Skipping malformed KO row '" + key + "'.");
            }
        }
    }

    /** Prépare le texte ici (fil principal) et le confie à l'écriture de fond : une mise à terre n'attend pas le disque. */
    public void save() {
        ecriture.ecrire(contenu());
    }

    private String contenu() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (KoState st : active.values()) {
            // Tombé sans personnage (/kill ou vide sur l'écran de sélection) : pas de ligne, elle serait refusée à la relecture.
            if (st.characterId() == null) continue;
            String key = "ko." + st.playerId();
            cfg.set(key + ".character",   st.characterId().toString());
            cfg.set(key + ".cause",       st.cause().name());
            cfg.set(key + ".start",       st.startMillis());
            cfg.set(key + ".blind-until", st.blindUntil());
            cfg.set(key + ".phase",       st.phase().name());
            cfg.set(key + ".phase-start", st.phaseStartMillis());
            cfg.set(key + ".hospital-offered", st.hospitalOffered());
            if (st.isPaused()) cfg.set(key + ".paused-at", st.pausedAt());
            List<String> atk = new ArrayList<>();
            for (UUID a : st.attackers()) atk.add(a.toString());
            cfg.set(key + ".attackers", atk);
            Location l = st.lockLocation();
            cfg.set(key + ".loc.world", l.getWorld().getName());
            cfg.set(key + ".loc.x",     l.getX());
            cfg.set(key + ".loc.y",     l.getY());
            cfg.set(key + ".loc.z",     l.getZ());
            cfg.set(key + ".loc.yaw",   l.getYaw());
            cfg.set(key + ".loc.pitch", l.getPitch());
        }
        return cfg.saveToString();
    }

    /** Cooldown floor in millis for the cause that produced this KO. */
    public static long minKoMillisFor(KoState.Cause cause) {
        return cause == KoState.Cause.CHAKRA
                ? MIN_KO_MILLIS_CHAKRA : MIN_KO_MILLIS_HP;
    }

    /** Duration of the unconscious phase for this KO. */
    private long unconsciousMillisFor(KoState.Cause cause) {
        return cause == KoState.Cause.CHAKRA ? MIN_KO_MILLIS_CHAKRA : unconsciousHpMillis;
    }

    /* --------------------------------------------------------------- queries */

    public boolean isKo(UUID playerId)         { return active.containsKey(playerId); }
    public KoState getKo(UUID playerId)        { return active.get(playerId); }
    public Collection<KoState> all()           { return active.values(); }

    public boolean isDowned(UUID playerId) {
        KoState st = active.get(playerId);
        return st != null && st.isDowned();
    }

    /** Duel consenti : compte à rebours ou techniques interdites — see {@link com.reborn.shinobicore.duel.DuelService}. */
    @Override
    public String techniqueDenial(UUID playerId) {
        if (isOutOfPlay(playerId)) return "Mode staff : aucune technique.";
        // Étape 2 d'ETATS_JOUEUR : la matrice répond pour tout (gel, mort, porté, étourdi, garde, duel, prison,
        // menottes, entrave…) ; les anciens tests ci-dessous ne servent que de repli si le service est absent.
        // Correctifs urgents (ETATS_JOUEUR §9 étape 0) : gel, mort, cinématique, porté / tenu, étourdi, garde.
        String v = com.reborn.shinobicore.etat.Verrous.technique(playerId);
        if (v != null) return v;
        return plugin.duels() != null ? plugin.duels().techniqueDenial(playerId) : null;
    }

    /** Kit de mobilité refusé (KO, douleur / ATA, gel, étourdi, garde, porté…) — see {@link com.reborn.shinobicore.etat.Verrous#mobilite}. */
    @Override
    public String mobilityDenial(UUID playerId) {
        return com.reborn.shinobicore.etat.Verrous.mobilite(playerId);
    }

    /** Téléportation demandée par le joueur refusée (évasion) — see {@link com.reborn.shinobicore.etat.Verrous#teleportation}. */
    @Override
    public String teleportDenial(UUID playerId) {
        return com.reborn.shinobicore.etat.Verrous.teleportation(playerId);
    }

    /** Mode staff (hors mode animation) : aucune mécanique RP — see {@link com.reborn.shinobicore.staff.outils.ModeStaff}. */
    @Override
    public boolean isOutOfPlay(UUID playerId) {
        var o = plugin.outilsStaff();
        return o != null && o.mode().horsJeu(playerId);
    }

    /** ATA (PainRP / FearRP) — see {@link AtaManager} — ou douleur (PV sous le seuil, {@link DouleurManager}) :
     *  mêmes interdits côté ShinobiAbilities (techniques, kit de mobilité, course de chakra). */
    @Override
    public boolean isImpaired(UUID playerId) {
        return (plugin.ata() != null && plugin.ata().isImpaired(playerId))
                || (plugin.douleur() != null && plugin.douleur().isInPain(playerId));
    }

    /**
     * Déconnexion d'un joueur KO : son minuteur est figé et reprendra à son retour, sur le même personnage (décision du
     * 14/10 : se déconnecter à terre n'évite plus l'achèvement ; la demande de RPK reste en attente).
     */
    public void pauseOffline(UUID playerId) {
        KoState st = active.get(playerId);
        if (st == null) return;
        st.pause(System.currentTimeMillis());
        save();
    }

    /** Remember who hit whom, so a KO knows its protagonists. */
    public void recordHit(UUID victim, UUID attacker) {
        if (victim == null || attacker == null || victim.equals(attacker)) return;
        recentHits.computeIfAbsent(victim, k -> new ConcurrentHashMap<>())
                .put(attacker, System.currentTimeMillis());
    }

    /* --------------------------------------------------------------- enter */

    /** Put a player into the KO state.
     *
     *  @param player  the now-unconscious player
     *  @param charId  the character they were incarnating at the moment
     *                 of the KO; used so injuries land on the right
     *                 character even if the player swaps later
     *  @param cause   what dropped them — HP starts "à terre", chakra
     *                 faints straight away
     *  @return the freshly-created state, or the existing one if the
     *          player was already KO (no double-entry).
     */
    public KoState enterKo(Player player, UUID charId, KoState.Cause cause) {
        return enterKo(player, charId, cause, false);
    }

    /**
     * @param direct vrai = inconscient tout de suite, sans phase à terre (agonie) ni Volonté — une exécution sur
     *               un personnage en douleur ({@link #executeToKo}).
     */
    public KoState enterKo(Player player, UUID charId, KoState.Cause cause, boolean direct) {
        return enterKo(player, charId, cause, direct, c -> false);
    }

    /**
     * @param blessure pose sur le personnage la blessure du coup, une fois le KO en place ; vrai si elle l'a changé. Elle
     *                 passe par ici pour que le personnage ne soit enregistré qu'une fois par mise à terre.
     */
    KoState enterKo(Player player, UUID charId, KoState.Cause cause, boolean direct,
                    Predicate<ShinobiCharacter> blessure) {
        if (player == null) return null;
        KoState existing = active.get(player.getUniqueId());
        if (existing != null) {
            ShinobiCharacter deja = plugin.characters().getActive(player.getUniqueId());
            if (deja != null && blessure.test(deja)) plugin.characterRepository().save(deja);
            return existing;
        }
        // Étape 4 d'ETATS_JOUEUR : l'entrée en KO s'annonce au service des états — un plugin peut s'y opposer
        // (EtatChangeEvent annulé : le bijū sauve son hôte, §10 n° 30). null = refusé, rien n'a changé.
        var etats = plugin.etats();
        if (etats != null) {
            boolean versTerre = !direct && cause == KoState.Cause.HP && downedEnabled
                    && (plugin.volonte() == null || !plugin.volonte().skipDowned(charId));
            var r = etats.transition(player, com.reborn.shinobicore.api.etat.Couche.VITAL,
                    versTerre ? "A_TERRE" : "INCONSCIENT",
                    com.reborn.shinobicore.api.etat.Source.systeme(cause == KoState.Cause.CHAKRA ? "chakra à 0"
                            : direct ? "exécution" : "coup mortel"), null);
            if (r == com.reborn.shinobicore.api.etat.Resultat.VETO) return null;
        }
        if (plugin.douleur() != null) plugin.douleur().clear(player);

        // Notify addon plugins (ShinobiAbilities) before the KO effects
        // land, so the jutsu picker can restore the hotbar and any
        // in-flight incantation is cancelled. See KoEnterEvent javadoc.
        plugin.getServer().getPluginManager().callEvent(
                new com.reborn.shinobicore.event.KoEnterEvent(player, charId, cause));

        ShinobiCharacter c = plugin.characters().getActive(player.getUniqueId());
        boolean changed = c != null && worsenInjuries(c);
        try {
            KoState st = knockDown(player, charId, cause, direct);
            if (c != null && blessure.test(c)) changed = true;
            return st;
        } finally {
            // Une seule sauvegarde par mise à terre ; en finally : l'aggravation reste enregistrée si la suite échoue.
            if (changed) plugin.characterRepository().save(c);
        }
    }

    /** Worsen every pre-existing injury one tier. The KO that put
     *  the character down also stresses the healing tissues — old
     *  bruises bloom into hematomas, faible plaies tear back open,
     *  etc. URGENT can't go higher so it stays. We also reset the
     *  heal cooldown to 0 since the injury is fresh again at its
     *  new severity. New injuries from THIS hit are added AFTER
     *  (see {@code blessure}), so they keep their natural starting
     *  severity.
     *
     *  @return vrai si le personnage a changé */
    private static boolean worsenInjuries(ShinobiCharacter c) {
        boolean changed = false;
        for (com.reborn.shinobicore.ko.injury.Injury inj : c.injuries()) {
            if (inj.hidden()) continue;
            com.reborn.shinobicore.ko.injury.Severity worse =
                    inj.severity().upgrade();
            if (worse != inj.severity()) {
                inj.setSeverity(worse);
                inj.setNextHealableMillis(0L);
                changed = true;
            }
        }
        // After upgrading, run the merge pass — what used to be
        // 5 Faible Hématome on a part is now 5 Moyen, which can
        // collapse into 1 Important and possibly trigger a hidden
        // Os cassé.
        if (com.reborn.shinobicore.ko.injury.InjuryMerger
                .mergeAll(c.injuries())) changed = true;
        return changed;
    }

    /** Installe le KO : état, effets, annonces, journal, {@code ko-state.yml}. */
    private KoState knockDown(Player player, UUID charId, KoState.Cause cause, boolean direct) {
        long now = System.currentTimeMillis();
        Location lock = player.getLocation().clone();
        KoState st = new KoState(player.getUniqueId(), charId, cause, now,
                now + minKoMillisFor(cause), lock);
        Map<UUID, Long> hits = recentHits.remove(player.getUniqueId());
        if (hits != null) {
            hits.forEach((attacker, t) -> {
                if (now - t <= ATTACKER_WINDOW_MILLIS) st.attackers().add(attacker);
            });
        }
        boolean downed = !direct && cause == KoState.Cause.HP && downedEnabled
                && (plugin.volonte() == null || !plugin.volonte().skipDowned(charId));
        st.setPhase(downed ? KoState.Phase.DOWNED : KoState.Phase.UNCONSCIOUS, now);
        active.put(player.getUniqueId(), st);

        // A KO during an ATA aggravates it (KO-3).
        if (plugin.ata() != null && charId != null) plugin.ata().onKnockedDown(charId);

        applyKoEffects(player);

        if (downed && plugin.volonte() != null) plugin.volonte().offer(player, charId);
        if (downed && !modEvent(player, KoHudSync.EV_A_TERRE)) {
            player.showTitle(Title.title(
                    Component.text("À terre", NamedTextColor.DARK_RED, TextDecoration.BOLD),
                    Component.text("Tu peux encore ramper…", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(200),
                            Duration.ofSeconds(2),
                            Duration.ofMillis(800))));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.8f, 0.6f);
        } else if (!downed) {
            showUnconsciousTitle(player);
        }

        StringBuilder by = new StringBuilder();
        for (UUID a : st.attackers()) {
            Player ap = Bukkit.getPlayer(a);
            if (ap != null) by.append(by.length() == 0 ? "par " : ", ").append(KoJournal.who(plugin, ap));
        }
        KoJournal.log(plugin, player, downed ? "Agonie (à terre)" : cause == KoState.Cause.CHAKRA
                ? "Inconscient (chakra)" : direct ? "Inconscient (exécuté)" : "Inconscient", by.toString());
        save();
        return st;
    }

    /**
     * Exécution d'un personnage en douleur (menu d'interaction, ou {@code /execution forcer} pour le staff) :
     * il tombe <b>inconscient</b> sur-le-champ, sans agonie ni Volonté. Ce n'est pas une mort : la mort RP passe
     * toujours par un RPK validé.
     *
     * @param killer l'exécuteur, ou null (staff)
     */
    public boolean executeToKo(Player killer, Player victim) {
        if (victim == null || isKo(victim.getUniqueId())) return false;
        ShinobiCharacter c = plugin.characters().getActive(victim.getUniqueId());
        if (c == null) return false;
        if (killer != null) recordHit(victim.getUniqueId(), killer.getUniqueId());
        plugin.porter().releaseAllInvolving(victim.getUniqueId());
        victim.setHealth(Math.max(0.5, Math.min(1.0, victim.getHealth())));
        c.setCurrentHp(victim.getHealth());
        enterKo(victim, c.id(), KoState.Cause.HP, true);
        return true;
    }

    /** À terre → inconscient (timer écoulé, ou nouveau coup reçu). */
    public void knockOut(UUID playerId) {
        KoState st = active.get(playerId);
        if (st == null || !st.isDowned()) return;
        st.setPhase(KoState.Phase.UNCONSCIOUS, System.currentTimeMillis());
        // The body stops where it lost consciousness.
        Player p = Bukkit.getPlayer(playerId);
        if (p != null) {
            st.setLockLocation(p.getLocation().clone());
            applyKoEffects(p);
            showUnconsciousTitle(p);
            KoJournal.log(plugin, p, "Inconscient", "fin de l'agonie");
        }
        save();
    }

    private void showUnconsciousTitle(Player player) {
        if (modEvent(player, KoHudSync.EV_KO)) return;
        player.showTitle(Title.title(
                Component.text("KO", NamedTextColor.DARK_RED, TextDecoration.BOLD),
                Component.text("Vous perdez connaissance.", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(300),
                        Duration.ofSeconds(2),
                        Duration.ofMillis(800))));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.6f, 0.5f);
    }

    /* --------------------------------------------------------------- exit */

    /** Wake a KO player. Asymmetric by cause:
     *  <ul>
     *    <li>{@code HP}     — sets HP to {@code hp}, leaves chakra
     *        exactly where it was at KO entry.</li>
     *    <li>{@code CHAKRA} — sets chakra to {@code chakra}, leaves
     *        HP exactly where it was. (HP can be zero / very low if
     *        you also took damage during KO; that's fine, you crawl
     *        out hurt but conscious.)</li>
     *  </ul>
     *  Either way, the chakra-zero scan is silenced for
     *  {@link #REVIVE_GRACE_MILLIS} so the wake doesn't immediately
     *  re-KO the player on the next tick.
     *
     *  <p>Called by heal-revive, techniques (bijuu cloak…) and staff:
     *  an HP-cause wake here means someone treated the body on site, so
     *  the character leaves with a light ATA.
     */
    /** KO-5 : QTE « Volonté » réussi — debout en second souffle, PV au minimum, ATA allégée. */
    public void rise(UUID playerId, double hp) {
        wake(playerId, KoState.Cause.HP, hp, 0, AtaManager.Level.ALLEGEE,
                KoHudSync.EV_RELEVE, "Second souffle", "Tu te relèves… mais ton corps est à bout.");
    }

    public void revive(UUID playerId, KoState.Cause cause,
                       double hp, double chakra) {
        wake(playerId, cause, hp, chakra, AtaManager.Level.ALLEGEE,
                KoHudSync.EV_REVEIL, "Réveil", "Vous reprenez conscience.");
    }

    /** Backwards-compat shim — picks the cause from the live KO row
     *  if any, otherwise defaults to HP. */
    public void revive(UUID playerId, double hp, double chakra) {
        KoState st = active.get(playerId);
        KoState.Cause c = st != null ? st.cause() : KoState.Cause.HP;
        revive(playerId, c, hp, chakra);
    }

    private void wake(UUID playerId, KoState.Cause cause, double hp, double chakra,
                      AtaManager.Level ataLevel, byte event, String title, String subtitle) {
        KoState st = active.remove(playerId);
        if (st == null) return;
        Player p = Bukkit.getPlayer(playerId);
        if (p != null) {
            clearKoEffects(p);
            ShinobiCharacter c = plugin.characters().getActive(playerId);
            switch (cause) {
                case HP -> {
                    if (c != null) {
                        c.setCurrentHp(Math.min(hp, c.maxHp()));
                    }
                    p.setHealth(Math.max(0.5, Math.min(hp, p.getMaxHealth())));
                    // Chakra: deliberately untouched.
                }
                case CHAKRA -> {
                    if (c != null) {
                        c.chakra().setCurrent(Math.min(chakra, c.chakra().max()));
                    }
                    // HP: deliberately untouched. The player's Bukkit
                    // attribute already reflects whatever HP they had
                    // when they fainted; no need to write it.
                }
            }
            // Drop the carry mount if any.
            if (p.getVehicle() != null) p.leaveVehicle();
            // Suppress the chakra-zero re-KO scan for a few seconds so
            // mobility consumption / async health attribute jitter
            // can't punt us straight back into KO before the player
            // even sees the wake-up title card.
            reviveGraceUntil.put(playerId,
                    System.currentTimeMillis() + REVIVE_GRACE_MILLIS);
            if (!modEvent(p, event)) p.showTitle(Title.title(
                    Component.text(title, NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text(subtitle, NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(300),
                            Duration.ofSeconds(3),
                            Duration.ofMillis(800))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_BREATH, 0.8f, 0.8f);
            KoJournal.log(plugin, p, title, String.format("PV %.0f/%.0f%s", p.getHealth(), p.getMaxHealth(),
                    cause == KoState.Cause.HP && ataLevel != null ? " · ATA " + ataLevel.name().toLowerCase() : ""));
        }
        // PainRP / FearRP after a blow — not after chakra fatigue.
        if (cause == KoState.Cause.HP && ataLevel != null && plugin.ata() != null
                && st.characterId() != null) {
            plugin.ata().apply(st.characterId(), playerId, st.attackers(), ataLevel);
        }
        save();
    }

    /** Fin du KO sans soin (ou {@code /hopital}) : réveil à l'hôpital du
     *  village, PV au plancher, ATA pleine. */
    public boolean hospitalize(UUID playerId) {
        KoState st = active.get(playerId);
        Player p = Bukkit.getPlayer(playerId);
        if (st == null || p == null) return false;
        ShinobiCharacter c = plugin.characters().getActive(playerId);
        String village = c != null ? c.village() : "";
        // 1. premier lit libre de l'hôpital du village ; 2. entrée de la zone hôpital ;
        // 3. ancien point /hopital set ; 4. spawn du monde.
        // Prison (ETATS_JOUEUR §10 n° 4, décision du 14/10 n° 8) : un détenu se réveille à l'infirmerie de la prison,
        // c'est-à-dire dans la zone de sa peine — jamais à l'hôpital du village (ce serait une évasion).
        var peine = plugin.etats() != null ? plugin.etats().peine(playerId) : null;
        com.reborn.shinobicore.ko.zone.TrainingZone prisonZ = peine != null && peine.zone() != null && plugin.trainingZones() != null
                ? plugin.trainingZones().get(peine.zone()) : null;
        HospitalBeds.Bed bed = prisonZ == null && plugin.beds() != null ? plugin.beds().claim(village, playerId) : null;
        Location dest = bed != null ? bed.location() : prisonZ != null ? entrance(prisonZ) : null;
        boolean onBed = bed != null;
        if (dest == null && plugin.beds() != null) {
            var hz = plugin.beds().hospitalFor(village);
            if (hz != null) dest = entrance(hz);
        }
        if (dest == null && plugin.hospitals() != null) dest = plugin.hospitals().locationFor(village);
        if (dest == null) dest = p.getWorld().getSpawnLocation();
        plugin.porter().releaseAllInvolving(playerId);
        double hp = Math.max(1.0, p.getMaxHealth() * floorPct);
        wake(playerId, KoState.Cause.HP, hp, 0, AtaManager.Level.PLEINE,
                KoHudSync.EV_HOPITAL, "Hôpital", "On t'a ramené à l'hôpital. Tu es encore très faible.");
        dest.setYaw(p.getLocation().getYaw());
        p.teleport(onBed ? dest.clone().add(0, 0.15, 0) : dest);
        // Allongé dans le lit (posture RP, se relève en s'accroupissant).
        if (onBed && plugin.posture() != null && !plugin.posture().isPosed(p)) plugin.posture().toggleLay(p);
        return true;
    }

    /** Point d'arrivée dans une zone hôpital sans lit libre : centre de la zone, premier sol libre. */
    private static Location entrance(com.reborn.shinobicore.ko.zone.TrainingZone z) {
        org.bukkit.World w = Bukkit.getWorld(z.world());
        if (w == null) return null;
        int cx = (z.minX() + z.maxX()) / 2, cz = (z.minZ() + z.maxZ()) / 2;
        for (int y = z.minY(); y < z.maxY(); y++) {
            if (w.getBlockAt(cx, y, cz).getType().isSolid()
                    && !w.getBlockAt(cx, y + 1, cz).getType().isSolid()
                    && !w.getBlockAt(cx, y + 2, cz).getType().isSolid()) {
                return new Location(w, cx + 0.5, y + 1, cz + 0.5);
            }
        }
        return new Location(w, cx + 0.5, z.minY() + 1, cz + 0.5);
    }

    /** Check whether a heal pushed this player past the wake threshold.
     *  Called by {@code KoListener.onRegain}. Threshold is
     *  {@code max(maxHealth * 0.01, 100)} per the design brief — a
     *  healer must raise the body above that line.
     *
     *  <p>Heal-revive only restores HP (the stat the healer just bumped);
     *  chakra is preserved. This applies to both HP-cause and
     *  chakra-cause KOs — receiving a heal-revive on a chakra-cause
     *  KO simply means a medic stitched you up while you were
     *  fainted from chakra fatigue, which is fine and lore-consistent. */
    public void checkHealRevive(Player p) {
        if (p == null) return;
        if (!isKo(p.getUniqueId())) return;
        double threshold = Math.max(p.getMaxHealth() * HEAL_REVIVE_PCT,
                HEAL_REVIVE_FLOOR);
        if (p.getHealth() >= threshold) {
            revive(p.getUniqueId(), KoState.Cause.HP,
                    p.getHealth(), 0 /* chakra ignored on HP cause */);
        }
    }

    /* --------------------------------------------------------------- ticker */

    private void tick() {
        long now = System.currentTimeMillis();

        // Chakra-zero check: any online player whose active character
        // has hit 0 chakra goes down immediately. We skip players
        // already KO, players with no active character, and players
        // still inside their post-revive grace window.
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (active.containsKey(p.getUniqueId())) continue;
            Long graceEnd = reviveGraceUntil.get(p.getUniqueId());
            if (graceEnd != null) {
                if (now < graceEnd) continue;
                reviveGraceUntil.remove(p.getUniqueId());
            }
            ShinobiCharacter c = plugin.characters().getActive(p.getUniqueId());
            if (c == null) continue;
            if (c.chakra().current() <= 0.0001 && c.chakra().max() > 0.0) {
                chakraCollapse(p, c);
            }
        }

        for (KoState st : active.values()) {
            Player p = Bukkit.getPlayer(st.playerId());
            // Hors ligne : le minuteur est figé (filet de sécurité derrière pauseOffline).
            if (p == null) { st.pause(now); continue; }
            if (st.isPaused()) {
                // Reprise au retour, une fois le même personnage repris (pas pendant l'écran de sélection).
                if (!canResume(p, st)) continue;
                st.resume(now);
                applyKoEffects(p);
                save();
            }

            if (st.isDowned()) {
                long left = st.phaseStartMillis() + downedMillis - now;
                if (left <= 0) {
                    knockOut(st.playerId());
                    continue;
                }
                applyKoEffects(p);
                if (!modded(p)) p.sendActionBar(Component.text(
                        String.format("À terre — %d s · tu peux ramper",
                                left / 1000L + 1), NamedTextColor.RED));
                continue;
            }

            // Pin to lock location unless being carried (in which case
            // PorterManager keeps the body riding the carrier).
            if (!st.isBeingCarried() && p.getVehicle() == null) {
                Location cur = p.getLocation();
                Location lock = st.lockLocation();
                if (cur.getWorld().equals(lock.getWorld())
                        && cur.distanceSquared(lock) > 0.05) {
                    p.teleport(lock);
                }
            }

            // Refresh effects so they never blink between ticks.
            applyKoEffects(p);

            long elapsed = now - st.phaseStartMillis();
            long total = unconsciousMillisFor(st.cause());

            // HP : 5 min d'inconscience, puis on RESTE inconscient et /hopital est proposé (pas de rapatriement auto).
            if (st.cause() == KoState.Cause.HP && !st.hospitalOffered() && elapsed >= total) {
                st.setHospitalOffered(true);
                p.sendMessage(Component.text("Personne ne vient ? ", NamedTextColor.GRAY)
                        .append(Component.text("[Se laisser emmener à l'hôpital]",
                                        NamedTextColor.GOLD, TextDecoration.BOLD)
                                .clickEvent(ClickEvent.runCommand("/hopital"))
                                .hoverEvent(HoverEvent.showText(Component.text(
                                        "Tu te réveilleras à l'hôpital, très affaibli (ATA).",
                                        NamedTextColor.GRAY)))));
            }

            if (elapsed >= total && st.cause() == KoState.Cause.CHAKRA) {
                wake(st.playerId(), st.cause(), AUTO_WAKE_HP, AUTO_WAKE_CHAKRA, null,
                        KoHudSync.EV_REVEIL, "Réveil", "Vous reprenez conscience.");
                continue; // Don't paint the actionbar after a wake.
            }

            // Actionbar countdown.
            long remaining = Math.max(0, (total - elapsed) / 1000L);
            String label = st.cause() == KoState.Cause.CHAKRA
                    ? "Épuisement chakra" : "Inconscient";
            String hint = st.cause() == KoState.Cause.HP && st.hospitalOffered()
                    ? " · /hopital pour être emmené" : "";
            if (!modded(p)) p.sendActionBar(Component.text(
                    String.format("%s — %d:%02d · tu peux chuchoter et /me%s",
                            label, remaining / 60, remaining % 60, hint),
                    NamedTextColor.DARK_GRAY));
        }
    }

    /**
     * <b>Le seul chemin</b> vers un KO par le chakra (scan à 0 et effondrement de l'épuisement,
     * {@link com.reborn.shinobicore.chakra.ExhaustionManager}) — avant, les deux chemins n'avaient pas les mêmes
     * exceptions (ETATS_JOUEUR §2.4 n° 10). Exceptions : déjà KO, grâce après un réveil, mode staff (rien), duel
     * (défaite), terrain d'entraînement (défaite).
     *
     * @return vrai si le joueur est tombé KO
     */
    public boolean chakraCollapse(Player p, ShinobiCharacter c) {
        if (p == null || c == null || active.containsKey(p.getUniqueId())) return false;
        Long graceEnd = reviveGraceUntil.get(p.getUniqueId());
        if (graceEnd != null && System.currentTimeMillis() < graceEnd) return false;
        if (isOutOfPlay(p.getUniqueId())) return false;
        if (plugin.duels() != null && plugin.duels().onChakraOut(p)) return false;
        if (plugin.trainingZones().isTraining(p)) {
            plugin.trainingZones().defeat(p, true);
            return false;
        }
        return enterKo(p, c.id(), KoState.Cause.CHAKRA) != null;
    }

    /** Le minuteur figé peut-il reprendre : joueur hors de l'écran de sélection, sur le personnage tombé KO. */
    private boolean canResume(Player p, KoState st) {
        if (plugin.characterSelect() != null && plugin.characterSelect().isSelecting(p.getUniqueId())) return false;
        ShinobiCharacter c = plugin.characters().getActive(p.getUniqueId());
        return c != null && (st.characterId() == null || st.characterId().equals(c.id()));
    }

    /** Durée de la phase en cours (à terre ou inconscient), pour l'affichage. */
    public long phaseMillis(KoState st) {
        return st.isDowned() ? downedMillis : unconsciousMillisFor(st.cause());
    }

    private boolean modded(Player p) {
        return plugin.koHud() != null && plugin.koHud().modded(p);
    }

    /** Titre stylisé côté mod ; false = client sans mod, garder le titre vanilla. */
    private boolean modEvent(Player p, byte kind) {
        return plugin.koHud() != null && plugin.koHud().event(p, kind);
    }

    /** Re-apply KO effects on the player. Runs on every tick + on
     *  every fresh entry / after a respawn (since respawn clears
     *  potion effects). */
    public void applyKoEffects(Player p) {
        if (p == null || !p.isOnline()) return;
        KoState st = active.get(p.getUniqueId());
        boolean downed = st != null && st.isDowned();
        // Darkness instead of blindness: the body still sees, the vision pulses.
        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS,
                60, 0, true, false, false));
        // À terre : lent mais mobile. Inconscient : paralysé. Depuis l'étape 5 d'ETATS_JOUEUR, l'applicateur des états
        // pose la vitesse (×0,7 / 0) et le saut (0) d'après la matrice ; la lenteur vanilla ne reste qu'en repli.
        boolean applicateur = com.reborn.shinobicore.etat.Applicateur.actif();
        if (!applicateur) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                40, downed ? 1 : 6, true, false, false));
        // Crawl on the ground / lie unconscious.
        if (!p.isInsideVehicle() && (plugin.corps() == null || !plugin.corps().isHeld(p.getUniqueId()))) {
            Pose want = downed ? Pose.SWIMMING : Pose.SLEEPING;
            if (p.getPose() != want) p.setPose(want, true);
        }
        AttributeInstance jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (!applicateur && jump != null && jump.getModifier(noJumpKey) == null) {
            jump.addTransientModifier(new AttributeModifier(noJumpKey, -1.0,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
        // Mode de jeu normal : pas de vol pour sortir du KO.
        if (p.getGameMode() == GameMode.CREATIVE
                || p.getGameMode() == GameMode.SPECTATOR) {
            p.setGameMode(ModeDeJeu.rendu(null));
        }
    }

    private void clearKoEffects(Player p) {
        // Seulement les effets du KO (rafraîchis, 2-3 s) : une lenteur d'ATA, un étourdi ou l'écran noir du staff
        // restent (ETATS_JOUEUR §2.4 n° 6).
        com.reborn.shinobicore.util.Effets.retirerSiSien(p, PotionEffectType.DARKNESS, 0, 60);
        com.reborn.shinobicore.util.Effets.retirerSiSien(p, PotionEffectType.BLINDNESS, 0, 60);
        com.reborn.shinobicore.util.Effets.retirerSiSien(p, PotionEffectType.SLOWNESS, 1, 40);
        com.reborn.shinobicore.util.Effets.retirerSiSien(p, PotionEffectType.SLOWNESS, 6, 40);
        p.setPose(Pose.STANDING, false);
        AttributeInstance jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.removeModifier(noJumpKey);
    }

    /** Force-clear KO state (used by the Poste de garde and on shutdown if
     *  a staff member chooses to wipe a stale row). */
    public void forceClear(UUID playerId) {
        active.remove(playerId);
        Player p = Bukkit.getPlayer(playerId);
        if (p != null) clearKoEffects(p);
        save();
    }

    /* --------------------------------------------------------------- access */

    /** Snapshot map (immutable, for logs / debug). */
    public Map<UUID, KoState> snapshot() {
        return new LinkedHashMap<>(active);
    }
}
