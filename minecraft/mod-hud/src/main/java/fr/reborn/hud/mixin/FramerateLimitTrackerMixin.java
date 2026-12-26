package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import fr.reborn.hud.runtime.FpsDefauts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Jeu derrière une autre fenêtre : 30 images par seconde ({@link FpsDefauts#limite}). */
@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {

    @ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
    private int reborn$derriere(int voulue) {
        return FpsDefauts.limite(voulue);
    }
}
