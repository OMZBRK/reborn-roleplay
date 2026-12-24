package fr.reborn.combat;

import org.bukkit.entity.Player;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Arbre {
    void sync(Player p) { }
    void gagnerMaitrise(Player p, int xp) { }
    boolean possede(Player p, Techniques.Tech t) { return false; }
}
