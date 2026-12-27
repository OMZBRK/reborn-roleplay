package fr.reborn.affinite.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Le HUD s'efface pendant l’exercice. */
@Mixin(Hud.class)
public interface HudAccessor {
    @Accessor("isHidden")
    void affinite$cacher(boolean b);

    @Accessor("isHidden")
    boolean affinite$cache();
}
