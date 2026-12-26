package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.ia.Cerveau;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Snow;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Set;

/** Où poser une créature : un sol, la place de son corps, et pour la faune, loin des yeux. Ne charge jamais de terrain. */
public final class Places {

    /** Hauteurs essayées autour du joueur visé par un ordre du staff : la plus proche d'abord. */
    private static final int ECART_STAFF = 8;

    private Places() {}

    /* ================================================================ faune */

    /**
     * Sol permis à ciel ouvert, ou null. La liste n'a que de la terre, du sable et de la neige : un toit de planches, de
     * tuiles ou de pierre est refusé. Un toit d'herbe, lui, ne se distingue pas d'un pré.
     */
    static Location surface(World w, int x, int z, Espece e, Set<Material> sols) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        Block sol = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return sols.contains(sol.getType()) ? libre(sol, e) : null;
    }

    /**
     * Sol permis en cherchant de haut en bas autour d'une hauteur : grottes, et mondes à plafond (Nether).
     *
     * @param sombre vrai : seulement là où n'arrive aucune lumière du ciel
     */
    static Location dessous(World w, int x, int hauteur, int z, Espece e, Set<Material> sols, boolean sombre) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        int haut = Math.min(w.getMaxHeight() - 3, hauteur + 16);
        int bas = Math.max(w.getMinHeight(), hauteur - 24);
        for (int y = haut; y >= bas; y--) {
            Block sol = w.getBlockAt(x, y, z);
            if (!sols.contains(sol.getType())) continue;
            Block pieds = sol.getRelative(0, 1, 0);
            if (!pieds.isPassable() || sombre && pieds.getLightFromSky() > 0) continue;
            Location l = libre(sol, e);
            if (l != null) return l;
        }
        return null;
    }

    /** Jamais tout près d'un joueur, ni sous ses yeux tant qu'il pourrait la voir apparaître. */
    static boolean cachee(Location l, Joueurs joueurs, Reglages r) {
        boolean[] ok = {true};
        joueurs.autour(l.getWorld().getName(), l.getX(), l.getZ(), r.distanceSansVue(), p -> {
            if (ok[0] && p.getGameMode() != GameMode.SPECTATOR) ok[0] = cachee(l, p, r.distanceMin());
        });
        return ok[0];
    }

    /**
     * Peut-elle s'en aller sans que personne ne la voie disparaître ? Jamais en pleine chasse, ni si un joueur la tient en
     * laisse ou lui a donné un nom.
     */
    static boolean departDiscret(Creature c, Joueurs joueurs, Reglages r) {
        Mob m = c.corps();
        return c.cerveau().etat() == Cerveau.Etat.CALME && !m.isLeashed() && m.customName() == null
                && cachee(m.getLocation(), joueurs, r);
    }

    private static boolean cachee(Location l, Player p, double min) {
        double dx = l.getX() - p.getX(), dy = l.getY() - p.getY(), dz = l.getZ() - p.getZ();
        if (dx * dx + dy * dy + dz * dz < min * min) return false;
        Location yeux = p.getEyeLocation();
        Vector vers = new Vector(l.getX() - yeux.getX(), l.getY() - yeux.getY(), l.getZ() - yeux.getZ());
        return vers.normalize().dot(yeux.getDirection()) <= 0.5;   // hors d'un cône de 60° autour du regard
    }

    /* ================================================================ staff */

    /** Sol plein le plus proche de cette hauteur, ou null. Le staff choisit l'endroit : tout sol solide convient. */
    public static Location pres(World w, int x, int hauteur, int z, Espece e) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        for (int i = 0; i <= 2 * ECART_STAFF; i++) {
            int y = hauteur - 1 + ((i & 1) == 0 ? -(i / 2) : (i + 1) / 2);
            if (y < w.getMinHeight() || y >= w.getMaxHeight() - 2) continue;
            Block sol = w.getBlockAt(x, y, z);
            if (!sol.isSolid() || sol.isPassable()) continue;
            Location l = libre(sol, e);
            if (l != null) return l;
        }
        return null;
    }

    /** Le sol le plus haut à cet endroit, ou null. */
    public static Location dessus(World w, int x, int z, Espece e) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        Block sol = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return sol.isSolid() ? libre(sol, e) : null;
    }

    /* ================================================================ commun */

    /** Le dessus de ce sol, si tout le corps y tient sans toucher un bloc ni un liquide. */
    private static Location libre(Block sol, Espece e) {
        World w = sol.getWorld();
        Block pieds = sol.getRelative(0, 1, 0);
        if (pieds.isLiquid()) return null;
        double y = sol.getY() + 1;
        // La neige en couches n'est pas un sol : on se pose dessus.
        if (pieds.getType() == Material.SNOW && pieds.getBlockData() instanceof Snow neige) y += (neige.getLayers() - 1) / 8.0;
        double x = sol.getX() + 0.5, z = sol.getZ() + 0.5, d = e.largeur() / 2;
        if (!charge(w, x - d, z - d) || !charge(w, x + d, z + d) || !charge(w, x - d, z + d) || !charge(w, x + d, z - d)) {
            return null;
        }
        BoundingBox boite = new BoundingBox(x - d, y + 0.01, z - d, x + d, y + e.hauteur(), z + d);
        return w.hasCollisionsIn(boite) ? null : new Location(w, x, y, z);
    }

    private static boolean charge(World w, double x, double z) {
        return w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }
}
