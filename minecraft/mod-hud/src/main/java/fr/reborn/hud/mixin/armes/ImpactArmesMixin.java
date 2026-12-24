package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** L'éclat plein écran d'un Black Flash proche ne traverse ni une narration, ni l'écran du KO, ni la photo. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.ImpactFrame", remap = false)
public abstract class ImpactArmesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$pasSurUneScene(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (ArmesRegles.vueBloquee()) ci.cancel();
    }
}
