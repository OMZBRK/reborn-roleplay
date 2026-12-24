package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesHud;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Techniques : pas de lancer quand un autre système commande (mudras sur les mêmes chiffres), et notre barre. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Techniques", remap = false)
public abstract class TechniquesArmesMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$chiffresSuspendus(Minecraft mc, CallbackInfo ci) {
        if (!ArmesLien.actif() || !ArmesRegles.gestesBloques()) return;
        // la barre d'objets n'est pas à l'écran : le chiffre ne change pas l'objet tenu en cachette
        if (mc.options != null && mc.gui.screen() == null) for (KeyMapping km : mc.options.keyHotbarSlots) while (km.consumeClick()) { }
        ci.cancel();
    }

    @Inject(method = "barreHud", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$barre(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (!ArmesLien.complet()) return;
        ArmesHud.barre(g);
        ci.cancel();
    }
}
