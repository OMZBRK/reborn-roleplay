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

    /**
     * {@code voulue} de 0 à 15. Chaque changement fait refaire le terrain autour, chez l'élève et chez tous ceux qui regardent : la lumière
     * reste donc en place tant que la flamme bouge de moins d'un bloc, et ne suit que les vrais écarts. Le scintillement, lui, est dans les halos.
     */
    public void eclairer(Vec3 p, int voulue, long now) {
        ClientLevel m = Minecraft.getInstance().level;
        BlockPos b = BlockPos.containing(p);
        voulue = Math.clamp(voulue, 0, 15);
        if (monde == m && ou != null && ou.distToCenterSqr(p) < 1.2) b = ou;
        if (voulue > 0 && monde == m && now - changee < 1000) return;
        if (monde == m && b.equals(ou) && voulue > 0 && Math.abs(voulue - force) < 3) return;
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

    /** L'élève s'en va : garder son monde ici l'empêcherait de quitter la mémoire. */
    public void oublier() {
        eteindre();
        monde = null;
    }
}
