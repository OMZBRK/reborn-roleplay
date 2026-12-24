package fr.reborn.hud.mixin;

import fr.reborn.hud.keybind.SaisieLibre;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ouvre la saisie de texte à l'affichage d'un écran {@link SaisieLibre}. */
@Mixin(Gui.class)
public abstract class GuiSaisieLibreMixin {

    @Shadow @Final private Minecraft minecraft;
    @Shadow private Screen screen;

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void reborn$saisieLibre(Screen s, CallbackInfo ci) {
        if (screen instanceof SaisieLibre) minecraft.textInputManager().startTextInput(screen);
    }
}
