package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Issue;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Règles pures du pont : aucun appel au serveur ni au moteur de combat, tout est testé. */
public final class Regles {

    /* Messages du mod vers le serveur (premier octet). */
    public static final int BONJOUR = 1, COUP = 2, COUP_LOURD = 3, LOURD_RELACHE = 4, FOURREAU = 5, SAUT = 9,
            ESQUIVE = 10, GARDE = 11, DOUBLE_APPUI = 12, STYLE = 13, TECHNIQUE = 14, ARBRE = 15, COULEUR = 16,
            RECHARGE = 17, RAPPORT = 18, TENUE = 20, VISEE = 21;
    /**
     * Message du serveur vers le mod, ajouté par Reborn : nombre, puis numéros des styles fermés à ce joueur. La roue ne les
     * montre plus. Loin des numéros du développeur (1 à 17, 40 à 43) ; un mod qui ne le connaît pas l'ignore.
     */
    public static final int STYLES_FERMES = 60;
    /** Longueur, en signes, que l'écran des emplacements affiche d'une description. */
    private static final int RESUME = 300;

    private static final Set<String> NATURES = Set.of("katon", "suiton", "futon", "doton", "raiton");
    /** La foudre noire est du Raiton : même affinité, mêmes dégâts. */
    private static final String FOUDRE_NOIRE = "kaminari";
    /** Les feux du clan Uchiha et de ses corbeaux : du Katon par les dégâts, sans parchemin ni affinité. */
    private static final Set<String> FEUX = Set.of("clan_uchiha_boule", "clan_uchiha_flamme", "clan_uchiha_fin", "corbeau_feu");
    /** Début du nom des coups et des techniques qu'on ne tient que de sa lignée. */
    private static final List<String> LIGNEES = List.of("clan_", "juken_", "os_", "corbeau_");
    /** Une fois lancés, ils frappent plusieurs fois et seuls : leur auteur ne choisit plus d'achever quelqu'un. */
    private static final Set<String> CONTINUS = Set.of("juken_64", "juken_64_rafale", "juken_kaiten",
            "ken_ruee", "ken_ciel", "ken_estoc", "ken_hproue", "ken_hmeule", "ken_hharpon", "ken_hrempart",
            "tai_singe", "tai_renverse", "tai_monde");
    /**
     * Techniques de style payées en chakra, nom par nom : les coups gratuits du sabre commencent aussi par « ken_ », ceux de
     * l'épée lourde par « ken_h ». Sans les Lions Jumeaux, qui durent 20 s et valent déjà plusieurs enchaînements.
     */
    private static final Set<String> PAYANTES = Set.of("juken_kaiten", "juken_64", "juken_64_rafale",
            "ken_lune", "ken_estoc", "ken_ombre", "ken_montante", "ken_ruee", "ken_ciel",
            "ken_hfaille", "ken_hrevers", "ken_hproue", "ken_hharpon", "ken_hmeule", "ken_hmontagne", "ken_hrempart",
            "tai_ouragan", "tai_singe", "tai_envol", "tai_renverse", "tai_meteore", "tai_monde");
    /** Le mod vise au plus à cette distance de lui-même ; au-delà, le message est inventé. */
    private static final double VISEE_MAX = 64;
    /** Réserve d'un personnage neuf, celle que valent les 100 points de jauge du PNJ d'entraînement. */
    private static final double RESERVE_PNJ = 16000;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,48}");

    private Regles() { }

    /** Un identifiant de technique recopié dans le journal ou cherché dans une table : court et simple, ou refusé. */
    public static boolean idValide(String id) { return id != null && ID.matcher(id).matches(); }

    /** « katon_boule » → « katon », « kaminari_sphere » → « raiton » ; null si la technique n'a pas de nature. */
    public static String nature(String id) {
        if (id == null) return null;
        int i = id.indexOf('_');
        String tete = i < 0 ? id : id.substring(0, i);
        return tete.equals(FOUDRE_NOIRE) ? "raiton" : NATURES.contains(tete) ? tete : null;
    }

    /** La nature des dégâts d'une technique. {@link #nature}, elle, dit ce qui s'apprend et demande une affinité. */
    public static String natureDuCoup(String id) { return id != null && FEUX.contains(id) ? "katon" : nature(id); }

    /**
     * Ce qui frappe en technique (stat Chakra) : les natures, les feux Uchiha et l'énergie divergente des poings. Le Juken et
     * le Kenjutsu coûtent du chakra mais restent des coups.
     */
    public static boolean technique(String id) { return natureDuCoup(id) != null || id != null && id.startsWith("div_"); }

    /** « clan_uchiha_boule » : une technique de clan, qui se lance dans tous les styles. */
    public static boolean clan(String id) { return id != null && id.startsWith("clan_"); }

    /** Le moteur la range dans un style, mais elle part de tous. */
    public static boolean sansStyle(String id) { return nature(id) != null || clan(id); }

    /** Coup ou technique d'une lignée : la Copie de Jutsu ne la prend pas. */
    public static boolean lignee(String id) { return debut(LIGNEES, id) != null; }

    /** Un coup que son auteur a payé en chakra : il garde la stat de son style, sa force suit {@code degats-techniques-style}. */
    public static boolean payante(String id) { return id != null && PAYANTES.contains(id); }

    /** « ken_aura », « tai_aura » : on l'allume et on l'éteint, sans mouvement ; elle se paie tant qu'elle brûle. */
    public static boolean aura(String id) { return id != null && id.endsWith("_aura"); }

    /** « kaminari_sphere » → « kaminari » : la famille d'une technique, pour {@code familles-fermees}. */
    public static String famille(String id) {
        int i = id == null ? -1 : id.indexOf('_');
        return i < 0 ? "" : id.substring(0, i);
    }

    /** Le point visé, envoyé par le mod : des nombres, et assez près de ce joueur. */
    public static boolean viseeValide(double dx, double dy, double dz) {
        double d = dx * dx + dy * dy + dz * dz;
        return Double.isFinite(d) && d <= VISEE_MAX * VISEE_MAX;
    }

    public static boolean continu(String id) { return id != null && CONTINUS.contains(id); }

    /** Le plus long de ces débuts de nom qui va à ce nom, ou null. */
    public static String debut(Collection<String> debuts, String nom) {
        return nom == null ? null : debuts.stream().filter(nom::startsWith).max(Comparator.comparingInt(String::length)).orElse(null);
    }

    /** Le coup a-t-il porté ? À terre, toujours. Sinon il faut aussi l'accord du moteur : une technique gardée n'a pas porté. */
    public static boolean porte(Issue issue, boolean accepte) { return issue == Issue.KO || issue.porte() && accepte; }

    /** Tout style est une arme (os compris : ils servent de lames), sauf les poings (3), les jambes (4) et les paumes du Juken (10). */
    public static boolean arme(int style) { return style > 0 && style != 3 && style != 4 && style != 10; }

    public static Action coup(int style) { return arme(style) ? Action.COUP_ARME : Action.COUP_MAINS; }

    /**
     * Changer de style remet le geste à zéro : refusé en plein coup, en pleine esquive et étourdi, sinon la récupération
     * est gratuite. Sauf étourdi à mains nues : il n'y a rien à annuler, et sans style on ne peut ni garder ni esquiver.
     * Le refuser enfermait celui qu'on attaque désarmé dans l'enchaînement de l'autre.
     */
    public static boolean peutChangerDeStyle(int actuel, boolean occupe, boolean etourdi) {
        return !occupe && (!etourdi || actuel == 0);
    }

    /** Part de la réserve, de 0 à 100 : l'unité que la jauge du mod sait afficher. */
    public static float pourcent(double chakra, double max) {
        if (!(max > 0) || !(chakra > 0)) return 0f;
        return (float) Math.min(100.0, chakra * 100.0 / max);
    }

    /**
     * Coût en part de la réserve, arrondi au-dessus : le mod n'annonce jamais « possible » une technique que le serveur
     * refusera. Au plus 127, au-delà la technique dépasse de toute façon la réserve.
     */
    public static int coutPourcent(double cout, double max) {
        if (!(cout > 0)) return 0;
        if (!(max > 0)) return 127;
        return (int) Math.min(127, Math.ceil(cout * 100.0 / max - 1e-9));
    }

    /** Des points de la jauge du moteur (0 à 100) en points de chakra : ce qui brûle chez un personnage neuf. */
    public static double points(double jauge) { return Math.max(0, jauge) * RESERVE_PNJ / 100.0; }

    /** Un coût en points de chakra, ramené à la jauge du PNJ d'entraînement (0 à 100). */
    public static int coutPnj(int points) { return (int) Math.clamp(Math.ceil(points * 100.0 / RESERVE_PNJ), 0, 100); }

    /**
     * Ce que le mod répond lui-même avant d'envoyer la touche, avec la jauge reçue (en demi-points) et la table des
     * coûts. Faux : il affiche déjà « Pas assez de chakra », le serveur se tait.
     */
    public static boolean modAccepte(float jauge, int coutPourcent) {
        return Math.round(Math.max(0f, Math.min(100f, jauge)) * 2f) >= 2 * coutPourcent;
    }

    /** Une description coupée entre deux phrases : l'écran des emplacements coupe à 300 signes, au milieu d'un mot. */
    public static String resume(String texte) {
        if (texte == null || texte.length() <= RESUME) return texte;
        int fin = texte.lastIndexOf(". ", RESUME - 1);
        return fin < 0 ? texte : texte.substring(0, fin + 1);
    }

    /** Un nom de clan ou de style sans casse ni accents, comme dans le créateur de personnage. */
    public static String cle(String nom) {
        if (nom == null) return "";
        return Normalizer.normalize(nom.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /**
     * Les noms d'une ligne de réglage (clans, techniques) : une liste, ou un nom écrit sans crochets
     * ({@code griffes: Inuzuka}), sinon ignoré par Bukkit, ce qui ouvrait le style à tous.
     */
    public static List<String> clans(Object valeur) {
        if (valeur == null) return List.of();
        Stream<?> noms = valeur instanceof Collection<?> l ? l.stream() : Stream.of(valeur.toString().split(","));
        return noms.filter(Objects::nonNull).map(n -> n.toString().strip()).filter(n -> !n.isEmpty()).toList();
    }

    /** Liste vide : ouvert à tous. */
    public static boolean clanPermis(List<String> clans, String clan) {
        return clans.isEmpty() || !cle(clan).isEmpty() && clans.stream().anyMatch(c -> cle(c).equals(cle(clan)));
    }

    /** « Style Shikotsumyaku réservé au clan Kaguya. », « Technique réservée au clan Uchiha. » */
    public static String reserve(String quoi, List<String> clans) {
        int n = clans.size();
        String l = n < 2 ? String.join("", clans) : String.join(", ", clans.subList(0, n - 1)) + " et " + clans.get(n - 1);
        return quoi + (n < 2 ? " au clan " : " aux clans ") + l + ".";
    }
}
