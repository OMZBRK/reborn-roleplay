package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retours de garde du mod (parade, bloqué, garde brisée) : dits par {@code armes/ArmesHud}, d'un mot sous le viseur. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Feedback", remap = false)
public abstract class RetoursArmesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$unSeulHud(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (ArmesLien.complet()) ci.cancel();
    }
}
