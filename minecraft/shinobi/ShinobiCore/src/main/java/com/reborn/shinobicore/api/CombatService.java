package com.reborn.shinobicore.api;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.function.DoubleConsumer;

/**
 * <b>La porte unique d'un moteur de combat</b> (docs/technique/INTEGRATION_COMBAT.md) : tout ce qu'un système d'armes a
 * besoin de demander à Reborn, sans connaître le chakra, les stats, le KO ni les états du joueur.
 *
 * <ol>
 *   <li>avant une action : {@link #refus} (droit d'agir), {@link #refusNature} (affinité) ;</li>
 *   <li>pour une technique : {@link #chakra}, {@link #cout}, {@link #payer} — une seule réserve, celle du personnage,
 *       que la touche de recharge remplit par {@link #regenerer} ;</li>
 *   <li>pour un coup : {@link #porter}, <b>seul chemin</b> des dégâts : stats, attribution, défenses, duel, KO.</li>
 * </ol>
 *
 * <p>Les montants de chakra sont en <b>points de Reborn</b> (un personnage neuf en a 16 000 ; une technique de rang C
 * en coûte 2 000). Tout s'appelle depuis le thread principal. Résolu par le {@code ServicesManager} : {@link #get}
 * renvoie null si ShinobiCore est absent ou trop ancien.
 */
@Stable
public interface CombatService {

    /** Ce que le joueur veut faire. */
    enum Action {
        /** Prendre une arme ou un style de combat en main. */
        STYLE,
        /** Coup à mains nues (poings, jambes). */
        COUP_MAINS,
        /** Coup avec une arme, même si elle n'est qu'un modèle affiché. */
        COUP_ARME,
        GARDE, ESQUIVE, SAUT, TECHNIQUE,
        /** Recharge maintenue du chakra. */
        RECHARGE
    }

    /** Ce qu'a donné un coup. */
    enum Issue {
        /** L'attaquant n'a pas le droit de frapper, ou la cible ne peut pas être visée : rien ne s'est passé. */
        REFUSE,
        /** Paré, esquivé, bloqué, protégé : aucun dégât. */
        SANS_EFFET,
        /** La cible a perdu des points de vie. */
        TOUCHE,
        /** Le coup vient de mettre la cible à terre (KO Reborn, jamais une mort vanilla). */
        KO;

        /** Vrai si le coup a porté : c'est là que se jouent recul, étourdi, gel d'image et bruit d'impact. */
        public boolean porte() { return this == TOUCHE || this == KO; }
    }

    /**
     * Un coup à porter.
     *
     * @param base      dégâts avant les stats de l'attaquant
     * @param arme      coup d'arme (Kenjutsu, blessure de lame) ou à mains nues (Taïjutsu)
     * @param technique identifiant de la technique, ou null pour un coup simple
     * @param nature    « katon », « suiton », « futon », « doton », « raiton », ou null
     */
    record Coup(Player attaquant, LivingEntity cible, double base, boolean arme, String technique, String nature) {

        public static Coup mains(Player attaquant, LivingEntity cible, double base) {
            return new Coup(attaquant, cible, base, false, null, null);
        }

        public static Coup arme(Player attaquant, LivingEntity cible, double base) {
            return new Coup(attaquant, cible, base, true, null, null);
        }

        public static Coup technique(Player attaquant, LivingEntity cible, double base, String id, String nature) {
            return new Coup(attaquant, cible, base, false, id, nature);
        }
    }

    /* ------------------------------------------------------------------ droit d'agir */

    /**
     * Pourquoi ce joueur ne peut pas agir : null = il peut ; chaîne vide = refus sans message (accroché à un mur, ou
     * recharge pendant la course de chakra ou une technique) ; sinon une phrase courte prête à afficher (« Tu es à
     * terre. »). Couvre KO, mort, douleur, ATA, porté, ligoté, menotté, étourdi, cinématique, douane, création, sélection,
     * mode staff, construction, créatif, spectateur… La recharge est aussi refusée pendant une action tenue : soin, prise
     * à la gorge, portage, fouille, sceau, méditation.
     */
    String refus(Player p, Action action);

