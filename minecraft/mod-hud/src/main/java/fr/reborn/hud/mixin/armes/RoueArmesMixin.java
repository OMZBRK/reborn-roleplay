package fr.reborn.hud.mixin.armes;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Noms de la roue des styles : à sept, un nom long (« Shikotsumyaku ») passait sous le carré du centre et tous étaient
 * barrés par le cercle de points. Le nom s'écarte du centre, sur un voile léger.
 */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.EcranStyle", remap = false)
public abstract class RoueArmesMixin {

    /** Demi-côté du carré du centre, et l'air qu'on lui laisse. */
    @Unique private static final int CENTRE = 18, AIR = 5;

    @WrapOperation(method = "extractRenderState", remap = false, at = @At(value = "INVOKE", ordinal = 0, remap = false,
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"))
    private void reborn$nomLisible(GuiGraphicsExtractor g, Font f, String nom, int x, int y, int couleur, Operation<Void> ecrire) {
        int demi = f.width(nom) / 2 + 2, libre = CENTRE + AIR;
        if (x != 0 && y - 1 < libre && y + 9 > -libre && Math.abs(x) - demi < libre) x = Integer.signum(x) * (libre + demi);
        g.fill(x - demi, y - 1, x + demi, y + 9, 0x70140A06);
        ecrire.call(g, f, nom, x, y, couleur);
    }
}
