package com.reborn.shinobicombat.combat;

import com.reborn.shinobicombat.net.CombatChannel;
import com.reborn.shinobicore.api.CharacterService;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.KoService;
import com.reborn.shinobicore.combat.CombatServiceImpl;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cœur du taïjutsu — <b>incrément 2</b> : combos M1 (4 coups + finition
 * « pyramid ») et garde M2 (blocage). Le serveur reste autoritaire ; les dégâts
 * passent par le pipeline ShinobiCore (armure, KO, sync HP) via
 * l'{@link EntityDamageByEntityEvent} vanilla.
 *
 * <p><b>M1</b> (chaque coup mêlée d'un joueur ayant un personnage actif) :
 * <ol>
 *   <li>Refuse si KO ; porte de stamina (anti-spam).</li>
 *   <li>Combo 0→1→2→3 dans une fenêtre de {@link #COMBO_WINDOW_MS} ; dégâts
 *       {@code 3/4/6/8}. Sur la finition (index 3, « pyramid ») : projection
 *       + hitstun.</li>
 *   <li>Broadcast anim (1/2/3/4) aux clients proches, damage indicator aux deux
 *       joueurs, stamina à l'attaquant.</li>
 * </ol>
 *
 * <p><b>M2 = garde</b> (kind=2 BLOCK ON / kind=3 BLOCK OFF sur
 * {@code reborn:combatin}) : tant qu'un joueur bloque, les coups reçus sont
 * atténués de {@link #BLOCK_REDUCTION} et drainent {@link #GUARD_DRAIN} de
 * stamina. Stamina à zéro → <b>guard break</b> (stun + fin de garde). Anims
 * 5 (block on) / 6 (block off) diffusées aux clients proches.
 */
public final class CombatListener implements Listener, PluginMessageListener {

    // --- M1 (combo) ---------------------------------------------------------
    /** Coût stamina d'un M1 — anti-spam. */
    private static final double M1_STAMINA_COST = 18.0;
    /** Dégâts par palier de combo (index 0→3 ; index 3 = finition « pyramid »). */
    private static final double[] M1_COMBO_DAMAGE = {3.0, 4.0, 6.0, 8.0};
    /** Longueur du combo (paliers). */
    private static final int COMBO_LENGTH = M1_COMBO_DAMAGE.length;
    /** Index du coup finisher (dernier palier). */
    private static final int FINISHER_INDEX = COMBO_LENGTH - 1;
    /** Fenêtre max entre deux coups pour enchaîner le combo (ms). */
    private static final long COMBO_WINDOW_MS = 1200L;
    /** Poussée horizontale de la finition M1 (gros recul). */
    private static final double FINISHER_KB_H = 1.15;
    /** Composante verticale de la poussée de finition M1. */
    private static final double FINISHER_KB_Y = 0.42;
    /** Durée de l'étourdi de la finition M1, en ticks (décision du 14/10 : étourdi = immobile total, 1 à 2 s). */
    private static final int FINISHER_HITSTUN_TICKS = 20;

    // --- M2 (garde / blocage) ----------------------------------------------
    /** Fraction de dégâts absorbée par la garde (0.7 → la victime encaisse 30 %). */
    private static final double BLOCK_REDUCTION = 0.7;
    /** Stamina drainée à chaque coup bloqué. */
    private static final double GUARD_DRAIN = 25.0;
    /** Durée de l'étourdi de guard break, en ticks (2 s). */
    private static final int GUARD_BREAK_STUN_TICKS = 40;

    // --- parade TIMÉE (façon Sekiro) ---------------------------------------
    /** Fenêtre après le DÉBUT de garde pendant laquelle un coup encaissé est PARÉ
     *  (deflect) au lieu d'être simplement bloqué. Presser clic droit pile à l'impact
     *  = parade ; maintenir au-delà = garde normale (chip). */
    private static final long PARRY_WINDOW_MS = 320L;
    /** Étourdi infligé à l'ATTAQUANT paré (ticks, 1,5 s) — son ouverture critique. */
    private static final int PARRY_ATTACKER_STUN_TICKS = 30;
    /** Recul infligé à l'attaquant paré (repoussé en arrière). */
    private static final double PARRY_ATTACKER_KB = 0.55;
    /** Stamina rendue à la victime qui pare proprement (récompense de skill). */
    private static final double PARRY_STAMINA_REFUND = 15.0;

    // --- recul + slow À CHAQUE coup encaissé (non bloqué / non paré) --------
    /** Recul horizontal d'un coup normal (petit — feel « impact » sans envol). */
    private static final double HIT_KB_H = 0.24;
    /** Composante verticale d'un coup normal. */
    private static final double HIT_KB_Y = 0.08;
    /** Durée du slow léger d'un coup normal (ticks). */
    private static final int HIT_SLOW_TICKS = 5;
    /** Amplificateur du slow léger d'un coup normal. */
    private static final int HIT_SLOW_AMP = 2;

    // --- finition de combo (« pyramid ») : gros slow + petit stun + particules
    /** Durée du GROS slow de finition (ticks) — la cible est visiblement ralentie. */
    private static final int FINISHER_SLOW_TICKS = 18;
    /** Amplificateur du gros slow de finition. */
    private static final int FINISHER_SLOW_AMP = 3;

    // --- sons de combat (joués côté serveur à la position de la victime) ----
    /** Son d'impact normal (M1 non-finisher, non bloqué). */
    private static final String SOUND_HIT = "reborn:combat.hit";
    /** Son d'impact « fort » — garde touchée ou finition du combo. */
    private static final String SOUND_HIT_STRONG = "reborn:combat.hit_strong";
    /** Pitch du finisher (index 3). */
    private static final float FINISHER_PITCH = 0.95f;

    // --- dash (déplacement directionnel) -----------------------------------
    /** Cooldown entre deux dashs, par joueur (ms). */
    private static final long DASH_COOLDOWN_MS = 7000L;
    /** Coût stamina d'un dash — élevé (le PvP ne doit pas reposer que sur le dash). */
    private static final double DASH_COST = 35.0;
    /** Vitesse horizontale du dash (burst court, pas un envol). */
    private static final double DASH_SPEED = 1.3;
    /** Composante verticale (petit hop) du dash. */
    private static final double DASH_UP = 0.35;

    // --- saut chakra (leap vertical/directionnel) --------------------------
    /** Recharge de l'ancien saut chakra (ms), partagée avec le saut chargé ({@link SautCharge}). */
    private static final long CHAKRA_JUMP_COOLDOWN_MS = 35000L;
    /** Magnitude horizontale max (anti-cheat) — {@code sqrt(vx²+vz²)} clampé à ça. */
    private static final double CHAKRA_JUMP_MAX_HORIZONTAL = 5.0;
    /** Composante verticale min (anti-cheat). */
    private static final double CHAKRA_JUMP_MIN_VY = -0.2;
    /** Composante verticale max (anti-cheat). */
    private static final double CHAKRA_JUMP_MAX_VY = 3.0;

    // --- keriox dash (avancée orientée pitch) ------------------------------
    /** Cooldown entre deux keriox dashs, par joueur (ms) — sans coût stamina. */
    private static final long KERIOX_DASH_COOLDOWN_MS = 10000L;
    /** Magnitude horizontale max (anti-cheat) — {@code sqrt(vx²+vz²)} clampé à ça. */
    private static final double KERIOX_DASH_MAX_H = 3.0;
    /** Composante verticale min (anti-cheat). */
    private static final double KERIOX_DASH_MIN_VY = -0.5;
    /** Composante verticale max (anti-cheat). */
    private static final double KERIOX_DASH_MAX_VY = 2.0;

    // --- dodge (esquive latérale/arrière) ----------------------------------
    /** Cooldown entre deux esquives, par joueur (ms) — sans coût stamina. */
    private static final long DODGE_COOLDOWN_MS = 2500L;
    /** Magnitude horizontale max (anti-cheat) — {@code sqrt(vx²+vz²)} clampé à ça. */
    private static final double DODGE_MAX_H = 2.0;
    /** Composante verticale min (anti-cheat). */
    private static final double DODGE_MIN_VY = -0.3;
    /** Composante verticale max (anti-cheat). */
    private static final double DODGE_MAX_VY = 0.6;

    // --- commun -------------------------------------------------------------
    /** Amplificateur SLOWNESS commun aux hitstun / guard break. */
    private static final int SLOWNESS_AMP = 6;
    /** Rayon de diffusion des anims aux clients proches (blocs). */
    private static final double ANIM_BROADCAST_RANGE = 32.0;

    private final Plugin plugin;
    private final CharacterService characters;
    private final KoService ko; // peut être null si le service n'est pas exposé
    private final StaminaManager stamina;
    /** Stats (optionnelles) : scaling du M1 par Taïjutsu / Kenjutsu. */
    private final com.reborn.shinobicore.api.StatsService stats;
    /** Attribution (optionnelle) : distingue un vrai coup d'un dégât de sort. */
    private final com.reborn.shinobicore.api.CastAttribution attribution;

    // État de combo par attaquant.
    private final Map<UUID, Integer> comboIndex = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHitMs = new ConcurrentHashMap<>();
    // Joueurs en garde (M2 maintenu).
    private final Set<UUID> blocking = ConcurrentHashMap.newKeySet();
    // Instant (ms) du début de garde par joueur → fenêtre de parade timée.
    private final Map<UUID, Long> blockStartMs = new ConcurrentHashMap<>();
    // Dernier dash par joueur (cooldown).
    private final Map<UUID, Long> lastDashMs = new ConcurrentHashMap<>();
    // Dernier saut chakra par joueur (cooldown).
    // Dernier keriox dash par joueur (cooldown).
    private final Map<UUID, Long> lastKerioxDashMs = new ConcurrentHashMap<>();
    // Dernière esquive par joueur (cooldown).
    private final Map<UUID, Long> lastDodgeMs = new ConcurrentHashMap<>();
    // Fin de l'étourdissement par joueur (ms epoch) — cf. isStunned.
    private final Map<UUID, Long> stunnedUntil = new ConcurrentHashMap<>();
    // Sacoche (surcharge), résolue au premier besoin.
    private com.reborn.shinobicore.api.InventoryService inventory;
    /** Service des états de ShinobiCore (ETATS_JOUEUR, 17/10), résolu paresseusement ; null = repli. */
    private com.reborn.shinobicore.api.EtatService etats;
    private long etatsCherche;
    /** Verrou de garde après une garde brisée (ETATS_JOUEUR §5.1) : pas de nouvelle garde avant cette date. */
    private final Map<UUID, Long> gardeVerrou = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long GARDE_VERROU_MS = 1000L;
    /** Saut chargé décidé par le serveur (lot 5, étape A), posé par {@link #lierSaut}. */
    private SautCharge saut;
    /** Immobilité serveur (modificateurs nommés, transitoires : rien dans le NBT, et le Kai ne les retire pas). */
    private final NamespacedKey cleEtourdiVitesse, cleEtourdiSaut, cleGardeVitesse, cleGardeSaut;

    public CombatListener(Plugin plugin, CharacterService characters, KoService ko, StaminaManager stamina,
                          com.reborn.shinobicore.api.StatsService stats,
                          com.reborn.shinobicore.api.CastAttribution attribution) {
        this.plugin = plugin;
        this.characters = characters;
        this.ko = ko;
        this.stamina = stamina;
        this.stats = stats;
        this.attribution = attribution;
        this.cleEtourdiVitesse = new NamespacedKey(plugin, "etourdi_vitesse");
        this.cleEtourdiSaut = new NamespacedKey(plugin, "etourdi_saut");
        this.cleGardeVitesse = new NamespacedKey(plugin, "garde_vitesse");
        this.cleGardeSaut = new NamespacedKey(plugin, "garde_saut");
    }

    /** Où les M1 et la garde de Reborn vivent encore ({@code m1.mode}). */
    private M1Mode m1 = M1Mode.MUR;
    /** Dernier « dégaine d'abord » par joueur (un message toutes les 3 s au plus). */
    private final Map<UUID, Long> avisM1 = new ConcurrentHashMap<>();

    public void m1(M1Mode mode) { this.m1 = mode; }

    public M1Mode m1() { return m1; }

    /** Les coups et la garde de Reborn valent-ils pour ce joueur, là où il est ? */
    boolean m1Permis(Player p) {
        return m1.permis(p.hasMetadata("reborn_mur") || p.hasMetadata("reborn_mur_bond"));
    }

    /** Branche le saut chargé (kinds 8 à 10 de {@code reborn:combatin}). */
    public void lierSaut(SautCharge s) { this.saut = s; }

    // ------------------------------------------------------------------ M1 --

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent e) {
        // Uniquement les coups mêlée directs (pas projectiles/jutsu).
        DamageCause cause = e.getCause();
        if (cause != DamageCause.ENTITY_ATTACK && cause != DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (!(e.getDamager() instanceof Player attacker)) return;
        if (!(e.getEntity() instanceof LivingEntity victim)) return;

        // Un dégât de TECHNIQUE (mechanic MythicMobs / sort MagicSpells lancé par le
        // joueur) ressemble à un coup de poing (ENTITY_ATTACK, damager = joueur). Seul
        // un vrai swing est un M1 : le reste appartient à la technique, que
        // ShinobiCore scale par les stats — sinon un katon lancé katana en main
        // devenait un « M1 » à 3 dégâts qui mangeait l'endurance.
        if (attribution != null && !attribution.isGenuineMelee(e)) return;

        // Combat RP uniquement : l'attaquant doit avoir un personnage actif.
        var attackerChar = characters.getActive(attacker.getUniqueId());
        if (attackerChar == null) return;

        // EN PARADE ON NE TAPE PAS : un joueur qui garde (touche C) ne porte aucun
        // coup. On annule le coup mêlée tant qu'il est en garde.
        if (blocking.contains(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        // ÉTOURDI : immobile total, ne frappe pas (décision du 14/10, ETATS_JOUEUR §2.4 n° 7).
        if (isStunned(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Taïjutsu (MAINS NUES) et KENJUTSU (arme tranchante) partagent le même moteur
        // de coups : combo M1 + coût d'endurance + dégâts (« mêmes coups que le taï »
        // pour le kenjutsu, pour l'instant). L'anim reste distincte côté client (poing
        // à mains nues, swing katana en EmoteCraft). Avec un AUTRE objet en main
        // (parchemin, pilule, item Nexo…), le M1 n'entre pas en combat mêlée — le
        // clic sert à cet objet.
        Material held = attacker.getInventory().getItemInMainHand().getType();
        boolean autreObjet = !held.isAir() && !isKenjutsuWeapon(held);

        // Hors mur, les coups sont ceux du moteur d'armes (RebornCombat) : ce clic vanilla ne blesse aucun joueur, quel que
        // soit l'objet tenu. Contre un animal, un mannequin ou un décor, le coup vanilla reste ce qu'il est.
        if (!m1Permis(attacker)) {
            if (victim instanceof Player) {
                e.setCancelled(true);
                long now = System.currentTimeMillis();
                Long dernier = avisM1.get(attacker.getUniqueId());
                if (!autreObjet && (dernier == null || now - dernier > 3000L)) {
                    avisM1.put(attacker.getUniqueId(), now);
                    attacker.sendActionBar(Component.text("Prends d'abord un style de combat.", NamedTextColor.GRAY));
                }
            }
            return;
        }
        if (autreObjet) return;

        // Un joueur KO ne frappe pas ; un staff en mode staff non plus (et ne se fait pas frapper).
        if (ko != null && (ko.isOutOfPlay(attacker.getUniqueId()) || ko.isOutOfPlay(victim.getUniqueId()))) {
            e.setCancelled(true);
            return;
        }
        if (ko != null && ko.isKo(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Porte de stamina — anti-spam.
        if (!stamina.tryConsume(attacker.getUniqueId(), M1_STAMINA_COST)) {
            e.setCancelled(true);
            attacker.sendActionBar(Component.text("Stamina épuisée", NamedTextColor.RED));
            CombatChannel.sendStamina(plugin, attacker, stamina.get(attacker.getUniqueId()), stamina.max(attacker.getUniqueId()));
            return;
        }

        // Avance l'état de combo.
        int index = advanceCombo(attacker.getUniqueId());
        // Dégâts M1 = base du palier × (1 + 0,08 × eff(Taïjutsu)) à mains nues,
        // × eff(Kenjutsu) armé (SPEC_STATS_SERVICE §1.3) — levier melee.per-point.
        boolean armed = !held.isAir();
        double damage = stats == null ? M1_COMBO_DAMAGE[index]
                : stats.meleeDamage(attackerChar.id(), M1_COMBO_DAMAGE[index], armed);

        // Dégâts de base Reborn — le reste du pipeline ShinobiCore s'applique.
        e.setDamage(damage);
        if (attribution != null) attribution.markScaled(e); // déjà scalé ici

        boolean finisher = index == FINISHER_INDEX;

        // La victime garde-t-elle ce coup ? (capturé AVANT maybeBlock, qui peut
        // rompre la garde sur guard break).
        boolean guarded = victim instanceof Player pvGuard
                && (ko == null || !ko.isKo(pvGuard.getUniqueId()))
                && blocking.contains(pvGuard.getUniqueId());

        // ---- PARADE TIMÉE (Sekiro) : garde démarrée dans la fenêtre → deflect ----
        if (guarded && parade((Player) victim)) {
            handleParry(attacker, (Player) victim, e);
            CombatChannel.sendStamina(plugin, attacker, stamina.get(attacker.getUniqueId()), stamina.max(attacker.getUniqueId()));
            return;
        }

        // ---- Garde (fenêtre de parade dépassée) : atténuation + drain, éventuel guard break ----
        double dealt = maybeBlock(victim, damage, e);

        // Anim de coup (1/2/3/4) aux clients proches, attaquant inclus.
        CombatChannel.sendAnim(plugin, nearbyPlayers(attacker),
                attacker.getEntityId(), (byte) (index + 1));
        // Stamina de l'attaquant.
        CombatChannel.sendStamina(plugin, attacker, stamina.get(attacker.getUniqueId()), stamina.max(attacker.getUniqueId()));

        coup = new CoupM1(e, attacker, victim, guarded, finisher, dealt, estKo(victim));
    }

    /** Un M1 au mur dont le sort n'est pas encore connu : la victime peut encore l'esquiver ou le parer avec son style. */
    private record CoupM1(EntityDamageByEntityEvent e, Player attacker, LivingEntity victim, boolean guarded,
                          boolean finisher, double dealt, boolean dejaKo) { }

    private CoupM1 coup;

    private boolean estKo(LivingEntity e) {
        return ko != null && e instanceof Player p && ko.isKo(p.getUniqueId());
    }

    /**
     * Ce que subit la victime (recul, étourdi, lenteur, bruit, chiffre) n'arrive que si le coup a porté : tous les
     * autres ont décidé (parade ou esquive d'un style, duel). Le coup qui met KO est annulé, lui aussi a porté.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onMeleePorte(EntityDamageByEntityEvent e) {
        CoupM1 c = coup;
        if (c == null || c.e() != e) return;
        coup = null;
        LivingEntity victim = c.victim();
        boolean tombe = !c.dejaKo() && estKo(victim);
        if (e.isCancelled() && !tombe) return;

        if (c.finisher()) {
            // ---- Finition (« pyramid ») : gros recul + petit stun + gros slow + particules ----
            applyKnockback(c.attacker(), victim, FINISHER_KB_H, FINISHER_KB_Y);
            // étourdi (immobile total, 1 s) — sauf si la victime garde : la garde l'encaisse (réduction + endurance)
            if (!c.guarded() && !tombe) applyHitstun(victim, FINISHER_HITSTUN_TICKS);
            // Gros slow qui prend le relais APRÈS le stun (SLOWNESS ne s'empile pas :
            // on programme le slow doux pour la fin du stun).
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> applyPotionSlow(victim, FINISHER_SLOW_TICKS, FINISHER_SLOW_AMP),
                    FINISHER_HITSTUN_TICKS);
            spawnImpactParticles(victim, true);
        } else if (!c.guarded()) {
            // ---- Coup NON gardé et non-finition : petit recul + slow léger à chaque coup ----
            applyKnockback(c.attacker(), victim, HIT_KB_H, HIT_KB_Y);
            applyPotionSlow(victim, HIT_SLOW_TICKS, HIT_SLOW_AMP);
        }

        // Son d'impact — joué à la position de la victime pour les joueurs proches.
        playHitSound(victim, c.guarded(), c.finisher());

        // Damage indicator : attaquant + victime (si joueur) — reflète les dégâts réels.
        CombatChannel.sendHit(plugin, c.attacker(), victim.getEntityId(), c.dealt());
        if (victim instanceof Player pv) CombatChannel.sendHit(plugin, pv, victim.getEntityId(), c.dealt());
    }

    /** La garde de ce joueur vient-elle d'être levée (fenêtre {@link #PARRY_WINDOW_MS}) ? */
    private boolean parade(Player victim) {
        Long bs = blockStartMs.get(victim.getUniqueId());
        return bs != null && System.currentTimeMillis() - bs <= PARRY_WINDOW_MS;
    }

    /**
     * Parade timée réussie : la victime a pressé la garde dans la fenêtre
     * {@link #PARRY_WINDOW_MS}. Coup annulé (ni dégât, ni recul du jeu), l'attaquant est repoussé +
     * stun (ouverture critique), son combo est brisé, et la victime récupère un peu
     * de stamina. Flash + son côté clients.
     */
    private void handleParry(Player attacker, Player victim, EntityDamageByEntityEvent e) {
        e.setCancelled(true);

        // Repousse l'attaquant (à l'opposé de la victime) + stun.
        applyKnockback(victim, attacker, PARRY_ATTACKER_KB, 0.15);
        applyHitstun(attacker, PARRY_ATTACKER_STUN_TICKS);

        // Combo de l'attaquant brisé.
        comboIndex.remove(attacker.getUniqueId());
        lastHitMs.remove(attacker.getUniqueId());

        // Récompense de skill : un peu de stamina rendue à la victime.
        double refunded = stamina.refund(victim.getUniqueId(), PARRY_STAMINA_REFUND);
        CombatChannel.sendStamina(plugin, victim, refunded, stamina.max(victim.getUniqueId()));

        // Feedback client + particules + son de deflect « métallique ».
        CombatChannel.sendParry(plugin, victim, CombatChannel.PARRY_ROLE_SUCCESS);
        CombatChannel.sendParry(plugin, attacker, CombatChannel.PARRY_ROLE_BROKEN);
        // Coup de garde du défenseur, vu par les joueurs proches (le défenseur le joue lui-même à TYPE_PARRY).
        CombatChannel.sendAnim(plugin, nearbyPlayers(victim), victim.getEntityId(), CombatChannel.ANIM_PARRY);
        spawnImpactParticles(victim, true);
        victim.getWorld().playSound(victim.getLocation(), org.bukkit.Sound.BLOCK_ANVIL_LAND,
                SoundCategory.PLAYERS, 0.5f, 1.9f);
    }

    /**
     * Si {@code victim} est un joueur en garde : atténue les dégâts de l'event,
     * draine sa stamina et déclenche un guard break si elle tombe à 0. Retourne
     * les dégâts effectivement encaissés (pour le damage indicator).
     */
    private double maybeBlock(LivingEntity victim, double incoming, EntityDamageByEntityEvent e) {
        if (!(victim instanceof Player pv)) return incoming;
        UUID vid = pv.getUniqueId();
        // Un joueur KO ne garde pas.
        if (ko != null && ko.isKo(vid)) {
            stopBlocking(pv, false);
            return incoming;
        }
        if (!blocking.contains(vid)) return incoming;

        double reduced = incoming * (1.0 - BLOCK_REDUCTION);
        e.setDamage(reduced);

        double remaining = stamina.drain(vid, GUARD_DRAIN);
        CombatChannel.sendStamina(plugin, pv, remaining, stamina.max(pv.getUniqueId()));

        if (remaining <= 0.0) {
            // Guard break : fin de garde forcée + stun.
            stopBlocking(pv, true);
            applyHitstun(pv, GUARD_BREAK_STUN_TICKS);
        }
        return reduced;
    }

    /**
     * Garde contre les coups que {@link #onMelee} ne traite PAS : kenjutsu MagicSpells,
     * katon, ou toute mêlée avec un objet en main (onMelee « s'écarte » dans ces cas).
     * Si la victime garde (touche C), la parade encaisse aussi ces coups : réduction +
     * drain d'endurance — « la parade consomme de l'endurance qu'on soit frappé au taï
     * OU au ken/jutsu ». On saute le cas déjà géré par onMelee (mêlée main-vide /
     * épée-hache d'un joueur au perso actif) pour ne pas réduire/draîner deux fois.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGuardedNonMelee(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!blocking.contains(victim.getUniqueId())) return;

        DamageCause c = e.getCause();
        if ((c == DamageCause.ENTITY_ATTACK || c == DamageCause.ENTITY_SWEEP_ATTACK)
                && e.getDamager() instanceof Player atk
                && characters.getActive(atk.getUniqueId()) != null
                && (attribution == null || attribution.isGenuineMelee(e))) {
            Material held = atk.getInventory().getItemInMainHand().getType();
            if (held.isAir() || isKenjutsuWeapon(held)) return; // déjà pris par onMelee → maybeBlock
        }

        // Coup d'un style de combat : la parade timée vaut aussi contre lui (une technique, elle, ne se pare pas).
        if (e.getDamager() instanceof Player atk && parade(victim)) {
            CombatService.Coup style = CombatServiceImpl.coupEnCours(atk);
            if (style != null && style.technique() == null) {
                handleParry(atk, victim, e);
                return;
            }
        }

        // Tout autre coup subi en garde (kenjutsu MS, katon, objet en main…) : la
        // parade encaisse → réduction + drain d'endurance (+ guard break si vidée).
        maybeBlock(victim, e.getDamage(), e);
    }

    /** {@code true} si le joueur garde/pare actuellement (touche C maintenue). Lu par
     *  {@link KenjutsuEnduranceGate} pour empêcher de lancer un jutsu en parade. */
    public boolean isGuarding(java.util.UUID id) {
        return blocking.contains(id);
    }

    /** Avance le compteur de combo (fenêtre {@link #COMBO_WINDOW_MS}) et renvoie l'index courant. */
    private int advanceCombo(UUID id) {
        long now = System.currentTimeMillis();
        Long last = lastHitMs.get(id);
        int index;
        if (last != null && now - last <= COMBO_WINDOW_MS) {
            index = (comboIndex.getOrDefault(id, 0) + 1) % COMBO_LENGTH;
        } else {
            index = 0;
        }
        comboIndex.put(id, index);
        lastHitMs.put(id, now);
        return index;
    }

    // ------------------------------------------------------------- M2 garde --

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CombatChannel.CHANNEL_IN.equals(channel)) return;
        // mode staff (ShinobiCore) : aucune mécanique RP — ni garde, ni dash, ni bond, ni esquive. Le saut chargé reçoit
        // quand même un NON : le mod n'attend pas une réponse qui ne viendrait jamais.
        if (ko != null && ko.isOutOfPlay(player.getUniqueId())) {
            if (saut != null && message.length > 0
                    && (message[0] == CombatChannel.KIND_SAUT_DEBUT || message[0] == CombatChannel.KIND_SAUT_RELACHE)) {
                CombatChannel.sendSautNon(plugin, player, CombatChannel.SAUT_R_ETAT, 0);
            }
            return;
        }
        byte kind;
        float dx = 0f;
        float dz = 0f;
        float vx = 0f;
        float vy = 0f;
        float vz = 0f;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            kind = in.readByte();
            if (kind == CombatChannel.KIND_SAUT_RELACHE) {
                // Corps de la relâche du saut chargé : lacet et tangage de la visée.
                dx = in.readFloat();
                dz = in.readFloat();
            } else if (kind == CombatChannel.KIND_DASH) {
                // Corps du dash : direction horizontale monde (déjà normalisée).
                dx = in.readFloat();
                dz = in.readFloat();
            } else if (kind == CombatChannel.KIND_CHAKRA_JUMP
                    || kind == CombatChannel.KIND_KERIOX_DASH
                    || kind == CombatChannel.KIND_DODGE) {
                // Corps commun : vélocité monde calculée côté client (clampée serveur).
                vx = in.readFloat();
                vy = in.readFloat();
                vz = in.readFloat();
            }
        } catch (IOException ignored) {
            return; // paquet malformé — on ignore
        }
        if (kind == CombatChannel.KIND_SAUT_DEBUT) {
            if (saut != null) saut.debut(player);
        } else if (kind == CombatChannel.KIND_SAUT_RELACHE) {
            if (saut != null && Float.isFinite(dx) && Float.isFinite(dz)) saut.relache(player, dx, dz);
        } else if (kind == CombatChannel.KIND_SAUT_ANNULE) {
            if (saut != null) saut.annule(player);
        } else if (kind == CombatChannel.KIND_SAUT_GO_IGNORE) {
            if (saut != null) saut.goIgnore(player);
        } else if (kind == CombatChannel.KIND_BLOCK_ON) {
            startBlocking(player);
        } else if (kind == CombatChannel.KIND_BLOCK_OFF) {
            stopBlocking(player, false);
        } else if (kind == CombatChannel.KIND_DASH) {
            handleDash(player, dx, dz);
        } else if (kind == CombatChannel.KIND_CHAKRA_JUMP) {
            handleChakraJump(player, vx, vy, vz);
        } else if (kind == CombatChannel.KIND_KERIOX_DASH) {
            handleKerioxDash(player, vx, vy, vz);
        } else if (kind == CombatChannel.KIND_DODGE) {
            handleDodge(player, vx, vy, vz);
        }
    }

    /**
     * Dash directionnel : personnage actif requis, non KO, cooldown écoulé et
     * stamina suffisante. Consomme {@link #DASH_COST}, arme le cooldown et
     * applique la vélocité. Le mouvement est observable par les autres clients —
     * aucune anim à diffuser.
     */
    private void handleDash(Player player, float dx, float dz) {
        UUID id = player.getUniqueId();
        if (characters.getActive(id) == null) return;
        if (ko != null && ko.isKo(id)) return;
        if (immobile(id) || mobiliteRefusee(id)) return;   // étourdi, en garde, ou l'état refuse (ATA, douleur, gel…)
        if (surcharge(id)) return;   // sacoche trop lourde : ni dash ni bond (palier « Surchargé »)

        long now = System.currentTimeMillis();
        Long last = lastDashMs.get(id);
        if (last != null && now - last < DASH_COOLDOWN_MS) return;

        if (!stamina.tryConsume(id, DASH_COST)) {
            player.sendActionBar(Component.text("Stamina épuisée", NamedTextColor.RED));
            CombatChannel.sendStamina(plugin, player, stamina.get(id), stamina.max(id));
            return;
        }
        lastDashMs.put(id, now);

        player.setVelocity(new Vector(dx * DASH_SPEED, DASH_UP, dz * DASH_SPEED));
        player.getWorld().playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP, org.bukkit.SoundCategory.PLAYERS, 0.7f, 1.5f);
        CombatChannel.sendStamina(plugin, player, stamina.get(id), stamina.max(id));
    }

    /**
     * Ancien saut chakra (kind 5, mod d'avant le lot 5, gardé une version) : vélocité calculée côté client. Gardes comme
     * le dash (personnage actif, non KO), <b>sans coût stamina</b>. Lot 5 : il passe par {@link SautCharge#ancienPermis}
     * (au sol vu par le serveur, aucun bond en cours, recharge partagée avec le saut chargé, et fermé à tout client qui a
     * montré le nouveau protocole) puis {@link SautCharge#ancienParti} (recharge de {@link #CHAKRA_JUMP_COOLDOWN_MS}, chute
     * couverte, vol surveillé). Un <b>clamp anti-cheat</b> borne la magnitude horizontale à
     * {@link #CHAKRA_JUMP_MAX_HORIZONTAL} et la composante verticale à {@code [CHAKRA_JUMP_MIN_VY, CHAKRA_JUMP_MAX_VY]}.
     */
    private void handleChakraJump(Player player, float vx, float vy, float vz) {
        UUID id = player.getUniqueId();
        if (characters.getActive(id) == null) return;
        if (ko != null && ko.isKo(id)) return;
        if (immobile(id) || mobiliteRefusee(id)) return;
        if (surcharge(id)) return;   // sacoche trop lourde : ni dash ni bond (palier « Surchargé »)
        if (saut == null || !saut.ancienPermis(player)) return;
        if (!Float.isFinite(vx) || !Float.isFinite(vy) || !Float.isFinite(vz)) return;

        // Clamp anti-cheat : magnitude horizontale.
        double cvx = vx;
        double cvz = vz;
        double horizontal = Math.sqrt(cvx * cvx + cvz * cvz);
        if (horizontal > CHAKRA_JUMP_MAX_HORIZONTAL) {
            double scale = CHAKRA_JUMP_MAX_HORIZONTAL / horizontal;
            cvx *= scale;
            cvz *= scale;
        }
        // Clamp anti-cheat : composante verticale.
        double cvy = Math.max(CHAKRA_JUMP_MIN_VY, Math.min(CHAKRA_JUMP_MAX_VY, vy));

        player.setVelocity(new Vector(cvx, cvy, cvz));
        player.getWorld().playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ENDER_DRAGON_FLAP, org.bukkit.SoundCategory.PLAYERS, 0.7f, 1.4f);
        saut.ancienParti(player, cvx, cvy, cvz, CHAKRA_JUMP_COOLDOWN_MS);   // la chute est couverte pour tous (lot 5)
    }

    /**
     * Keriox dash : avancée orientée pitch dont la vélocité est calculée côté client.
     * Gardes comme le saut chakra (personnage actif, non KO, cooldown court
     * {@link #KERIOX_DASH_COOLDOWN_MS}), <b>sans coût stamina</b>. Un <b>clamp
     * anti-cheat</b> borne la magnitude horizontale à {@link #KERIOX_DASH_MAX_H}
     * (mise à l'échelle proportionnelle) et la composante verticale à
     * {@code [KERIOX_DASH_MIN_VY, KERIOX_DASH_MAX_VY]}. Aucune anim à diffuser.
     */
    private void handleKerioxDash(Player player, float vx, float vy, float vz) {
        UUID id = player.getUniqueId();
        if (characters.getActive(id) == null) return;
        if (ko != null && ko.isKo(id)) return;
        if (immobile(id) || mobiliteRefusee(id)) return;
        if (surcharge(id)) return;   // sacoche trop lourde : ni dash ni bond (palier « Surchargé »)

        long now = System.currentTimeMillis();
        Long last = lastKerioxDashMs.get(id);
        if (last != null && now - last < KERIOX_DASH_COOLDOWN_MS) return;

        lastKerioxDashMs.put(id, now);

        // Clamp anti-cheat : magnitude horizontale.
        double cvx = vx;
        double cvz = vz;
        double horizontal = Math.sqrt(cvx * cvx + cvz * cvz);
        if (horizontal > KERIOX_DASH_MAX_H) {
            double scale = KERIOX_DASH_MAX_H / horizontal;
            cvx *= scale;
            cvz *= scale;
        }
        // Clamp anti-cheat : composante verticale.
        double cvy = Math.max(KERIOX_DASH_MIN_VY, Math.min(KERIOX_DASH_MAX_VY, vy));

        player.setVelocity(new Vector(cvx, cvy, cvz));
        player.getWorld().playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP, org.bukkit.SoundCategory.PLAYERS, 0.7f, 1.5f);
    }

    /**
     * Esquive : petit bond latéral/arrière dont la vélocité est calculée côté client.
     * Gardes comme le keriox dash (personnage actif, non KO, cooldown
     * {@link #DODGE_COOLDOWN_MS}), <b>sans coût stamina</b>. Un <b>clamp anti-cheat</b>
     * borne la magnitude horizontale à {@link #DODGE_MAX_H} (mise à l'échelle
     * proportionnelle) et la composante verticale à {@code [DODGE_MIN_VY, DODGE_MAX_VY]}.
     * Aucune anim à diffuser.
     */
    private void handleDodge(Player player, float vx, float vy, float vz) {
        UUID id = player.getUniqueId();
        if (characters.getActive(id) == null) return;
        if (ko != null && ko.isKo(id)) return;
        if (immobile(id) || mobiliteRefusee(id)) return;
        if (surcharge(id)) return;   // sacoche trop lourde : ni dash ni bond (palier « Surchargé »)

        long now = System.currentTimeMillis();
        Long last = lastDodgeMs.get(id);
        if (last != null && now - last < DODGE_COOLDOWN_MS) return;

        lastDodgeMs.put(id, now);

        // Clamp anti-cheat : magnitude horizontale.
        double cvx = vx;
        double cvz = vz;
        double horizontal = Math.sqrt(cvx * cvx + cvz * cvz);
        if (horizontal > DODGE_MAX_H) {
            double scale = DODGE_MAX_H / horizontal;
            cvx *= scale;
            cvz *= scale;
        }
        // Clamp anti-cheat : composante verticale.
        double cvy = Math.max(DODGE_MIN_VY, Math.min(DODGE_MAX_VY, vy));

        player.setVelocity(new Vector(cvx, cvy, cvz));
        player.getWorld().playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ENDER_DRAGON_FLAP, org.bukkit.SoundCategory.PLAYERS, 0.5f, 1.8f);
    }

    /** Début de garde : personnage actif requis, non KO. Diffuse l'anim block-on. */
    private void startBlocking(Player player) {
        UUID id = player.getUniqueId();
        if (characters.getActive(id) == null) return;
        if (ko != null && ko.isKo(id)) return;
        if (isStunned(id)) return;     // étourdi : ni garde ni parade
        if (!m1Permis(player)) return; // hors mur, la garde est celle du moteur d'armes (même touche)
        Long verrou = gardeVerrou.get(id);
        if (verrou != null && verrou > System.currentTimeMillis()) return;   // garde brisée : souffle d'abord
        var es = etats();
        if (es != null && !es.peut(id, com.reborn.shinobicore.api.etat.Capacite.GARDER)) return;   // douleur, porté…
        if (blocking.contains(id)) return; // déjà en garde
        // Étape 4 d'ETATS_JOUEUR : la garde est une valeur de la couche Contrôle, posée par l'API (veto possible).
        if (es != null && !es.transition(player, com.reborn.shinobicore.api.etat.Couche.CONTROLE, "GARDE",
                com.reborn.shinobicore.api.etat.Source.systeme("garde"), null).ok()) return;
        blocking.add(id);
        // Garde = immobile (décision du 14/10). Avec l'applicateur des états, c'est la ligne controle.GARDE.
        if (es == null || !es.appliqueEffetsPhysiques()) figer(player, cleGardeVitesse, cleGardeSaut);
        // Horodate le début de garde → ouvre la fenêtre de parade timée.
        blockStartMs.put(id, System.currentTimeMillis());
        CombatChannel.sendAnim(plugin, nearbyPlayers(player),
                player.getEntityId(), CombatChannel.ANIM_BLOCK_ON);
    }

    /** Fin de garde. Diffuse l'anim block-off si le joueur bloquait effectivement. */
    private void stopBlocking(Player player, boolean guardBroken) {
        blockStartMs.remove(player.getUniqueId());
        liberer(player, cleGardeVitesse, cleGardeSaut);
        var es = etats();
        if (es != null) es.transition(player, com.reborn.shinobicore.api.etat.Couche.CONTROLE, "-GARDE",
                com.reborn.shinobicore.api.etat.Source.systeme("garde"), null);
        if (guardBroken) gardeVerrou.put(player.getUniqueId(),
                System.currentTimeMillis() + GUARD_BREAK_STUN_TICKS * 50L + GARDE_VERROU_MS);
        if (!blocking.remove(player.getUniqueId()) && !guardBroken) return;
        CombatChannel.sendAnim(plugin, nearbyPlayers(player),
                player.getEntityId(), CombatChannel.ANIM_BLOCK_OFF);
    }

    // -------------------------------------------------------------- helpers --

    /** Armes de kenjutsu : un M1 à l'arme tranchante (épée/hache) déclenche le même
     *  combo + coût d'endurance que le taïjutsu à mains nues. Aligné sur la
     *  classification {@code DamageOrigin.KENJUTSU} de ShinobiCore. */
    private static boolean isKenjutsuWeapon(Material m) {
        String n = m.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE");
    }

    /** Pousse {@code victim} horizontalement à l'opposé de {@code attacker}, plus une composante Y. */
    private void applyKnockback(Player attacker, LivingEntity victim, double horizontal, double vertical) {
        Vector dir = victim.getLocation().toVector().subtract(attacker.getLocation().toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 1.0e-6) {
            // Attaquant et victime superposés : pousse dans le regard de l'attaquant.
            dir = attacker.getLocation().getDirection().setY(0);
            if (dir.lengthSquared() < 1.0e-6) dir = new Vector(0, 0, 1);
        }
        dir.normalize().multiply(horizontal);
        dir.setY(vertical);
        Vector mur = normaleDuMur(victim);
        // au mur (22/12), les petits coups ne poussent pas (le corps tient à la paroi) ; le coup final l'en arrache
        if (mur != null) {
            if (horizontal < PARRY_ATTACKER_KB) return;
            dir.multiply(0.35).add(mur.multiply(horizontal * 0.8)).setY(Math.min(vertical, 0.25));
        }
        victim.setVelocity(dir);
    }

    /**
     * La normale (vers l'air) de la paroi où marche cette victime, ou null : ShinobiAbilities pose la lettre de la face
     * en métadonnée {@code reborn_mur} le temps de la marche sur les murs.
     */
    private static Vector normaleDuMur(LivingEntity e) {
        if (!(e instanceof Player) || !e.hasMetadata("reborn_mur")) return null;
        for (var m : e.getMetadata("reborn_mur")) {
            switch (m.asString()) {
                case "N": return new Vector(0, 0, -1);
                case "S": return new Vector(0, 0, 1);
                case "E": return new Vector(1, 0, 0);
                case "W": return new Vector(-1, 0, 0);
                default: break;
            }
        }
        return null;
    }

    /**
     * Joue le son d'impact à la position de la victime (catégorie PLAYERS) pour
     * les joueurs proches. Garde touchée ou finisher → son « fort », sinon son
     * normal avec une légère variance de pitch.
     */
    private void playHitSound(LivingEntity victim, boolean guarded, boolean finisher) {
        String key;
        float pitch;
        if (guarded) {
            key = SOUND_HIT_STRONG;
            pitch = 1.0f;
        } else if (finisher) {
            key = SOUND_HIT_STRONG;
            pitch = FINISHER_PITCH;
        } else {
            key = SOUND_HIT;
            pitch = 1.0f + (float) (Math.random() * 0.08 - 0.04); // ±0.04
        }
        victim.getWorld().playSound(victim.getLocation(), key, SoundCategory.PLAYERS, 1.0f, pitch);
    }

    /**
     * Étourdi. Joueur : <b>immobile total</b> (vitesse et saut à zéro par modificateurs nommés, garde rompue, ni M1,
     * ni garde, ni dash, ni technique, ni mobilité — ces deux-là lisent {@code StunService}) ; le recul du coup
     * s'applique quand même (vélocité). Autre créature : forte lenteur comme avant.
     */
    private void applyHitstun(LivingEntity victim, int ticks) {
        if (!(victim instanceof Player pv)) {
            victim.addPotionEffect(new PotionEffect(
                    PotionEffectType.SLOWNESS, ticks, SLOWNESS_AMP, false, false, false));
            return;
        }
        long fin = System.currentTimeMillis() + ticks * 50L;
        stunnedUntil.merge(pv.getUniqueId(), fin, Math::max);
        if (blocking.contains(pv.getUniqueId())) stopBlocking(pv, false);
        // Étape 4 d'ETATS_JOUEUR : l'étourdi est une valeur de la couche Contrôle (durée), posée par l'API ; avec
        // l'applicateur des états, l'immobilité est la ligne controle.ETOURDI (plus de modificateur ici).
        var es = etats();
        if (es != null) es.transition(pv, com.reborn.shinobicore.api.etat.Couche.CONTROLE, "ETOURDI",
                com.reborn.shinobicore.api.etat.Source.systeme("combat"), null, ticks * 50L);
        if (es == null || !es.appliqueEffetsPhysiques()) figer(pv, cleEtourdiVitesse, cleEtourdiSaut);
        planifierFinEtourdi(pv, ticks);
    }

    /** Lève l'immobilité de l'étourdi à sa fin (reprogrammé si un nouvel étourdi l'a prolongé). */
    private void planifierFinEtourdi(Player pv, long ticks) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!pv.isOnline()) return;
            Long fin = stunnedUntil.get(pv.getUniqueId());
            long reste = fin == null ? 0 : fin - System.currentTimeMillis();
            if (reste > 0) { planifierFinEtourdi(pv, reste / 50L); return; }
            liberer(pv, cleEtourdiVitesse, cleEtourdiSaut);
        }, Math.max(1L, ticks) + 1L);
    }

    /** Arrêt du plugin : personne ne reste figé (les tâches de fin d'étourdi sont annulées avec lui). */
    public static void libererTout(Plugin plugin) {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            liberer(p, new NamespacedKey(plugin, "etourdi_vitesse"), new NamespacedKey(plugin, "etourdi_saut"));
            liberer(p, new NamespacedKey(plugin, "garde_vitesse"), new NamespacedKey(plugin, "garde_saut"));
        }
    }

    /** Le service des états, ou null (ShinobiCore trop ancien / pas encore prêt : repli sur les anciens tests). */
    private com.reborn.shinobicore.api.EtatService etats() {
        long now = System.currentTimeMillis();
        if (etats == null && now > etatsCherche) {
            etats = com.reborn.shinobicore.api.EtatService.get();
            if (etats == null) etatsCherche = now + 10_000L;
        }
        return etats;
    }

    /** Déplacement de combat refusé par l'état (douleur, ATA, gel, porté, entravé, menotté…) — §2.2 d. */
    private boolean mobiliteRefusee(UUID id) {
        var es = etats();
        return es != null && !es.peut(id, com.reborn.shinobicore.api.etat.Capacite.MOBILITE);
    }

    /** Saut chargé refusé par l'état : {@code MOBILITE} ou {@code SAUTER} (à terre, porté, douleur, surchargé…). */
    boolean sautRefuse(UUID id) {
        var es = etats();
        return es != null && (!es.peut(id, com.reborn.shinobicore.api.etat.Capacite.MOBILITE)
                || !es.peut(id, com.reborn.shinobicore.api.etat.Capacite.SAUTER));
    }

    /** Sacoche trop lourde (palier « Surchargé ») : pas de saut chargé. */
    boolean surchargeSaut(UUID id) { return surcharge(id); }

    /** Étourdi ou en garde : aucun déplacement de combat (dash, bond, keriox, esquive). */
    private boolean immobile(UUID id) {
        return isStunned(id) || blocking.contains(id);
    }

    /** Vitesse et saut à zéro sous deux clés nommées (transitoires, cumulables avec l'allure sans l'écraser). */
    private static void figer(Player p, NamespacedKey vitesse, NamespacedKey saut) {
        poser(p.getAttribute(Attribute.MOVEMENT_SPEED), vitesse);
        poser(p.getAttribute(Attribute.JUMP_STRENGTH), saut);
    }

    private static void liberer(Player p, NamespacedKey vitesse, NamespacedKey saut) {
        enlever(p.getAttribute(Attribute.MOVEMENT_SPEED), vitesse);
        enlever(p.getAttribute(Attribute.JUMP_STRENGTH), saut);
    }

    private static void poser(AttributeInstance a, NamespacedKey cle) {
        if (a == null) return;
        enlever(a, cle);
        a.addTransientModifier(new AttributeModifier(cle, -1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private static void enlever(AttributeInstance a, NamespacedKey cle) {
        if (a == null) return;
        for (AttributeModifier m : a.getModifiers().toArray(new AttributeModifier[0])) {
            if (cle.equals(m.getKey())) a.removeModifier(m);
        }
    }

    /**
     * Étourdi (hitstun, garde brisée, parade subie) — publié comme {@link com.reborn.shinobicore.api.StunService} :
     * la sacoche passe en lecture seule et le ramassage est refusé tant qu'il dure.
     */
    public boolean isStunned(UUID id) {
        Long fin = stunnedUntil.get(id);
        if (fin == null) return false;
        if (fin > System.currentTimeMillis()) return true;
        stunnedUntil.remove(id, fin);
        return false;
    }

    /** Mobilité coupée par la surcharge de la sacoche (ShinobiCore {@code InventoryService}), résolue paresseusement. */
    private boolean surcharge(UUID id) {
        if (inventory == null) {
            inventory = plugin.getServer().getServicesManager().load(com.reborn.shinobicore.api.InventoryService.class);
            if (inventory == null) return false;
        }
        return inventory.mobiliteBloquee(id);
    }

    /** Applique un SLOWNESS d'amplificateur/durée arbitraires (slow léger d'un coup,
     *  gros slow de finition). Discret : ni particules ni icône. */
    private void applyPotionSlow(LivingEntity victim, int ticks, int amp) {
        victim.addPotionEffect(new PotionEffect(
                PotionEffectType.SLOWNESS, ticks, amp, false, false, false));
    }

    /** Éclat de particules d'impact à hauteur de torse (deflect / finition). */
    private void spawnImpactParticles(LivingEntity victim, boolean big) {
        org.bukkit.Location loc = victim.getLocation().add(0.0, 1.0, 0.0);
        victim.getWorld().spawnParticle(org.bukkit.Particle.CRIT, loc,
                big ? 16 : 6, 0.3, 0.4, 0.3, big ? 0.12 : 0.05);
        if (big) {
            victim.getWorld().spawnParticle(org.bukkit.Particle.SWEEP_ATTACK, loc, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /** Joueurs du monde de {@code center} dans {@link #ANIM_BROADCAST_RANGE} (center inclus). */
    private List<Player> nearbyPlayers(Player center) {
        double r2 = ANIM_BROADCAST_RANGE * ANIM_BROADCAST_RANGE;
        List<Player> out = new ArrayList<>();
        for (Player p : center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(center.getLocation()) <= r2) out.add(p);
        }
        return out;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        liberer(e.getEntity(), cleEtourdiVitesse, cleEtourdiSaut);
        liberer(e.getEntity(), cleGardeVitesse, cleGardeSaut);
        forget(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        liberer(e.getPlayer(), cleEtourdiVitesse, cleEtourdiSaut);
        liberer(e.getPlayer(), cleGardeVitesse, cleGardeSaut);
        forget(e.getPlayer().getUniqueId());
    }

    /** Tombé KO en garde : la garde tombe (elle n'était pas nettoyée au KO, ETATS_JOUEUR §2.2 d). */
    @EventHandler
    public void onKo(com.reborn.shinobicore.event.KoEnterEvent e) {
        if (blocking.contains(e.player().getUniqueId())) stopBlocking(e.player(), false);
        // Le KO rompt l'étourdi (ETATS_JOUEUR §5.2 règle 1) : il ne survit plus au réveil.
        stunnedUntil.remove(e.player().getUniqueId());
        liberer(e.player(), cleEtourdiVitesse, cleEtourdiSaut);
        if (saut != null) saut.surKo(e.player());   // la charge tombe ; un bond en cours reste protégé jusqu'au sol
    }

    /** Changement de personnage : ni garde ni étourdi ne passent à l'autre personnage (§2.4 n° 18). */
    @EventHandler
    public void onSwitch(com.reborn.shinobicore.api.event.CharacterSwitchEvent e) {
        Player p = e.player();
        if (blocking.contains(p.getUniqueId())) stopBlocking(p, false);
        stunnedUntil.remove(p.getUniqueId());
        gardeVerrou.remove(p.getUniqueId());
        liberer(p, cleEtourdiVitesse, cleEtourdiSaut);
        var es = etats();
        if (es != null) es.transition(p, com.reborn.shinobicore.api.etat.Couche.CONTROLE, "-ETOURDI",
                com.reborn.shinobicore.api.etat.Source.systeme("changement de personnage"), null);
    }

    /** Le taïjutsu a besoin du PvP vanilla : l'{@link EntityDamageByEntityEvent}
     *  joueur-vs-joueur ne NAÎT que si le monde autorise le PvP (sinon le coup est
     *  supprimé avant l'event, cf. diagnostic). On force le flag ON à chaque monde
     *  chargé, indépendamment de server.properties/config/panel. */
    @EventHandler
    public void onWorldLoad(org.bukkit.event.world.WorldLoadEvent e) {
        if (!e.getWorld().getPVP()) {
            e.getWorld().setPVP(true);
            plugin.getLogger().info("PvP forcé ON sur le monde '" + e.getWorld().getName() + "'.");
        }
    }

    /**
     * Réinitialise les cooldowns d'aptitudes ({@code dash}, saut chakra) d'un joueur
     * côté serveur — outil de test dev exposé par la commande staff {@code /resetcd}.
     * Ne touche ni la stamina ni l'état de combo/garde. Le client est notifié
     * séparément (S2C {@link CombatChannel#TYPE_COOLDOWN_RESET}).
     */
    public void resetCooldowns(UUID id) {
        lastDashMs.remove(id);
        lastKerioxDashMs.remove(id);   // double saut
        lastDodgeMs.remove(id);
        if (saut != null) saut.reinitialiser(id);   // saut chargé (lot 5)
    }

    /** Nettoie l'état combat d'un joueur (mort, déconnexion). */
    private void forget(UUID id) {
        stamina.clear(id);
        comboIndex.remove(id);
        lastHitMs.remove(id);
        blocking.remove(id);
        blockStartMs.remove(id);
        lastDashMs.remove(id);
        lastKerioxDashMs.remove(id);
        lastDodgeMs.remove(id);
        stunnedUntil.remove(id);
        avisM1.remove(id);
    }
}
