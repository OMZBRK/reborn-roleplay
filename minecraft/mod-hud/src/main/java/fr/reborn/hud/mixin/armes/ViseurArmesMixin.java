package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import fr.reborn.hud.crosshair.CrosshairManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Le viseur reste celui que le joueur a réglé dans Reborn ; celui du mod ne sert que si le nôtre est coupé. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Crosshair", remap = false)
public abstract class ViseurArmesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$viseur(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (ArmesRegles.vueBloquee() || CrosshairManager.tryRender(g)) ci.cancel();
    }
}
