package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Aura de chakra autour des poings ou de la lame (mod 2.248) : dessinée à part du joueur, elle suit la même règle que les os
 * et les chaînes ({@link ArmesRegles#osVisibles}). Sans relevé du corps, le mod l'efface seul.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.ChakraArme", remap = false)
public abstract class AuraArmesMixin {

    @Inject(method = "capture", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$corpsLibre(LivingEntity e, @Coerce Object pose, double x, double y, double z, float lacet, CallbackInfo ci) {
        if (!ArmesRegles.osVisibles(e.getId())) ci.cancel();
    }
}
