package com.reborn.shinobicreatures.ia;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

/** Ce qu'une créature lancée a devant elle. */
enum Terrain {
    LIBRE,
    /** Un bloc à monter. */
    MARCHE,
    MUR,
    /** Vide, eau ou lave : elle s'arrête au bord. */
    VIDE;

    private static final int CHUTE_MAX = 3;

    static Terrain devant(Location pieds, Vector direction, double distance) {
        World w = pieds.getWorld();
        int x = (int) Math.floor(pieds.getX() + direction.getX() * distance);
        int z = (int) Math.floor(pieds.getZ() + direction.getZ() * distance);
        int y = (int) Math.floor(pieds.getY() + 0.5);   // debout sur une dalle, elle est déjà au bloc du dessus
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return VIDE;
        if (!w.getBlockAt(x, y, z).isPassable()) {
            return w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y + 2, z).isPassable() ? MARCHE : MUR;
        }
        if (!w.getBlockAt(x, y + 1, z).isPassable()) return MUR;
        for (int i = 0; i <= CHUTE_MAX + 1; i++) {
            Block b = w.getBlockAt(x, y - i, z);
            if (b.isLiquid()) return VIDE;
            if (!b.isPassable()) return LIBRE;
        }
        return VIDE;
    }
}
