package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.etat.EtatClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Double saut du mod : décidé sur ce client, il partait encore en douleur, en ATA ou menotté. Il se tait comme notre dash
 * quand le serveur refuse la mobilité (docs/gameplay/KO_ET_MORT_RP.md).
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Envol", remap = false)
public abstract class SautArmesMixin {

    @Inject(method = "entrave", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$mobiliteRefusee(LocalPlayer p, CallbackInfoReturnable<Boolean> cir) {
        if (EtatClient.refuse("mob")) cir.setReturnValue(true);
    }
}
