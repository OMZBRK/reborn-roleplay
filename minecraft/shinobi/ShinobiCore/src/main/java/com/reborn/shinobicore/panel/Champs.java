package com.reborn.shinobicore.panel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Lecture stricte d'un objet JSON, pour nos fichiers comme pour les ordres du panel : mauvais genre, champ absent ou valeur
 * hors bornes lèvent {@link Invalide}, dont le message nomme le champ et ses bornes.
 */
public final class Champs {

    /** Une valeur refusée. Le message est une phrase en français, montrée telle quelle au staff. */
    public static final class Invalide extends RuntimeException {
        public Invalide(String message) {
            super(message, null, false, false);   // pas de trace : c'est une réponse, pas une panne
        }
    }

    public static final int NOM_MAX = 32;
    /** Celle d'un pseudo Minecraft. */
    public static final int AUTEUR_MAX = 16;
    /** Bord du monde. */
    private static final int BORD = 30_000_000;
    /** Lettres latines, accents compris : deux octets au plus chacune, c'est ce qui borne la taille du détail envoyé. */
    private static final Pattern NOM = Pattern.compile("[ -~\\u00A1-\\u024F&&[^\\u00A7]]{1," + NOM_MAX + "}");

    private Champs() {}

    public static JsonObject objet(JsonElement e, String nom) {
        if (e == null || !e.isJsonObject()) throw new Invalide(nom + " : objet attendu.");
        return e.getAsJsonObject();
    }

    public static JsonArray liste(JsonObject o, String nom) {
        if (!(o.get(nom) instanceof JsonArray a)) throw new Invalide(nom + " : liste attendue.");
        return a;
    }

    public static boolean absent(JsonObject o, String nom) {
        return !o.has(nom) || o.get(nom).isJsonNull();
    }

    public static long entier(JsonElement e, String nom, long min, long max) {
        double x = e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : Double.NaN;
        if (!(x >= min && x <= max) || x != Math.rint(x)) throw new Invalide(nom + " : de " + min + " à " + max + ".");
        return (long) x;
    }

    public static int entier(JsonObject o, String nom, int min, int max) {
        return (int) entier(o.get(nom), nom, min, max);
    }

    /** Heure en ms Unix. */
    public static long instant(JsonObject o, String nom) {
        return entier(o.get(nom), nom, 0, 1_000_000_000_000_000L);
    }

    public static int coordonnee(JsonObject o, String nom) { return entier(o, nom, -BORD, BORD); }

    public static boolean booleen(JsonObject o, String nom) {
        JsonElement e = o.get(nom);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
            throw new Invalide(nom + " : vrai ou faux attendu.");
        }
        return e.getAsBoolean();
    }

    public static String texte(JsonObject o, String nom, int min, int max) {
        JsonElement e = o.get(nom);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new Invalide(nom + " : texte attendu.");
        }
        String s = e.getAsString();
        if (s.length() < min || s.length() > max) throw new Invalide(nom + " : de " + min + " à " + max + " caractères.");
        return s;
    }

    public static String monde(JsonObject o) { return texte(o, "monde", 1, 128); }

    /** Nom donné par le staff, ou null s'il n'y en a pas. */
    public static String nom(JsonObject o) { return absent(o, "nom") ? null : nom(texte(o, "nom", 0, 128)); }

    public static String nom(String s) {
        String n = s.replace('’', '\'').strip();
        if (n.isEmpty()) return null;
        if (!NOM.matcher(n).matches()) throw new Invalide("nom : " + NOM_MAX + " caractères au plus : lettres latines, chiffres, ponctuation.");
        return n;
    }

    public static UUID uuid(JsonObject o, String nom) {
        try {
            return UUID.fromString(texte(o, nom, 36, 36));
        } catch (IllegalArgumentException e) {
            throw new Invalide(nom + " : identifiant de joueur attendu.");
        }
    }

    /** Des numéros, chacun une seule fois. */
    public static Set<Integer> ids(JsonObject o, String nom, int max) {
        JsonArray a = liste(o, nom);
        if (a.isEmpty() || a.size() > max) throw new Invalide(nom + " : de 1 à " + max + " numéros.");
        Set<Integer> ids = new LinkedHashSet<>();
        for (JsonElement e : a) ids.add((int) entier(e, nom, 1, Integer.MAX_VALUE));
        return ids;
    }

    /** Le pseudo gardé comme auteur : il vient du réseau et finit dans le tchat du staff. */
    public static String auteur(String pseudo) {
        String s = pseudo == null ? "" : pseudo.replaceAll("[\\p{Cntrl}§]", "");
        return s.length() > AUTEUR_MAX ? s.substring(0, AUTEUR_MAX) : s;
    }
}
