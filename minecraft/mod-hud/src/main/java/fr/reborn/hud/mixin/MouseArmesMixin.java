package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import fr.reborn.hud.armes.ArmesRegles;
import net.minecraft.client.MouseHandler;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Style pris, la molette ne change plus la case de la barre : l'objet en main est caché sous l'arme, on en changeait sans le
 * voir. Facultatif : si un autre mod a déjà pris cette ligne, la molette reste celle de Minecraft.
 */
@Mixin(MouseHandler.class)
public abstract class MouseArmesMixin {

    @WrapWithCondition(method = "onScroll", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
    private boolean reborn$caseCachee(Inventory inventaire, int slot) {
        return !ArmesRegles.mainOccupee();
    }
}
