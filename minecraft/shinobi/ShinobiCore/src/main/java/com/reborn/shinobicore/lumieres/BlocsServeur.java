package com.reborn.shinobicore.lumieres;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Les blocs {@code minecraft:light} du serveur. */
final class BlocsServeur implements Blocs {

    @Override
    public String monde(String nom) {
        World w = Bukkit.getWorld(nom);
        return w == null ? null : w.getName();
    }

    @Override
    public CompletionStage<Boolean> charger(String monde, int x, int z) {
        World w = Bukkit.getWorld(monde);
        return w == null ? CompletableFuture.completedFuture(false)
                : w.getChunkAtAsync(x >> 4, z >> 4, false).handle((terrain, panne) -> terrain != null);
    }

    @Override
    public Integer sol(String monde, int x, int z) {
        World w = Bukkit.getWorld(monde);
        int y = w.getHighestBlockYAt(x, z);
        return y < w.getMinHeight() ? null : y;
    }

    @Override
    public boolean dansLeMonde(Endroit e) {
        World w = Bukkit.getWorld(e.monde());
        return e.y() >= w.getMinHeight() && e.y() < w.getMaxHeight();
    }

    @Override
    public Genre lire(Endroit e) {
        Block b = bloc(e);
        return b.isEmpty() ? Genre.AIR : b.getType() == Material.LIGHT ? Genre.LUMIERE : b.isLiquid() ? Genre.LIQUIDE : Genre.BLOC;
    }

    @Override
    public void poser(Endroit e, int niveau) {
        Block b = bloc(e);
        Light l = b.getBlockData() instanceof Light deja ? deja : (Light) Material.LIGHT.createBlockData();
        l.setLevel(niveau);
        b.setBlockData(l, false);
    }

    /** De l'eau versée dessus depuis la pose reste. */
    @Override
    public void enlever(Endroit e) {
        Block b = bloc(e);
        b.setType(b.getBlockData() instanceof Light l && l.isWaterlogged() ? Material.WATER : Material.AIR, false);
    }

    private static Block bloc(Endroit e) { return Bukkit.getWorld(e.monde()).getBlockAt(e.x(), e.y(), e.z()); }
}
