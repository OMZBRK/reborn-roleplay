package com.reborn.shinobicreatures.espece;

import java.util.List;
import java.util.Locale;

/** Une espèce, telle que décrite par son fichier {@code creatures/<id>.yml} (docs/technique/CREATURES.md §3.2). */
public record Espece(String id, String nom, String pluriel, boolean feminin, Base base, double vie, double degats,
                     double vitesse, double taille, Caractere caractere, Combat combat, Special special, Durees durees,
                     Sons sons, List<Butin> butin) {

    public enum Caractere { PASSIF, NEUTRE, AGRESSIF }

    public enum Genre { AUCUNE, CHARGE, BOND }

    /** Distances en blocs, durées en ticks. */
    public record Combat(double detection, double abandonDistance, int abandonTicks, double poursuite, int rechargeTicks,
                         double appelRayon, int appelNombre) {}

    public record Special(Genre genre, double degats, int rechargeTicks, double porteeMin, double porteeMax) {}

    public record Durees(int avertissement, int attaque, int preparation, int charge, int bond, int etourdi) {}

    public record Son(String son, float volume, float hauteur) {
        public boolean vide() { return son.isEmpty(); }
    }

    public record Sons(Son ambiance, Son blessure, Son mort, Son attaque, Son avertissement) {}

    public record Butin(String objet, int min, int max, double chance) {}

    public double largeur() { return base.largeur() * taille; }

    public double hauteur() { return base.hauteur() * taille; }

    /** « loup blanc » ou « loups blancs ». */
    public String compter(int nombre) {
        return (nombre > 1 ? pluriel : nom).toLowerCase(Locale.FRENCH);
    }

    /** Terminaison d'un participe : « posé », « posée », « posés », « posées ». */
    public String accord(int nombre) {
        return (feminin ? "e" : "") + (nombre > 1 ? "s" : "");
    }
}
