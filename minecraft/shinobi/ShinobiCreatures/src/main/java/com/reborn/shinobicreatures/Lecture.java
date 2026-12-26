package com.reborn.shinobicreatures;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Lit les valeurs d'un fichier de réglages. Une valeur hors bornes est ramenée à la borne et signalée ; une valeur du
 * mauvais genre (un mot à la place d'un nombre) lève {@link ValeurInvalide}.
 */
public record Lecture(ConfigurationSection source, Consumer<String> avis) {

    public double nombre(String chemin, double defaut, double min, double max) {
        Object v = source.get(chemin);
        if (v == null) return defaut;
        if (!(v instanceof Number n) || !Double.isFinite(n.doubleValue())) {
            throw new ValeurInvalide(chemin + " : un nombre est attendu.");
        }
        double x = n.doubleValue();
        if (x >= min && x <= max) return x;
        double borne = Math.clamp(x, min, max);
        avis.accept(chemin + " : " + ecrire(x) + " est hors bornes, " + ecrire(borne) + " utilisé.");
        return borne;
    }

    public int entier(String chemin, int defaut, int min, int max) {
        double x = nombre(chemin, defaut, min, max);
        if (x != Math.rint(x)) throw new ValeurInvalide(chemin + " : un nombre entier est attendu.");
        return (int) x;
    }

    public boolean booleen(String chemin, boolean defaut) {
        Object v = source.get(chemin);
        if (v == null) return defaut;
        if (v instanceof Boolean b) return b;
        throw new ValeurInvalide(chemin + " : true ou false est attendu.");
    }

    public String texte(String chemin, String defaut, int max) {
        Object v = source.get(chemin);
        if (v == null) return defaut;
        if (v instanceof ConfigurationSection || v instanceof List<?>) {
            throw new ValeurInvalide(chemin + " : un texte est attendu.");
        }
        String s = String.valueOf(v).trim();
        if (s.length() > max) throw new ValeurInvalide(chemin + " : " + max + " caractères au plus.");
        return s;
    }

    /** Une valeur d'une liste fermée, écrite en minuscules dans le fichier. */
    public <E extends Enum<E>> E choix(String chemin, E defaut, Class<E> liste) {
        String s = texte(chemin, null, 40);
        if (s == null) return defaut;
        try {
            return Enum.valueOf(liste, s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            StringBuilder b = new StringBuilder();
            for (E c : liste.getEnumConstants()) b.append(b.isEmpty() ? "" : ", ").append(c.name().toLowerCase(Locale.ROOT));
            throw new ValeurInvalide(chemin + " : « " + s + " » inconnu (" + b + ").");
        }
    }

    /** 6 plutôt que 6.0. */
    public static String ecrire(double x) {
        return x == Math.rint(x) && Math.abs(x) < 1e15 ? String.valueOf((long) x) : String.valueOf(x);
    }
}
