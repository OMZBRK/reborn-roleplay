package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * HUD du mod (jauge d'énergie, recharges, garde, signes, annonce du style) et ses retours de garde : remplacés par
 * {@code armes/ArmesHud}, plus petit, avec le chakra des vitals pour seule jauge.
 */
@Pseudo
@Mixin(targets = {"fr.reborn.combat.client.Hud", "fr.reborn.combat.client.Feedback"}, remap = false)
public abstract class HudArmesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$unSeulHud(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (ArmesLien.complet()) ci.cancel();
    }
}
