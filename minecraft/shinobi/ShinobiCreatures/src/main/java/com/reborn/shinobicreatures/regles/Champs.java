package com.reborn.shinobicreatures.regles;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.reborn.shinobicreatures.Lecture;
import com.reborn.shinobicreatures.ValeurInvalide;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Lecture stricte d'un objet JSON, pour le fichier des règles comme pour les ordres du panel : mauvais genre, champ absent
 * ou valeur hors bornes lèvent {@link ValeurInvalide}, dont le message nomme le champ et ses bornes.
 */
public final class Champs {

    /** Un pseudo ou un nom montré au staff : pas de caractère de contrôle. */
    private static final Pattern IMPRIMABLE = Pattern.compile("[^\\p{Cntrl}]*");

    private Champs() {}

    public static JsonObject objet(JsonElement e, String nom) {
        if (e == null || !e.isJsonObject()) throw new ValeurInvalide(nom + " : objet attendu.");
        return e.getAsJsonObject();
    }

    public static JsonArray liste(JsonObject o, String nom, int max) {
        JsonElement e = o.get(nom);
        if (e == null || !e.isJsonArray()) throw new ValeurInvalide(nom + " : liste attendue.");
        JsonArray a = e.getAsJsonArray();
        if (a.size() > max) throw new ValeurInvalide(nom + " : " + max + " au plus.");
        return a;
    }

    public static boolean absent(JsonObject o, String nom) {
        return !o.has(nom) || o.get(nom).isJsonNull();
    }

    public static double nombre(JsonObject o, String nom, double min, double max) {
        JsonPrimitive p = primitive(o, nom);
        double x = p != null && p.isNumber() ? p.getAsDouble() : Double.NaN;
        if (!(x >= min && x <= max)) {
            throw new ValeurInvalide(nom + " : de " + virgule(min) + " à " + virgule(max) + ".");
        }
        return x;
    }

    public static int entier(JsonObject o, String nom, int min, int max) {
        JsonPrimitive p = primitive(o, nom);
        double x = p != null && p.isNumber() ? p.getAsDouble() : Double.NaN;
        if (!(x >= min && x <= max) || x != Math.rint(x)) {
            throw new ValeurInvalide(nom + " : de " + min + " à " + max + ".");
        }
        return (int) x;
    }

    public static long instant(JsonObject o, String nom) {
        return (long) nombre(o, nom, 0, 1e15);
    }

    public static boolean booleen(JsonObject o, String nom) {
        JsonPrimitive p = primitive(o, nom);
        if (p == null || !p.isBoolean()) throw new ValeurInvalide(nom + " : vrai ou faux attendu.");
        return p.getAsBoolean();
    }

    public static String texte(JsonObject o, String nom, int min, int max) {
        return texte(o.get(nom), nom, min, max);
    }

    public static String texte(JsonElement e, String nom, int min, int max) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new ValeurInvalide(nom + " : texte attendu.");
        }
        String s = e.getAsString();
        if (s.length() < min || s.length() > max || !IMPRIMABLE.matcher(s).matches()) {
            throw new ValeurInvalide(nom + " : de " + min + " à " + max + " caractères.");
        }
        return s;
    }

    private static JsonPrimitive primitive(JsonObject o, String nom) {
        JsonElement e = o.get(nom);
        return e != null && e.isJsonPrimitive() ? e.getAsJsonPrimitive() : null;
    }

    private static String virgule(double x) {
        return Lecture.ecrire(x).replace('.', ',').toLowerCase(Locale.ROOT);
    }
}
