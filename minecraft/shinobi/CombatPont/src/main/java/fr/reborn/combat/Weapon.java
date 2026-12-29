package fr.reborn.combat;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Weapon {
    static final String[] NOMS = {};
    private Weapon() { }
    static int styleParNom(String nom) { return 0; }
    static int style(Player p) { return 0; }
    static boolean holdingKen(LivingEntity e) { return false; }
    static boolean holdingLourd(LivingEntity e) { return false; }
}
