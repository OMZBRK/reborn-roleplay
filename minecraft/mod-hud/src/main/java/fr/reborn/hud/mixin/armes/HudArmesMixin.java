package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * HUD du mod (jauge d'énergie, recharges, garde, signes, annonce du style, compteur et chiffres de dégâts) : remplacé par
 * {@code armes/ArmesHud}, plus petit, avec le chakra des vitals pour seule jauge. Les voiles plein écran des clans y sont
 * dessinés aussi : ceux-là restent, sauf sur une scène. Les retours de garde sont coupés par {@link RetoursArmesMixin}.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Hud", remap = false)
public abstract class HudArmesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$unSeulHud(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (!ArmesLien.complet()) return;
        if (!ArmesRegles.vueBloquee()) ArmesLien.ecranClan(g);
        ci.cancel();
    }
}
