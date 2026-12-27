package fr.reborn.affinite.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.Vec3;

/**
 * La vraie lumière d'une flamme : le bloc de lumière du jeu, posé dans le monde de ce client seulement, là où il n'y a que de l'air.
 * Le serveur n'en sait rien ; il est ôté dès que la flamme bouge ou s'éteint.
 */
public final class Lumiere {

    private BlockPos ou;
    private ClientLevel monde;
    private int force;
    private long changee;

    /** {@code voulue} de 0 à 15. Pas plus de cinq changements par seconde : chacun fait recalculer les blocs autour. */
    public void eclairer(Vec3 p, int voulue, long now) {
        ClientLevel m = Minecraft.getInstance().level;
        BlockPos b = BlockPos.containing(p);
        voulue = Math.clamp(voulue, 0, 15);
        if (monde == m && b.equals(ou) && (voulue == force || now - changee < 200)) return;
        if (now - changee < 200 && voulue > 0 && monde == m) return;
        if (voulue == 0 && ou == null) return;
        if (monde != m || !b.equals(ou) || voulue == 0) eteindre();
        if (voulue == 0 || m == null) return;
        var la = m.getBlockState(b);
        if (!la.is(Blocks.AIR) && !la.is(Blocks.LIGHT)) return;
        if (ou == null && la.is(Blocks.LIGHT)) return;
        m.setBlock(b, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, voulue), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ou = b.immutable();
        monde = m;
        force = voulue;
        changee = now;
    }

    public void eteindre() {
        if (ou != null && monde != null && monde == Minecraft.getInstance().level && monde.getBlockState(ou).is(Blocks.LIGHT))
            monde.setBlock(ou, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ou = null;
        force = 0;
    }
}
