package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.etat.EtatClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Double saut, contrôle en l'air et (mod 2.90) esquive et coup joués d'avance, décidés sur ce client. Ils se taisent comme
 * notre dash quand le serveur refuse la mobilité (douleur, ATA, menottes : docs/gameplay/KO_ET_MORT_RP.md), et pendant un
 * saut chargé, de la charge à la réception : une poussée en l'air ferait mentir la trajectoire que le serveur a calculée. Un
 * seul double saut par vol, le nôtre ou le sien ({@link ArmesRegles#doubleSautPris}).
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Envol", remap = false)
public abstract class SautArmesMixin {

    @Inject(method = "entrave", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$mobiliteRefusee(LocalPlayer p, CallbackInfoReturnable<Boolean> cir) {
        if (EtatClient.refuse("mob") || ChakraJump.INSTANCE.phase() != ChakraJump.Phase.REPOS) cir.setReturnValue(true);
    }

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private static void reborn$unSeulDoubleSaut(Minecraft mc, CallbackInfo ci) {
        if (mc.player != null && ArmesLien.actif() && ArmesRegles.doubleSautPris(mc)) ArmesLien.avalerSaut();
    }
}
