package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService.Action;

import java.text.Normalizer;
import java.util.Collection;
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
            RECHARGE = 17, RAPPORT = 18;
    /**
     * Message du serveur vers le mod, ajouté par Reborn : nombre, puis numéros des styles fermés à ce joueur. La roue ne les
     * montre plus. Loin des numéros du développeur (1 à 15, 40 à 43) ; un mod qui ne le connaît pas l'ignore.
     */
    public static final int STYLES_FERMES = 60;

    private static final Set<String> NATURES = Set.of("katon", "suiton", "futon", "doton", "raiton");
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,48}");

    private Regles() { }

    /** Un identifiant de technique recopié dans le journal ou cherché dans une table : court et simple, ou refusé. */
    public static boolean idValide(String id) { return id != null && ID.matcher(id).matches(); }

    /** « katon_boule » → « katon » ; null si la technique n'a pas de nature. */
    public static String nature(String id) {
        if (id == null) return null;
        int i = id.indexOf('_');
        String tete = i < 0 ? id : id.substring(0, i);
        return NATURES.contains(tete) ? tete : null;
    }

    /** Techniques payées en chakra : les cinq natures et l'énergie divergente des poings. */
    public static boolean technique(String id) { return nature(id) != null || id != null && id.startsWith("div_"); }

    /** Tout style est une arme (os compris : ils servent de lames), sauf les poings (3) et les jambes (4). */
    public static boolean arme(int style) { return style > 0 && style != 3 && style != 4; }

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

    /**
     * Ce que le mod répond lui-même avant d'envoyer la touche, avec la jauge reçue (en demi-points) et la table des
     * coûts. Faux : il affiche déjà « Pas assez de chakra », le serveur se tait.
     */
    public static boolean modAccepte(float jauge, int coutPourcent) {
        return Math.round(Math.max(0f, Math.min(100f, jauge)) * 2f) >= 2 * coutPourcent;
    }

    /** Un nom de clan ou de style sans casse ni accents, comme dans le créateur de personnage. */
    public static String cle(String nom) {
        if (nom == null) return "";
        return Normalizer.normalize(nom.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /**
     * Les clans d'une ligne de {@code styles-reserves} : une liste, ou un nom écrit sans crochets ({@code griffes: Inuzuka}),
     * sinon ignoré par Bukkit, ce qui ouvrait le style à tous.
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

    /** « Style Shikotsumyaku réservé au clan Kaguya. » */
    public static String reserve(String style, List<String> clans) {
        int n = clans.size();
        String l = n < 2 ? String.join("", clans) : String.join(", ", clans.subList(0, n - 1)) + " et " + clans.get(n - 1);
        return "Style " + style + " réservé " + (n < 2 ? "au clan " : "aux clans ") + l + ".";
    }
}
