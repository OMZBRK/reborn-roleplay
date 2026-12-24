package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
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
 * « Le joueur tient-il son style ? » : la question que le mod se pose avant chaque geste. Non tant qu'un autre système
 * commande ({@link ArmesRegles#gestesBloques}) : il relâche alors sa garde et ses charges de lui-même.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.MurasamaClient", remap = false)
public abstract class GestesArmesMixin {

    @Inject(method = "holdingMurasama", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$unSeulSysteme(LocalPlayer p, CallbackInfoReturnable<Boolean> cir) {
        if (!ArmesLien.complet()) return;
        // le style compte, pas l'arme dessinée : elle s'efface pendant la course de chakra, d'où un coup peut partir
        cir.setReturnValue(ArmesLien.actif() && !ArmesRegles.gestesBloques());
    }

    /** Pas de roue des styles par-dessus une narration, la concentration, les mudras, à terre, en photo ou en douane. */
    @Inject(method = "combatKey", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$pasDeRoue(Minecraft mc, CallbackInfo ci) {
        if (!ArmesRegles.styleBloque()) return;
        ArmesLien.oublierToucheStyle();
        ci.cancel();
    }

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private static void reborn$avantTouches(Minecraft mc, CallbackInfo ci) {
        if (ArmesLien.actif()) ArmesRegles.avantTouches(mc);
    }
}
