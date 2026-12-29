package fr.reborn.hud.mixin.armes;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** La foudre noire (mod 2.248) emporte ses cibles, joueur local compris : même règle que {@link DeplacementsArmesMixin}. */
@Pseudo
@Mixin(targets = {"fr.reborn.combat.client.Kaminari", "fr.reborn.combat.client.SpiraleNoire"}, remap = false)
public abstract class AspirationArmesMixin {

    @WrapWithCondition(method = "tick", remap = false, at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private static boolean reborn$dejaTenu(LivingEntity e, Vec3 vitesse) {
        return !ArmesRegles.deplacementRefuse(e);
    }
}
