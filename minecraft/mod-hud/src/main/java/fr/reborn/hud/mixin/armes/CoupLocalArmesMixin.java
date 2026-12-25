package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.etat.EtatClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Depuis le mod 2.90, le coup se joue au clic, avant la réponse du serveur. Il ne part pas d'avance si le serveur a déjà dit
 * que ce joueur ne peut pas frapper (menotté, à terre, douleur) : le geste s'arrêterait net. L'esquive, jouée d'avance
 * elle aussi, demande la mobilité : {@link SautArmesMixin} la couvre. Les messages partent toujours, le serveur répond.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.CoupLocal", remap = false)
public abstract class CoupLocalArmesMixin {

    @Shadow(remap = false) static void oublie() { }

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private static void reborn$coupRefuse(LocalPlayer p, CallbackInfo ci) {
        if (EtatClient.refuse("fra")) oublie();
    }
}
