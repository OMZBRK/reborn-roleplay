package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import fr.reborn.hud.creature.CreaturesClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Créatures : rien au-delà de 40 blocs, sauf une silhouette du Byakugan ou un contour. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererCreatureMixin {

    @ModifyExpressionValue(method = "shouldRender", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;shouldRender(DDD)Z"))
    private boolean reborn$creatureLointaine(boolean visible, @Local(argsOnly = true) Entity entite, @Local(argsOnly = true, ordinal = 0) double camX,
                                             @Local(argsOnly = true, ordinal = 1) double camY, @Local(argsOnly = true, ordinal = 2) double camZ) {
        return visible && !CreaturesClient.tropLoin(entite, camX, camY, camZ);
    }
}
