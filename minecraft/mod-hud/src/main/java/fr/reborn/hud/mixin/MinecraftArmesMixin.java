package fr.reborn.hud.mixin;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Un clic, un coup : quand Reborn Combat est là, l'attaque de Minecraft (et le M1 de Reborn qui part avec elle) ne sort
 * plus du client ({@link ArmesRegles#avalerAttaque}). Sans le mod, rien ne change.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftArmesMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void reborn$unSeulCoup(CallbackInfoReturnable<Boolean> cir) {
        if (ArmesRegles.avalerAttaque((Minecraft) (Object) this)) cir.setReturnValue(false);
    }

    /** Bouton gauche maintenu : lu comme relâché pendant le combat, le bloc visé ne se casse pas. */
    @ModifyVariable(method = "continueAttack", at = @At("HEAD"), argsOnly = true)
    private boolean reborn$pasDeMinage(boolean enfonce) {
        return enfonce && !ArmesRegles.mainOccupee();
    }

    /** Clic droit : la garde du style, jamais l'objet en main, même au mur ou pendant une émote (le mod se tait alors). */
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void reborn$pasDObjet(CallbackInfo ci) {
        if (ArmesRegles.mainOccupee()) ci.cancel();
    }
}
