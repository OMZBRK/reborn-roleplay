package com.reborn.shinobicore.combat;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.StatsService.Grade;
import com.reborn.shinobicore.api.StatsService.Stat;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.api.etat.Couche;
import com.reborn.shinobicore.api.etat.Resultat;
import com.reborn.shinobicore.api.etat.Source;
import com.reborn.shinobicore.api.etat.Verdict;
import com.reborn.shinobicore.chakra.ChakraPool;
import com.reborn.shinobicore.character.ChakraAffinity;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.dojutsu.ByakuganRegles;
import com.reborn.shinobicore.ko.injury.DamageOrigin;
import com.reborn.shinobicore.medic.yeux.Oeil;
import com.reborn.shinobicore.medic.yeux.YeuxService;
import com.reborn.shinobicore.stats.CastAttributionImpl;
import com.reborn.shinobicore.stats.StatFormulas;
import org.bukkit.GameMode;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.metadata.MetadataValue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleConsumer;

/**
 * Réalisation de {@link CombatService}. Rien n'est recalculé ici : droit d'agir → {@code etats.yml}, montants →
 * {@link StatFormulas}, nature et critique → {@link CastAttributionImpl}, coup mortel → chaîne KO.
 *
 * <p><b>Coup en cours.</b> Les dégâts de {@link #porter} sont synchrones : pendant l'appel, {@link #coupEnCours} dit si
 * le coup vient d'une arme ou des mains et de quelle nature il est. La porte des dégâts, la blessure de KO et l'ATA le
 * lisent au lieu de l'objet tenu : l'arme d'un moteur de combat n'est souvent qu'un modèle affiché, main vide.
 */
public final class CombatServiceImpl implements CombatService, Listener {

    /** Étourdi posé par le moteur de combat (reconnu à la levée et pour la garde). */
    private static final Source MOTEUR = Source.systeme("combat");
    /** Marqueurs posés par ShinobiAbilities (marche sur les murs, puis bond de mur à mur). */
    private static final String MUR = "reborn_mur", MUR_BOND = "reborn_mur_bond";
    /** Posé par ShinobiAbilities pendant la course de chakra. */
    private static final String COURSE = "reborn_course";
    /** Posés par ShinobiAbilities : sceau de contention tenu ; heure (ms) avant laquelle une technique interdit la recharge. */
    private static final String SCEAU = "reborn_sceau", LANCER = "reborn_lancer";

    /** Permission du moteur de combat : elle ouvre déjà tous ses styles au staff, quel que soit son personnage. */
    private static final String STAFF = "reborncombat.admin";

    private static Coup enCours;

    private final ShinobiCore plugin;
    /** Joueurs dont le moteur de combat tient la garde levée. */
    private final Set<UUID> gardes = new HashSet<>();
    /** Joueurs qui ont pris un style, et parmi eux ceux dont un geste est en cours. */
    private final Set<UUID> styles = new HashSet<>(), gestes = new HashSet<>();

    public CombatServiceImpl(ShinobiCore plugin) { this.plugin = plugin; }

    /** Le coup que porte cet attaquant à cet instant précis, ou null. */
    public static Coup coupEnCours(Entity attaquant) {
        Coup c = enCours;
        return c != null && attaquant != null && c.attaquant().getUniqueId().equals(attaquant.getUniqueId()) ? c : null;
    }

    /** Origine de la blessure du coup en cours de cet attaquant, ou null : à l'appelant de lire l'objet tenu. */
    public static DamageOrigin origineEnCours(Entity attaquant) {
        Coup c = coupEnCours(attaquant);
        return c == null ? null : CombatRegles.origine(c.arme(), ChakraAffinity.from(c.nature()));
    }

    private ShinobiCharacter perso(Player p) {
        return p == null || plugin.characters() == null ? null : plugin.characters().getActive(p.getUniqueId());
    }

    /* ------------------------------------------------------------------ droit d'agir */

    @Override
    public String refus(Player p, Action action) {
        if (p == null || !p.isOnline() || p.isDead()) return "";
        if (perso(p) == null) return "Choisis d'abord un personnage.";
        GameMode gm = p.getGameMode();
        if (gm == GameMode.SPECTATOR) return "Pas en mode spectateur.";
        if (gm == GameMode.CREATIVE && !plugin.getConfig().getBoolean("combat.creatif", false)) return "Pas en mode créatif.";
        if (plugin.ligoter() != null && plugin.ligoter().mode(p.getUniqueId()) != null) return "Tu es ligoté.";
        if (auMur(p)) return "";
        if (action == Action.RECHARGE) {
            if (p.hasMetadata(COURSE) || lance(p)) return "";
            String tenue = actionTenue(p);
            if (tenue != null) return tenue;
        }
        var etats = plugin.etats();
        if (etats == null) return plugin.ko() != null && plugin.ko().isKo(p.getUniqueId()) ? "Tu es à terre." : null;
        Verdict v = etats.verifier(p.getUniqueId(), CombatRegles.capacite(action), null);
        // Le saut du moteur est un double saut : refusé comme le nôtre en douleur, en ATA, au mode staff… (KO_ET_MORT_RP.md)
        if (v.ok() && action == Action.SAUT) v = etats.verifier(p.getUniqueId(), Capacite.MOBILITE, null);
        if (v.ok()) return null;
        if (CombatRegles.toleree(action, v.ligne(), etourdiParLeMoteur(p))) {
            // La garde est permise pendant notre étourdi, mais pas à un menotté ou à un corps porté.
            return etats.verifier(p.getUniqueId(), Capacite.DEGAINER, null).refus();
        }
        return v.raison() == null ? "" : v.raison();
    }

