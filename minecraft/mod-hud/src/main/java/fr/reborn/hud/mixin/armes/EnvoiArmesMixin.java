package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tout ce que le mod dit au serveur passe par là, au moment où un geste part vraiment. Un coup, la garde ou une technique
 * arrête donc la course de chakra juste avant de partir : le premier appui agit, relâcher ne l'arrête pas. La touche de
 * recharge, elle, est envoyée par nous, avec ou sans style ({@code armes/RechargeChakra}).
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Net", remap = false)
public abstract class EnvoiArmesMixin {

    @Inject(method = "send(ILfr/reborn/combat/client/Net$Writer;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$avantEnvoi(int message, @Coerce Object ecriture, CallbackInfo ci) {
        if (ArmesRegles.avantEnvoi(message, ecriture)) ci.cancel();
    }
}
