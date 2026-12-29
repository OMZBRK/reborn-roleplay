package fr.reborn.hud.mixin.armes;

import com.mojang.blaze3d.pipeline.RenderTarget;
import fr.reborn.hud.armes.ArmesRegles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Le monde qui se fige, s'assombrit ou passe à l'encre pendant une grande technique (mod 2.248) recouvre tout l'écran de ceux
 * qui sont à moins de 48 blocs. Comme {@link ImpactArmesMixin}, jamais sur une narration, l'écran du KO, la photo ou la douane.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.ArretMonde", remap = false)
public abstract class ArretArmesMixin {

    @Inject(method = {"peins(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V", "impact(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V"},
        at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$pasSurUneScene(RenderTarget cible, CallbackInfo ci) {
        if (ArmesRegles.vueBloquee()) ci.cancel();
    }
}
