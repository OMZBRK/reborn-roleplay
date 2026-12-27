package fr.reborn.affinite.mixin;

import fr.reborn.affinite.Eleve;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** La garde de Reborn Combat s'efface pendant l’exercice : elle tiendrait les bras. Sans ce mod, rien ne se passe. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Anim", remap = false)
public abstract class PoseCombatMixin {

    @Inject(method = "pose", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void affinite$garde(LivingEntity e, float dt, @Coerce Object place, CallbackInfoReturnable<Object> cir) {
        if (Eleve.tenu(e)) cir.setReturnValue(null);
    }
}
