package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Techniques qui mènent le joueur local (mod 2.248) : prise au corps, prison et vague d'eau, nage dans le dôme. Elles lui
 * donnent sa vitesse à chaque tick, sans regarder qui le tient déjà ({@link ArmesRegles#deplacementRefuse}). La foudre noire :
 * {@link AspirationArmesMixin}.
 */
@Pseudo
@Mixin(targets = {"fr.reborn.combat.client.Prise", "fr.reborn.combat.client.PrisonEau", "fr.reborn.combat.client.Deferlante",
    "fr.reborn.combat.client.Dome"}, remap = false)
public abstract class DeplacementsArmesMixin {

    @Inject(method = "mene(Lnet/minecraft/client/player/LocalPlayer;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$prise(LocalPlayer p, CallbackInfo ci) {
        if (ArmesRegles.deplacementRefuse(p)) ci.cancel();
    }

    @Inject(method = {"tient(Lnet/minecraft/client/player/LocalPlayer;)Z", "porte(Lnet/minecraft/client/player/LocalPlayer;)Z"},
        at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$eau(LocalPlayer p, CallbackInfoReturnable<Boolean> cir) {
        if (ArmesRegles.deplacementRefuse(p)) cir.setReturnValue(false);
    }

    @Inject(method = "nage(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/player/LocalPlayer;)Z", at = @At("HEAD"),
        cancellable = true, remap = false)
    private static void reborn$dome(Minecraft mc, LocalPlayer p, CallbackInfoReturnable<Boolean> cir) {
        if (ArmesRegles.deplacementRefuse(p)) cir.setReturnValue(false);
    }
}