    /**
     * Ce que ce joueur tient déjà, ou null. Recharger en même temps rendrait gratuit ce qui se paie en chakra. Vérifié ici
     * et pas dans etats.yml : un serveur déjà installé garde ses anciennes lignes.
     */
    private String actionTenue(Player p) {
        UUID id = p.getUniqueId();
        if (plugin.meditation() != null && plugin.meditation().isMeditating(id)) return "Tu médites déjà.";
        if (plugin.palm() != null && plugin.palm().isHealing(id)) return "Tu soignes quelqu'un.";
        if (plugin.corps() != null && plugin.corps().isHolding(id)) return "Tu tiens quelqu'un.";
        if (plugin.porter() != null && plugin.porter().isCarrying(id)) return "Tu portes quelqu'un.";
        if (plugin.monnaie() != null && plugin.monnaie().fouille().enCours(id)) return "Tu fouilles quelqu'un.";
        return p.hasMetadata(SCEAU) ? "Tu maintiens un sceau." : null;
    }

    /** Une technique de Reborn s'incante ou vient de partir : son coût ne doit pas revenir aussitôt. */
    private static boolean lance(Player p) {
        for (MetadataValue m : p.getMetadata(LANCER)) if (System.currentTimeMillis() < m.asLong()) return true;
        return false;
    }

    @Override
    public boolean peutViser(Player attaquant, Entity cible) {
        if (!(cible instanceof LivingEntity) || cible instanceof ArmorStand || cible.isDead()) return false;
        // En duel, un coup large ne touche que l'adversaire : frôler un passant annulerait le duel.
        if (attaquant != null && cible instanceof Player p && plugin.duels() != null
                && plugin.duels().inDuel(attaquant.getUniqueId())
                && !plugin.duels().together(attaquant.getUniqueId(), p.getUniqueId())) return false;
        var etats = plugin.etats();
        return etats == null || etats.peutCibler(attaquant, cible, Set.of());
    }

    @Override
    public boolean auMur(Player p) { return p.hasMetadata(MUR) || p.hasMetadata(MUR_BOND); }

    @Override
    public String refusNature(Player p, String nature) {
        ChakraAffinity a = ChakraAffinity.from(nature);
        if (a == ChakraAffinity.NONE || !plugin.getConfig().getBoolean("combat.nature-exige-affinite", true)) return null;
        ShinobiCharacter c = perso(p);
        if (c == null) return "Choisis d'abord un personnage.";
        return c.hasChakraAffinity(a) ? null : "Ton personnage n'a pas l'affinité " + a.displayName() + ".";
    }

    /* ------------------------------------------------------------------ techniques du personnage */

    @Override
    public void catalogue(CatalogueCombat catalogue) { plugin.emplacements().catalogue(catalogue); }

    @Override
    public String refusTechnique(Player p, String id) { return plugin.emplacements().refusTechnique(p, id); }

    @Override
    public void lancee(Player p, String id) { plugin.emplacements().lancee(p, id); }

    /* ------------------------------------------------------------------ chakra */

    @Override
    public double chakra(Player p) {
        ShinobiCharacter c = perso(p);
        return c == null ? 0 : c.chakra().current();
    }

    @Override
    public double chakraMax(Player p) {
        ShinobiCharacter c = perso(p);
        return c == null ? 0 : c.chakra().max();
    }

    @Override
    public double cout(Player p, double base) {
        ShinobiCharacter c = perso(p);
        return CombatRegles.cout(base, c == null ? 0 : StatFormulas.costReduction(c.stats()));
    }

    @Override
    public boolean payer(Player p, double base) {
        ShinobiCharacter c = perso(p);
        if (c == null) return false;
        double cout = cout(p, base);
        if (cout <= 0) return true;
        return CombatRegles.peutPayer(c.chakra().current(), cout) && c.chakra().consume(cout);
    }

    @Override
    public double regenerer(Player p, double secondes) {
        if (refus(p, Action.RECHARGE) != null) return 0;
        ChakraPool reserve = perso(p).chakra();
        // Même effet de nourriture que la méditation (thé vert).
        double facteur = plugin.modificateurs() == null ? 1 : plugin.modificateurs().multiplicateur(p.getUniqueId(), "meditation");
        double rendu = CombatRegles.recharge(reserve.max(), reserve.current(), reserve.debt(),
                plugin.getConfig().getDouble("combat.recharge-par-seconde", 0.38), secondes, facteur);
        reserve.regen(rendu);
        return rendu;
    }

    /* ------------------------------------------------------------------ dégâts */

