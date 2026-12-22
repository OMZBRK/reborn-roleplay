package fr.reborn.hud.mur;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * <b>M1 au mur</b> (22/12) : un corps couché est une cible mince, vue par une caméra décalée. Quand l'un des deux est au
 * mur et que le viseur ne touche personne, le coup va au joueur le plus proche du viseur, à portée de main ordinaire,
 * dans un cône de 30° et sans mur entre les deux. Le serveur juge le coup comme tous les autres.
 */
public final class MurCombat {

    private static final double CONE = Math.cos(Math.toRadians(30.0));

    private MurCombat() {}

    /** {@code MinecraftMurMixin}, juste avant un clic d'attaque. */
    public static void viser(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (!MurClient.actif || p == null || mc.level == null || mc.hitResult instanceof EntityHitResult) return;
        boolean moi = MurClient.corpsPris || MurClient.enBond;
        Vec3 oeil = p.getEyePosition(), vue = p.getLookAngle();
        double portee = p.entityInteractionRange(), mieux = CONE;
        Player cible = null;
        for (Player a : mc.level.players()) {
            if (a == p || !a.isAlive() || a.isSpectator() || a.isInvisibleTo(p) || !(moi || MurClient.auMur(a))) continue;
            AABB b = a.getBoundingBox();
            if (b.distanceToSqr(oeil) > portee * portee) continue;
            Vec3 vers = b.getCenter().subtract(oeil);
            double c = vers.lengthSqr() < 1.0e-4 ? 1.0 : vers.normalize().dot(vue);
            if (c < mieux) continue;
            if (mc.level.clip(new ClipContext(oeil, b.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
                .getType() != HitResult.Type.MISS) continue;
            mieux = c;
            cible = a;
        }
        if (cible != null) mc.hitResult = new EntityHitResult(cible);
    }
}
