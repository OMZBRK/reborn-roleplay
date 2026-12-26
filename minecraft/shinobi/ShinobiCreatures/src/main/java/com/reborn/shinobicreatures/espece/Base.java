package com.reborn.shinobicreatures.espece;

import org.bukkit.entity.Cow;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pig;
import org.bukkit.entity.PolarBear;
import org.bukkit.entity.Wolf;

/**
 * Animal vanilla qui sert de corps, avec sa boîte à la taille 1. La chèvre n'y est pas : son comportement ne passe pas
 * par les objectifs de Paper, on ne pourrait donc pas le remplacer (elle foncerait et sauterait toute seule).
 */
public enum Base {
    PIG(Pig.class, 0.9, 0.9),
    WOLF(Wolf.class, 0.6, 0.85),
    COW(Cow.class, 0.9, 1.4),
    POLAR_BEAR(PolarBear.class, 1.4, 1.4);

    private final Class<? extends Mob> classe;
    private final double largeur;
    private final double hauteur;

    Base(Class<? extends Mob> classe, double largeur, double hauteur) {
        this.classe = classe;
        this.largeur = largeur;
        this.hauteur = hauteur;
    }

    public Class<? extends Mob> classe() { return classe; }

    public double largeur() { return largeur; }

    public double hauteur() { return hauteur; }
}
