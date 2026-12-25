package fr.reborn.hud.mixin.armes;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fr.reborn.hud.armes.ArmesLien;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Le Tourbillon Divin et les Lions Jumeaux dépassent largement du corps, mais ne se voient que s'il est dessiné
 * ({@link OsArmesMixin}). Un porteur du Jūken compte donc comme visible tant que son dôme (4,7 blocs) peut l'être, au bord de
 * l'écran comme derrière un muret.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class ChampJukenMixin {

    @Unique private static final int REBORN$JUKEN = 9;
    @Unique private static final double REBORN$DOME = 5;

    @ModifyReturnValue(method = "getBoundingBoxForCulling(Lnet/minecraft/world/entity/LivingEntity;F)Lnet/minecraft/world/phys/AABB;", at = @At("RETURN"))
    private AABB reborn$jusquAuDome(AABB boite, LivingEntity e) {
        return e instanceof Player && ArmesLien.styleDe(e) == REBORN$JUKEN ? boite.inflate(REBORN$DOME) : boite;
    }
}
