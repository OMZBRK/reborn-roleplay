package fr.reborn.hud.mixin.banc;

import fr.reborn.hud.audit.PerfImages;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Début et fin de chaque image, pour les bancs seulement ({@code audit/BancMixins}). Les deux relevés de la carte
 * graphique sont aux mêmes endroits que ceux du jeu ({@code TimerQuery}, taux d'utilisation de F3).
 */
@Mixin(Minecraft.class)
public class ImageBancMixin {

    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void reborn$debutImage(boolean avance, CallbackInfo ci) {
        PerfImages.debut();
    }

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseIfInactive()V"))
    private void reborn$debutCarte(boolean avance, CallbackInfo ci) {
        PerfImages.debutCarte();
    }

    @Inject(method = "renderFrame", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;frameTimeNs:J",
        opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void reborn$finCarte(boolean avance, CallbackInfo ci) {
        PerfImages.finCarte();
    }
}
