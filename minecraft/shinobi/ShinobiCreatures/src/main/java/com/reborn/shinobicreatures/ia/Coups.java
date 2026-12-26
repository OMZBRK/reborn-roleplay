package com.reborn.shinobicreatures.ia;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * Donne les coups. Le jeu change le montant selon la difficulté avant même l'événement de dégâts : l'écouteur le remet donc
 * à sa vraie valeur grâce à {@link #montant}. La garde, la parade et les protections s'appliquent ensuite, comme pour
 * n'importe quel coup.
 */
public final class Coups {

    private Entity auteur;
    private double montant;

    /** @return vrai si le joueur a vraiment perdu de la vie : ni paré, ni esquivé, ni annulé */
    public boolean frapper(Mob auteur, Player cible, double montant) {
        if (montant <= 0) return false;
        double avant = cible.getHealth() + cible.getAbsorptionAmount();
        this.auteur = auteur;
        this.montant = montant;
        try {
            cible.damage(montant, auteur);
        } finally {
            this.auteur = null;
        }
        return cible.getHealth() + cible.getAbsorptionAmount() < avant;
    }

    /** Vrai montant du coup que cette entité est en train de donner, ou -1. */
    public double montant(Entity e) {
        return auteur != null && auteur.equals(e) ? montant : -1;
    }
}
