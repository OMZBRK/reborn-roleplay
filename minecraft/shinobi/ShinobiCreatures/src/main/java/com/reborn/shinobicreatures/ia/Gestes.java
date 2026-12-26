package com.reborn.shinobicreatures.ia;

import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Petits mouvements partagés par le comportement et les attaques spéciales. */
final class Gestes {

    private Gestes() {}

    /** Tourne le corps et la tête vers le joueur. */
    static void faceA(Mob m, Player p) {
        m.lookAt(p);
        tourner(m, vers(m.getLocation(), p.getLocation()));
    }

    static void tourner(Mob m, Vector direction) {
        if (direction.getX() == 0 && direction.getZ() == 0) return;
        float lacet = (float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ()));
        m.setRotation(lacet, 0);
        m.setBodyYaw(lacet);
    }

    /** Direction à plat, de longueur 1. Deux points confondus : droit devant. */
    static Vector vers(Location de, Location a) {
        Vector v = new Vector(a.getX() - de.getX(), 0, a.getZ() - de.getZ());
        if (v.lengthSquared() < 1e-6) v = de.getDirection().setY(0);
        return v.lengthSquared() < 1e-6 ? new Vector(0, 0, 1) : v.normalize();
    }
}
