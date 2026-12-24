package fr.reborn.hud.mixin;

import com.mojang.blaze3d.platform.TextInputManager;
import fr.reborn.hud.keybind.SaisieLibre;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Écran {@link SaisieLibre} : quand un champ du jeu perd le focus, la saisie revient à l'écran au lieu de se fermer. */
@Mixin(TextInputManager.class)
public abstract class TextInputManagerMixin {

    @Shadow private Object owner;

    @Shadow public abstract void startTextInput(Object owner);

    @Inject(method = "stopTextInput(Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private void reborn$rendreAEcran(Object champ, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        Screen s = mc == null || mc.gui == null ? null : mc.gui.screen();
        if (!(s instanceof SaisieLibre)) return;
        if (owner == champ) startTextInput(s);
        ci.cancel();
    }
}
