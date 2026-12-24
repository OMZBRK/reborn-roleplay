package com.reborn.shinobicombat.combat;

import java.util.Locale;

/**
 * Où vivent encore les coups et la garde de ShinobiCombat ({@code m1.mode} de config.yml).
 *
 * <p>Décision du 23/12 : le moteur d'armes (plugin RebornCombat) remplace les M1 de Reborn. Il ne sait pas encore frapper
 * accroché à un mur : le combat de mur livré le 22/12 garde donc nos coups, et eux seuls.
 */
public enum M1Mode {
    /** Seulement accroché à un mur ou en bond de mur à mur (défaut). */
    MUR,
    /** Partout, comme avant RebornCombat. */
    PARTOUT,
    /** Nulle part. */
    AUCUN;

    public boolean permis(boolean auMur) {
        return this == PARTOUT || this == MUR && auMur;
    }

    /** Lecture tolérante ; {@link #MUR} si la valeur est vide ou inconnue. */
    public static M1Mode lire(String s) {
        if (s == null) return MUR;
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return MUR;
        }
    }
}
