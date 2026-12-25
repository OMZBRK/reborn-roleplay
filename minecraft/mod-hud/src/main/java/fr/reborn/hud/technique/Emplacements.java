package fr.reborn.hud.technique;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Les emplacements de techniques vus du mod : lecture du canal {@code reborn:techniques} et règles d'affichage
 * (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §5). Rien de Minecraft ici, tout est testé. Le serveur décide ; ces règles ne
 * servent qu'à annoncer ce qu'il répondra.
 */
public final class Emplacements {

    public static final int VERSION = 1;
    /** Les touches 1 à 8 ; la barre du combat en a une neuvième, qui reste vide. */
    public static final int CASES = 8, BARRE = 9;

    /** Du plus haut au plus bas : l'ordre de la liste quand tout se pose partout. */
    private static final String RANGS = "SABCD";

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,48}");
    /** Longueur d'un texte reçu ; une description en a plus, autant que le serveur en envoie. */
    private static final int TEXTE_MAX = 160, DESCRIPTION_MAX = 300;
    private static final long MINUTE = 60_000L;

    private Emplacements() {}

    /* ================================================================ modèle */

    /**
     * Un emplacement ; {@code id} null = rien de posé. {@code rang} : D, C, B, A, S, ou vide. Répartition par rang : celui que
     * la case attend. Emplacements libres : celui de la technique posée, vide si la case l'est ou si le combat ne la connaît plus.
     */
    public record Case(String rang, String id, String nom, boolean perdu) {
        public boolean vide() { return id == null; }
    }

    /** Une technique connue du personnage ; {@code nature} ou {@code style} null quand elle n'en a pas. */
    public record Tech(String id, String nom, String rang, String nature, String style, String desc) {}

    /** Ce que lancent les touches. Éteint : la barre libre du combat. {@code libre} : une case prend n'importe quel rang. */
    public record Barre(boolean actif, boolean libre, List<Case> cases) {}

    /** L'écran. {@code prochain} : ms avant le prochain changement permis, à la réception ; {@code verrou} null = rien n'empêche. */
    public record Etat(boolean libre, List<Case> cases, int jetons, long prochain, double delaiJours, String verrou, List<Tech> techniques) {}

    public record Avis(boolean ok, String texte) {}

    /* ================================================================ lecture */

    /** Le message s'il est lisible et de notre version, sinon null. */
    public static JsonObject lire(String brut) {
        try {
            JsonElement e = JsonParser.parseString(brut);
            return e.isJsonObject() && nombre(e.getAsJsonObject(), "v", -1) == VERSION ? e.getAsJsonObject() : null;
        } catch (RuntimeException x) {
            return null;
        }
    }

    /** Null si le message ne dit pas clairement ce que lancent les touches : on garde alors ce qu'on savait. */
    public static Barre barre(JsonObject o) {
        if (!estBool(o, "actif")) return null;
        if (!o.get("actif").getAsBoolean()) return new Barre(false, false, List.of());
        List<Case> cases = cases(o);
        return cases.isEmpty() ? null : new Barre(true, vrai(o, "libre"), cases);
    }

    public static Etat etat(JsonObject o) {
        List<Case> cases = cases(o);
        if (cases.isEmpty()) return null;
        List<Tech> techs = new ArrayList<>();
        for (JsonObject t : objets(o, "techniques")) {
            String id = id(t);
            if (id == null) continue;
            String nom = texte(t, "nom");
            techs.add(new Tech(id, nom == null ? nomDe(id) : nom, rang(t), texte(t, "nature"), texte(t, "style"),
                texte(t, "desc", DESCRIPTION_MAX)));
        }
        return new Etat(vrai(o, "libre"), cases, (int) Math.max(0, nombre(o, "jetons", 0)), (long) Math.max(0, nombre(o, "prochain", 0)),
            Math.max(0, nombre(o, "delai", 0)), texte(o, "verrou"), List.copyOf(techs));
    }

    public static Avis avis(JsonObject o) {
        String t = texte(o, "texte");
        return t == null ? null : new Avis(vrai(o, "ok"), t);
    }

    /** Autant de cases que le serveur en donne, huit au plus. Une case illisible reste, vide : les touches ne se décalent pas. */
    private static List<Case> cases(JsonObject o) {
        List<Case> l = new ArrayList<>();
        if (!o.has("cases") || !o.get("cases").isJsonArray()) return l;
        boolean libre = vrai(o, "libre");
        for (JsonElement e : o.getAsJsonArray("cases")) {
            if (l.size() == CASES) break;
            JsonObject c = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
            String id = id(c), nom = id == null ? null : texte(c, "nom");
            l.add(new Case(libre && id == null ? "" : rang(c), id, id == null || nom != null ? nom : nomDe(id),
                id != null && vrai(c, "perdu")));
        }
        return List.copyOf(l);
    }

    private static List<JsonObject> objets(JsonObject o, String cle) {
        List<JsonObject> l = new ArrayList<>();
        if (o.has(cle) && o.get(cle).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(cle);
            for (JsonElement e : a) if (e.isJsonObject()) l.add(e.getAsJsonObject());
        }
        return l;
    }

    /** L'identifiant sert de nom de fichier d'image : hors de l'alphabet du contrat, il n'existe pas. */
    private static String id(JsonObject o) {
        String s = texte(o, "id");
        return s != null && ID.matcher(s).matches() ? s : null;
    }

    private static String rang(JsonObject o) {
        String s = texte(o, "r");
        return s != null && s.length() == 1 && "DCBAS".contains(s.toUpperCase(Locale.ROOT)) ? s.toUpperCase(Locale.ROOT) : "";
    }

    private static String texte(JsonObject o, String cle) { return texte(o, cle, TEXTE_MAX); }

    private static String texte(JsonObject o, String cle, int max) {
        if (!o.has(cle) || !o.get(cle).isJsonPrimitive()) return null;
        String s = o.get(cle).getAsString().strip();
        return s.isEmpty() ? null : s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    private static double nombre(JsonObject o, String cle, double defaut) {
        if (!o.has(cle) || !o.get(cle).isJsonPrimitive() || !o.get(cle).getAsJsonPrimitive().isNumber()) return defaut;
        double d = o.get(cle).getAsDouble();
        return Double.isFinite(d) ? d : defaut;
    }

    private static boolean estBool(JsonObject o, String cle) {
        return o.has(cle) && o.get(cle).isJsonPrimitive() && o.get(cle).getAsJsonPrimitive().isBoolean();
    }

    /** Absent ou d'un autre type : faux, c'est ce que disait un serveur d'avant. */
    private static boolean vrai(JsonObject o, String cle) { return estBool(o, cle) && o.get(cle).getAsBoolean(); }

    /** « katon_boule » → « Katon boule », faute de mieux. */
    static String nomDe(String id) {
        String s = id.replace('_', ' ').strip();
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** « Katon : Boule de feu » ({@code katon_boule}) → « Boule de feu », là où la nature est écrite à côté. */
    public static String sansNature(String nom, String id) {
        int i = nom.indexOf(':'), j = id.indexOf('_');
        if (i < 0 || j < 0) return nom;
        String avant = Normalizer.normalize(nom.substring(0, i), Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String court = nom.substring(i + 1).strip();
        return court.isEmpty() || !avant.equals(id.substring(0, j)) ? nom : court;
    }

    /* ================================================================ barre imposée */

    /**
     * Ce que lisent les touches du combat : toujours un nouveau tableau (le mod écrit dans celui qu'il reçoit), la neuvième
     * case vide, et rien pour une technique perdue ou que le style pris ne sait pas lancer.
     */
    public static String[] imposee(List<Case> cases, Predicate<String> lancable) {
        String[] b = new String[BARRE];
        for (int i = 0; i < Math.min(CASES, cases.size()); i++) {
            Case c = cases.get(i);
            if (!c.vide() && !c.perdu() && lancable.test(c.id())) b[i] = c.id();
        }
        return b;
    }

    /* ================================================================ poser, échanger */

    /** Ce que fait un clic sur une technique de la liste. */
    public enum Geste { RIEN, POSER, ECHANGER, CONFIRMER }

    /**
     * @param n  l'emplacement choisi
     * @param id la technique cliquée, l'une de {@link #choix}
     */
    public static Geste geste(List<Case> cases, int n, String id) {
        Case c = n < 0 || n >= cases.size() ? null : cases.get(n);
        if (c == null || id == null) return Geste.RIEN;
        int deja = place(cases, id);
        if (deja >= 0 && !cases.get(deja).perdu()) return deja == n ? Geste.RIEN : Geste.ECHANGER;   // déjà posée : elle change de touche
        return c.vide() || c.perdu() ? Geste.POSER : Geste.CONFIRMER;
    }

    /** L'emplacement de cette technique, ou -1. */
    public static int place(List<Case> cases, String id) {
        for (int i = 0; i < cases.size(); i++) if (id != null && id.equals(cases.get(i).id())) return i;
        return -1;
    }

    /**
     * Ce que la liste propose pour un emplacement. Libre : tout, du rang S au rang D puis par nom. Un joueur connaît surtout
     * des D et des C ; en bas, ses quelques techniques rares, celles qu'il vient d'apprendre, ne se verraient qu'en défilant.
     * Par rang : celles du rang de la case, dans l'ordre du serveur.
     */
    public static List<Tech> choix(List<Tech> techs, boolean libre, String rang) {
        if (!libre) return techs.stream().filter(t -> t.rang().equals(rang)).toList();
        Collator noms = Collator.getInstance(Locale.FRENCH);
        return techs.stream().sorted(Comparator.comparingInt((Tech t) -> ordre(t.rang()))
            .thenComparing(t -> sansNature(t.nom(), t.id()), noms)).toList();
    }

    /** Un rang illisible passe en dernier. */
    private static int ordre(String rang) {
        int i = rang.isEmpty() ? -1 : RANGS.indexOf(rang);
        return i < 0 ? RANGS.length() : i;
    }

    /* ================================================================ phrases */

    /** Pourquoi une technique posée ne peut pas être changée maintenant ; null = elle peut. */
    public static String empechement(int jetons, long prochain) {
        if (prochain > 0) return "Prochain changement dans " + duree(prochain) + ".";
        return jetons <= 0 ? "Il te faut un jeton. Tu n'en as plus." : null;
    }

    /** « 1 jeton — il t'en restera 0. » */
    public static String prix(int jetons) {
        return "1 jeton — il t'en restera " + Math.max(0, jetons - 1) + ".";
    }

    /** Le délai annoncé avant de dépenser ; null s'il n'y en a pas. */
    public static String suite(double delaiJours) {
        return delaiJours <= 0 ? null : "Prochain changement dans " + duree(Math.round(delaiJours * 1440) * MINUTE) + ".";
    }

    /** La ligne sous les emplacements. */
    public static String solde(int jetons, long prochain) {
        String j = jetons <= 0 ? "Aucun jeton" : jetons == 1 ? "1 jeton" : jetons + " jetons";
        return prochain <= 0 ? j + " de changement" : j + "  ·  prochain changement dans " + duree(prochain);
    }

    /** La liste n'a rien à proposer ; {@code rang} null = tous les rangs sont admis. */
    public static String aucune(String rang) {
        return rang == null ? "Aucune technique apprise." : "Aucune technique de rang " + rang + " apprise.";
    }

    /** « 7 jours », « 3 j 4 h », « 5 h 12 min », « 12 min » : les mots du serveur, arrondis à la minute au-dessus. */
    public static String duree(long ms) {
        long min = Math.max(1, (ms + MINUTE - 1) / MINUTE);
        long j = min / 1440, h = min / 60 % 24, m = min % 60;
        if (j > 0) return h > 0 ? j + " j " + h + " h" : j == 1 ? "1 jour" : j + " jours";
        if (h > 0) return m > 0 ? h + " h " + m + " min" : h + " h";
        return m + " min";
    }

    /** Deux lettres pour une technique sans image : « Boule de feu » → « BF », « Éruption » → « ÉR ». */
    public static String initiales(String nom) {
        StringBuilder b = new StringBuilder(2);
        for (String mot : nom.split("[^\\p{L}\\p{N}]+")) {
            if (mot.length() > 2 && b.length() < 2) b.append(mot.charAt(0));
        }
        String lettres = nom.replaceAll("[^\\p{L}\\p{N}]", "");
        if (b.length() < 2) b.setLength(0);
        if (b.isEmpty()) b.append(lettres, 0, Math.min(2, lettres.length()));
        return b.toString().toUpperCase(Locale.FRENCH);
    }
}
