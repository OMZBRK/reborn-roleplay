package com.reborn.shinobicore.inventory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Où et comment un objet tient sur le corps (mêmes champs que {@code CosmeticTransform} côté mod), <b>toujours dans les
 * bornes</b> : chaque lecture renvoie un placement valable ou null. Sans dépendance à Bukkit.
 */
public record Placement(String ancre, double x, double y, double z, double rx, double ry, double rz, double taille) {

    /** Ancres du mod ({@code CosmeticTransform.Anchor}). */
    static final Set<String> ANCRES = Set.of("RIGHT_HAND", "LEFT_HAND", "HEAD", "NECK", "TORSO", "PELVIS", "RIGHT_ARM", "LEFT_ARM");
    static final double POSITION_MAX = 4, TAILLE_MIN = 0.05, TAILLE_MAX = 5;
    static final int MODELE_MAX = 128;
    private static final Pattern MODELE = Pattern.compile("[a-z0-9_.-]+(:[a-z0-9_./-]+)?");

    /** Identifiant de modèle recevable ({@code nexo:lance_marlin}, ou le nom d'un emplacement). */
    static boolean modele(String s) {
        return s != null && s.length() <= MODELE_MAX && MODELE.matcher(s).matches();
    }

    /** Fin de clé d'un objet porté sur la tête : le même masque, au visage et dans le dos, a deux placements par défaut. */
    static final String TETE = "@tete";

    /** Clé d'un placement par défaut : un modèle, suivi de {@value #TETE} s'il est porté sur la tête. */
    static boolean cle(String s) {
        return modele(s != null && s.endsWith(TETE) ? s.substring(0, s.length() - TETE.length()) : s);
    }

    /** Le placement s'il tient dans les bornes, sinon null. */
    static Placement de(String ancre, double x, double y, double z, double rx, double ry, double rz, double taille) {
        String a = ancre == null ? "" : ancre.trim().toUpperCase(Locale.ROOT);
        if (!ANCRES.contains(a)) return null;
        for (double p : new double[] {x, y, z}) if (!(Math.abs(p) <= POSITION_MAX)) return null;   // NaN refusé aussi
        for (double r : new double[] {rx, ry, rz}) if (!Double.isFinite(r)) return null;
        if (!(taille >= TAILLE_MIN && taille <= TAILLE_MAX)) return null;
        return new Placement(a, arrondi(x), arrondi(y), arrondi(z), angle(rx), angle(ry), angle(rz), arrondi(taille));
    }

    /** {@code TORSO,x,y,z,rx,ry,rz,taille} : format des placements du joueur ({@code cos:tf}). */
    static Placement lireCompact(String s) {
        String[] t = s == null ? new String[0] : s.split(",", -1);
        if (t.length != 8) return null;
        double[] v = new double[7];
        try {
            for (int i = 0; i < 7; i++) v[i] = Double.parseDouble(t[i + 1].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return de(t[0], v[0], v[1], v[2], v[3], v[4], v[5], v[6]);
    }

    String compact() {
        return ancre + "," + x + "," + y + "," + z + "," + rx + "," + ry + "," + rz + "," + taille;
    }

    /** JSON du mod (Gson, champs de {@code CosmeticTransform}) ; ancre et taille obligatoires, le reste vaut 0. */
    static Placement lireJson(String s) {
        try {
            JsonElement e = JsonParser.parseString(s);
            if (!e.isJsonObject()) return null;
            JsonObject o = e.getAsJsonObject();
            if (!o.has("anchor") || !o.has("scale")) return null;
            return de(o.get("anchor").getAsString(), n(o, "posX"), n(o, "posY"), n(o, "posZ"), n(o, "rotX"), n(o, "rotY"),
                n(o, "rotZ"), n(o, "scale"));
        } catch (RuntimeException e) {   // JSON cassé, texte à la place d'un nombre…
            return null;
        }
    }

    private static double n(JsonObject o, String k) {
        return o.has(k) ? o.get(k).getAsDouble() : 0;
    }

    JsonObject json() {
        JsonObject o = new JsonObject();
        o.addProperty("anchor", ancre);
        o.addProperty("posX", x);
        o.addProperty("posY", y);
        o.addProperty("posZ", z);
        o.addProperty("rotX", rx);
        o.addProperty("rotY", ry);
        o.addProperty("rotZ", rz);
        o.addProperty("scale", taille);
        return o;
    }

    /** Entrée de {@code placements.yml} ; null si elle est illisible ou hors bornes. */
    static Placement lireMap(Map<?, ?> m) {
        if (!(m.get("position") instanceof java.util.List<?> p) || p.size() != 3
                || !(m.get("rotation") instanceof java.util.List<?> r) || r.size() != 3) return null;
        try {
            return de(String.valueOf(m.get("ancre")), d(p.get(0)), d(p.get(1)), d(p.get(2)), d(r.get(0)), d(r.get(1)), d(r.get(2)),
                d(m.get("taille")));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double d(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(o));
    }

    /** Dix-millième de bloc : invisible à l'œil, et le fichier reste lisible. */
    private static double arrondi(double v) {
        return Math.round(v * 1e4) / 1e4;
    }

    private static double angle(double a) {
        double r = arrondi(((a % 360) + 540) % 360 - 180);
        return r == 0 ? 0 : r;   // jamais « -0.0 »
    }
}
