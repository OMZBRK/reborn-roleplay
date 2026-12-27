package fr.reborn.affinite.scene.mixin;

import fr.reborn.affinite.scene.Robot;
import fr.reborn.affinite.scene.Scene;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Une seconde avec le dessin de l'épreuve, une seconde sans : l'écart est ce qu'elle coûte, au même endroit et au même moment. */
@Mixin(value = Scene.class, remap = false)
abstract class SceneCoupee {

    @Inject(method = "dessiner", at = @At("HEAD"), cancellable = true)
    private static void banc$couper(LevelRenderContext ctx, CallbackInfo ci) {
        if (Robot.coupee()) ci.cancel();
    }
}
