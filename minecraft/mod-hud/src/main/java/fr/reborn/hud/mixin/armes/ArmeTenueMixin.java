package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** L'arme du style n'est pas dans la main pendant une émote, la course de chakra, la méditation, au mur ou porté : l'objet tenu revient. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Styles", remap = false)
public abstract class ArmeTenueMixin {

    @Inject(method = "virtuelle", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$mainLibre(LivingEntity e, CallbackInfoReturnable<ItemStack> cir) {
        if (ArmesRegles.corpsPris(e)) cir.setReturnValue(null);
    }
}