    default boolean peut(Player p, Action action) { return refus(p, action) == null; }

    /** La cible peut-elle recevoir un coup ou un effet (étourdi, recul) ? */
    boolean peutViser(Player attaquant, Entity cible);

    /** Cette entité est un joueur KO, à terre ou inconscient : un corps que rien ne pousse ni n'attire. */
    boolean estKo(Entity e);

    /** Accroché à un mur (mobilité Reborn) : l'arme se range, les coups Reborn du mur prennent la suite. */
    boolean auMur(Player p);

    /** Affinité manquante pour cette nature (phrase prête à afficher), ou null si permis ou sans nature. */
    String refusNature(Player p, String nature);

    /* ------------------------------------------------------------------ techniques du personnage */

    /**
     * Une technique que le moteur de combat sait lancer.
     *
     * @param id          identifiant stable, {@code [a-z0-9_]{1,48}} : il est rangé dans les personnages, ne jamais le changer
     * @param nom         nom affiché
     * @param nature      « katon », « suiton », « futon », « doton », « raiton » ; null si elle appartient à un style
     * @param style       nom du style qui la lance ; null si tous les styles la lancent
     * @param palier      0, 1, 2… : sa ligne dans l'arbre du moteur
     * @param points      points d'arbre qu'elle demande (0 = rien à payer : reste le droit, {@link CatalogueCombat#debloquee})
     * @param description une phrase courte
     */
    record TechniqueCombat(String id, String nom, String nature, String style, int palier, int points, String description) { }

    /** Ce que le moteur de combat sait de ses techniques, demandé à chaque besoin : rien n'est recopié. */
    interface CatalogueCombat {
        /** Toutes les techniques ouvertes sur ce serveur, chacune une seule fois. */
        List<TechniqueCombat> techniques();

        /**
         * Cette technique est-elle ouverte au personnage actif de ce joueur : payée dans l'arbre du moteur si elle coûte des
         * points, et ni réservée à un clan qu'il n'a pas, ni fermée aux joueurs ? Faux : elle ne lui est jamais proposée.
         */
        boolean debloquee(Player p, String id);

        /**
         * La même chose sans l'arbre : ni réservée à un clan qu'il n'a pas, ni fermée aux joueurs. Faux : ce n'est pas au
         * joueur de la débloquer, et il ne peut pas l'avoir perdue exprès.
         */
        default boolean permise(Player p, String id) { return true; }
    }

    /** Le moteur de combat se présente, à son démarrage et après chaque rechargement ; null quand il s'arrête. */
    default void catalogue(CatalogueCombat catalogue) { }

    /**
     * Le personnage peut-il lancer cette technique : la connaît-il, est-elle dans ses emplacements ? null = oui, sinon une
     * phrase courte prête à afficher. À demander juste avant de lancer, après {@link #refus} et {@link #refusNature}.
     */
    default String refusTechnique(Player p, String id) { return null; }

    /** La technique vient de partir (payée, geste commencé) : sa maîtrise monte. */
    default void lancee(Player p, String id) { }

    /* ------------------------------------------------------------------ chakra */

    /** Chakra courant du personnage actif, en points ; 0 sans personnage. */
    double chakra(Player p);

    double chakraMax(Player p);

    /** Coût réel d'une technique pour ce personnage (réduction de la stat Contrôle comprise). */
    double cout(Player p, double base);

    /** Paie {@link #cout} si la réserve suffit ; sinon ne touche à rien et renvoie faux. */
    boolean payer(Player p, double base);

