package fr.reborn.affinite.mixin;

import fr.reborn.affinite.scene.CameraAffinite;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un curieux collé à l'élève ne bouche pas sa caméra. */
@Mixin(EntityRenderDispatcher.class)
public abstract class GeneMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void affinite$gene(Entity e, Frustum f, double x, double y, double z, float partiel, CallbackInfoReturnable<Boolean> cir) {
        if (CameraAffinite.INSTANCE.gene(e)) cir.setReturnValue(false);
    }
}
