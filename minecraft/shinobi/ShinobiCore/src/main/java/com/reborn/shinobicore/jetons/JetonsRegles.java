package com.reborn.shinobicore.jetons;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.staff.panel.StaffGrades;

import java.util.Locale;

/**
 * Les règles du don de jetons par le staff (F7 › Outils › Jetons, {@code /emplacements jeton}, {@code /stats jeton}).
 * Rien de Bukkit ici : testé sans serveur. Le don lui-même est fait par {@link JetonsService}.
 */
public final class JetonsRegles {

    /** Grade à partir duquel on donne des jetons. Le Poste de garde et les deux commandes lisent cette valeur. */
    public static final int GRADE_MIN = StaffGrades.MODO;
    /** Quantité la plus grande d'un don fait depuis le Poste de garde. Les commandes n'ont que {@link #SOLDE_MAX}. */
    public static final int PAR_DON_MAX = 10;
    public static final int SOLDE_MAX = 999;
    public static final int MOTIF_MAX = 160;

    private JetonsRegles() { }

    public enum Type {
        /** Change une technique posée ; appartient au <b>personnage</b>. */
        TECHNIQUE("technique", "de technique"),
        /** Rend les points de stats ; appartient au <b>compte</b>. */
        STATS("stats", "de réinitialisation des stats");

        private final String id, suite;

        Type(String id, String suite) { this.id = id; this.suite = suite; }

        public String id() { return id; }

        /** « 1 jeton de technique », « 3 jetons de technique ». */
        public String compte(int n) { return n + (Math.abs(n) > 1 ? " jetons " : " jeton ") + suite; }

        public static Type lire(String s) {
            for (Type t : values()) if (t.id.equals(s == null ? "" : s.toLowerCase(Locale.ROOT))) return t;
            return null;
        }
    }

    /**
     * Solde après un changement : jamais sous zéro, sans débordement. On ne monte pas au-dessus de {@link #SOLDE_MAX}, mais
     * un solde d'avant cette limite n'est pas rogné : donner ne retire jamais rien.
     */
    public static int solde(int avant, long delta) {
        return (int) Math.clamp(Math.clamp(delta, -(long) Integer.MAX_VALUE, Integer.MAX_VALUE) + avant, 0L, (long) Math.max(avant, SOLDE_MAX));
    }

    /** Une demande du Poste de garde, lue et contrôlée ; {@code refus} non nul = rien à faire. */
    public record Demande(Type type, int n, String motif, String refus) { }

    /** {@code n} doit être un vrai entier JSON de 1 à {@link #PAR_DON_MAX} : ni texte, ni nombre à virgule. */
    public static Demande lire(JsonObject in) {
        Type type = Type.lire(texte(in, "type"));
        if (type == null) return refus("Choisis d'abord le type de jeton.");
        int n;
        try {
            var e = in.get("n");
            if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return refus("Quantité illisible.");
            n = e.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) { return refus("Quantité illisible."); }
        if (n < 1 || n > PAR_DON_MAX) return refus("De 1 à " + PAR_DON_MAX + " jetons par don.");
        return new Demande(type, n, motif(texte(in, "motif")), null);
    }

    private static Demande refus(String m) { return new Demande(null, 0, "", m); }

    /** Une seule ligne, sans code couleur ni caractère de contrôle. */
    public static String motif(String s) {
        String m = s == null ? "" : s.replaceAll("[\\p{Cntrl}§]+", " ").replaceAll(" {2,}", " ").trim();
        return m.length() > MOTIF_MAX ? m.substring(0, MOTIF_MAX).trim() : m;
    }

    private static String texte(JsonObject o, String k) {
        var e = o.get(k);
        return e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
    }

    /** Le détail écrit au journal : « +3 · technique · 1 → 4 · motif : récompense ». */
    public static String detail(Type t, int avant, int apres, String motif) {
        int d = apres - avant;
        return (d > 0 ? "+" : "") + d + " · " + t.id() + " · " + avant + " → " + apres
                + (motif == null || motif.isEmpty() ? "" : " · motif : " + motif);
    }
}
