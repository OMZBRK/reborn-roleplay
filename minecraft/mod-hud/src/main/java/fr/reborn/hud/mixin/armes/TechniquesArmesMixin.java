package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesHud;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import fr.reborn.hud.armes.BarreImposee;
import fr.reborn.hud.technique.TechniquesClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Techniques : pas de lancer quand un autre système commande (mudras sur les mêmes chiffres), une technique tenue est alors
 * relâchée ; notre barre, et les huit emplacements du personnage quand le serveur les impose ({@link BarreImposee}).
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.Techniques", remap = false)
public abstract class TechniquesArmesMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$chiffresSuspendus(Minecraft mc, CallbackInfo ci) {
        if (!ArmesLien.actif() || !ArmesRegles.gestesBloques()) {
            BarreImposee.avantChiffres(mc);
            return;
        }
        // la barre d'objets n'est pas à l'écran : le chiffre ne change pas l'objet tenu en cachette
        if (mc.options != null && mc.gui.screen() == null) for (KeyMapping km : mc.options.keyHotbarSlots) while (km.consumeClick()) { }
        ArmesLien.relacherTechnique();
        ci.cancel();
    }

    @Inject(method = "barreHud", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$barre(GuiGraphicsExtractor g, DeltaTracker dt, CallbackInfo ci) {
        if (!ArmesLien.complet()) return;
        ArmesHud.barre(g);
        ci.cancel();
    }

    @Inject(method = "barre", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$emplacements(int style, CallbackInfoReturnable<String[]> cir) {
        String[] b = BarreImposee.pour(style);
        if (b != null) cir.setReturnValue(b);
    }

    /** Ni son écran, ni une technique qui se débloque ne changent la barre libre pendant que la nôtre est imposée. */
    @Inject(method = "placer", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$barreFixe(int style, String[] barre, CallbackInfo ci) {
        if (TechniquesClient.actif()) ci.cancel();
    }
}
