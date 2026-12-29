package fr.reborn.hud.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fermer le jeu depuis un serveur retire le pack du serveur, donc relance un chargement complet, pendant que
 * {@code Minecraft.close()} détruit les atlas et la bibliothèque des polices : les fils du chargement lisent alors de la
 * mémoire rendue et le jeu s'arrête net (le launcher annonce un plantage). Le jeu se ferme : rien à recharger.
 * Quitter seulement le serveur garde le comportement du jeu.
 */
@Mixin(Minecraft.class)
public abstract class QuitterSansRechargerMixin {

    @Inject(method = "clearDownloadedResourcePacks", at = @At("HEAD"), cancellable = true, require = 0)
    private void reborn$quitterSansRecharger(CallbackInfo ci) {
        if (!((Minecraft) (Object) this).isRunning()) ci.cancel();
    }
}
