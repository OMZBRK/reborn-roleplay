package fr.reborn.combat;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Arts {
    private Arts() { }
    /* Privés dans le moteur, ouverts par l'adaptateur. */
    boolean creve(LivingEntity lanceur, LivingEntity sur, Location o, int num) { return false; }
    static void fin(String nom, Location l, float force, int num) { }
}
