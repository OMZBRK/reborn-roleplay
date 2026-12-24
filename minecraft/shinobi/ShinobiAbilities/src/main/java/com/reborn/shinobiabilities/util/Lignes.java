package com.reborn.shinobiabilities.util;

import java.util.ArrayList;
import java.util.List;

/** Un texte long en lignes courtes, coupé entre les mots : une bulle d'objet ne revient jamais à la ligne d'elle-même. */
public final class Lignes {

    private Lignes() {}

    /** Aucune ligne pour un texte vide ; un mot plus long que {@code largeur} reste entier sur la sienne. */
    public static List<String> couper(String texte, int largeur) {
        List<String> out = new ArrayList<>();
        if (texte == null || texte.isBlank()) return out;
        StringBuilder ligne = new StringBuilder();
        // l'espace insécable reste collée à son mot : pas de « : » ni de « ! » seul en début de ligne
        for (String mot : texte.strip().split("[ \\t\\r\\n]+")) {
            if (!ligne.isEmpty() && ligne.length() + 1 + mot.length() > largeur) {
                out.add(ligne.toString());
                ligne.setLength(0);
            }
            if (!ligne.isEmpty()) ligne.append(' ');
            ligne.append(mot);
        }
        out.add(ligne.toString());
        return out;
    }
}