    /**
     * Rend le chakra de {@code secondes} de recharge maintenue : le moteur dit combien de temps, Reborn décide de la
     * quantité ({@code combat.recharge-par-seconde}, nourriture comprise), rembourse d'abord une dette d'épuisement et
     * s'arrête à la réserve pleine. Un moteur de combat n'ajoute <b>jamais</b> de chakra lui-même. À appeler à chaque
     * tick : le droit de recharger ({@link Action#RECHARGE}) est revérifié à chaque fois.
     *
     * @return les points rendus, dette remboursée comprise ; 0 si c'est refusé ou si la réserve est déjà pleine
     */
    double regenerer(Player p, double secondes);

    /* ------------------------------------------------------------------ dégâts */

    /** Dégâts d'un coup simple après les stats (Taïjutsu à mains nues, Kenjutsu armé). */
    double degatsCoup(Player p, double base, boolean arme);

    /** Dégâts d'une technique : base × {@code combat.technique-facteur}, puis la stat Chakra. */
    double degatsTechnique(Player p, double base);

    /**
     * Porte un coup : vérifie le droit de frapper et la cible, applique les stats, ouvre l'attribution (nature, critique,
     * journal, blessure), puis appelle {@code infliger} avec le montant final. {@code infliger} doit appeler
     * {@code cible.damage(montant, …)} avec l'attaquant pour cause — jamais {@code setHealth}. Un coup mortel devient un
     * KO attribué à l'attaquant.
     */
    Issue porter(Coup coup, DoubleConsumer infliger);

    /** {@link #porter(Coup, DoubleConsumer)} avec les dégâts standard ({@code cible.damage(montant, attaquant)}). */
    default Issue porter(Coup coup) {
        return porter(coup, d -> {
            coup.cible().setNoDamageTicks(0);
            coup.cible().damage(d, coup.attaquant());
        });
    }

    /** Annonce un étourdi du moteur de combat au service des états (plus de technique, d'objet, de projectile). */
    void etourdir(Player p, long dureeMs);

    /** L'étourdi du moteur est levé avant l'heure. Ne touche pas un étourdi posé par un autre système. */
    void finEtourdi(Player p);

    /** Le moteur de combat lève ou baisse la garde de ce joueur : les autres systèmes ne voient que ce qu'il annonce ici. */
    void garde(Player p, boolean levee);

    /** En garde dans le moteur de combat (la garde du mur est celle de ShinobiCombat). */
    boolean enGarde(Player p);

    /**
     * Le moteur de combat dit où en est ce joueur : un style pris ou non, un geste (coup, technique, esquive) en cours ou
     * non. Les autres systèmes laissent alors leurs touches et leurs sauts au style.
     */
    void geste(Player p, boolean enStyle, boolean enGeste);

    /** Un style de combat est pris. */
    boolean enStyle(Player p);

    /** {@link #enStyle}, ou faux si aucun moteur de combat ne tourne. */
    static boolean styleDe(Player p) {
        CombatService s = get();
        return s != null && s.enStyle(p);
    }

    /** Un coup, une technique ou une esquive du style est en cours. */
    boolean enGeste(Player p);

    /* ------------------------------------------------------------------ personnage */

    /** Identifiant du personnage actif, ou null : ranger la progression par personnage, jamais par compte. */
    UUID personnage(Player p);

    /** Clan du personnage actif tel qu'il est enregistré (« Kaguya », ou un nom de famille libre), ou null. */
    String clan(Player p);

    /**
     * Le stade qu'un moteur de combat peut ouvrir pour ce dōjutsu (« sharingan »), selon la fiche du personnage : clan ou
     * œil greffé, œil qui voit, stade écrit dans la fiche. 0 = pas de droit, ou pas encore éveillé.
     */
    default int dojutsu(Player joueur, String type) { return 0; }

    /** Le service, ou null (ShinobiCore absent ou trop ancien). */
    static CombatService get() {
        try {
            return Bukkit.getServicesManager().load(CombatService.class);
        } catch (Throwable t) {
            return null;
        }
    }
}
