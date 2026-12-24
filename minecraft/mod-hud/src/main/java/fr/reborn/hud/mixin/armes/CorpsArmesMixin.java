package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** La pose du style s'efface quand une émote, la course de chakra, la méditation, un mur ou une monture animent déjà le corps. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Anim", remap = false)
public abstract class CorpsArmesMixin {

    @Inject(method = "pose", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$corpsPris(LivingEntity e, float dt, @Coerce Object place, CallbackInfoReturnable<Object> cir) {
        if (ArmesRegles.corpsPris(e)) cir.setReturnValue(null);
    }
}