    @Override
    public double degatsCoup(Player p, double base, boolean arme) {
        ShinobiCharacter c = perso(p);
        return c == null ? base : base * StatFormulas.meleeMultiplier(c.stats(), arme);
    }

    @Override
    public double degatsTechnique(Player p, double base) {
        ShinobiCharacter c = perso(p);
        if (c == null) return base;
        base *= Math.max(0, plugin.getConfig().getDouble("combat.technique-facteur", 2.0));
        Grade g = Grade.from(plugin.getConfig().getString("combat.technique-lettre-chakra", "A"));
        return g == null ? base : base * StatFormulas.powerMultiplier(c.stats(), Map.of(Stat.CHAKRA, g));
    }

    @Override
    public Issue porter(Coup coup, DoubleConsumer infliger) {
        Player a = coup.attaquant();
        LivingEntity t = coup.cible();
        boolean technique = coup.technique() != null;
        // Une technique est vérifiée au lancer : sa boule de feu vole encore si son lanceur est étourdi entre-temps
        // (la chaîne KO, elle, refuse les coups d'un lanceur tombé).
        if (!technique && refus(a, coup.arme() ? Action.COUP_ARME : Action.COUP_MAINS) != null) return Issue.REFUSE;
        // Une cible déjà KO passe : c'est la chaîne KO qui décide (à terre → inconscient après la grâce).
        if (!peutViser(a, t)) return Issue.REFUSE;

        double montant = technique ? degatsTechnique(a, coup.base()) : degatsCoup(a, coup.base(), coup.arme());
        CastAttributionImpl attribution = plugin.castAttributionImpl();
        ChakraAffinity nature = ChakraAffinity.from(coup.nature());
        boolean dejaKo = estKo(t);
        double avant = t.getHealth();
        Coup precedent = enCours;
        enCours = coup;
        try {
            if (attribution == null) infliger.accept(montant);
            else attribution.pendant(a, coup.technique(), nature, () -> infliger.accept(montant));
        } finally {
            enCours = precedent;
        }
        if (!dejaKo && estKo(t)) return Issue.KO;
        return t.isDead() || t.getHealth() < avant ? Issue.TOUCHE : Issue.SANS_EFFET;
    }

    @Override
    public boolean estKo(Entity e) {
        return e instanceof Player p && plugin.ko() != null && plugin.ko().isKo(p.getUniqueId());
    }

    /* ------------------------------------------------------------------ étourdi */

    private boolean etourdiParLeMoteur(Player p) {
        return plugin.etats() != null && plugin.etats().tenuPar(p.getUniqueId(), MOTEUR);
    }

    @Override
    public void etourdir(Player p, long dureeMs) {
        if (plugin.etats() == null || dureeMs <= 0) return;
        plugin.etats().transition(p, Couche.CONTROLE, "ETOURDI", MOTEUR, null, dureeMs);
    }

    @Override
    public void finEtourdi(Player p) {
        if (etourdiParLeMoteur(p)) plugin.etats().transition(p, Couche.CONTROLE, "-ETOURDI", MOTEUR, null);
    }

    /* ------------------------------------------------------------------ garde, style et geste */

    @Override
    public void garde(Player p, boolean levee) { noter(gardes, p, levee); }

    @Override
    public boolean enGarde(Player p) { return p != null && gardes.contains(p.getUniqueId()); }

    @Override
    public void geste(Player p, boolean enStyle, boolean enGeste) {
        noter(styles, p, enStyle);
        noter(gestes, p, enGeste);
    }

    @Override
    public boolean enStyle(Player p) { return p != null && styles.contains(p.getUniqueId()); }

    @Override
    public boolean enGeste(Player p) { return p != null && gestes.contains(p.getUniqueId()); }

    private static void noter(Set<UUID> qui, Player p, boolean oui) {
        if (oui) qui.add(p.getUniqueId());
        else qui.remove(p.getUniqueId());
    }

    /* ------------------------------------------------------------------ personnage */

    @Override
    public UUID personnage(Player p) {
        ShinobiCharacter c = perso(p);
        return c == null ? null : c.id();
    }

    @Override
    public String clan(Player p) {
        ShinobiCharacter c = perso(p);
        return c == null ? null : c.clan();
    }

    @Override
    public int dojutsu(Player joueur, String type) {
        ShinobiCharacter c = perso(joueur);
        if (c == null || plugin.yeux() == null) return 0;
        String t = Oeil.normType(type), natif = YeuxService.typeNatif(c);
        boolean clan = ByakuganRegles.clanAutorise(c.clan(), plugin.getConfig().getStringList("dojutsu." + t + ".clans"));
        YeuxService.Yeux y = plugin.yeux().eyes(c);
        int seuil = plugin.yeux().seuilCecite();
        return CombatRegles.stade(CombatRegles.oeilOuvre(y.gauche(), seuil, t, clan, natif)
                || CombatRegles.oeilOuvre(y.droit(), seuil, t, clan, natif), c.dojutsuStage(), joueur.hasPermission(STAFF));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent ev) {
        garde(ev.getPlayer(), false);
        geste(ev.getPlayer(), false, false);
    }
}
