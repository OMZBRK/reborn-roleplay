package fr.reborn.hud.mixin;

import fr.reborn.hud.mur.MurClient;
import fr.reborn.hud.mur.MurCombat;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Combat au mur (22/12) : le M1 trouve un corps couché que le viseur manque de peu ({@link MurCombat}). */
@Mixin(Minecraft.class)
public abstract class MinecraftMurMixin {

    @Inject(method = "startAttack", at = @At("HEAD"))
    private void reborn$viserAuMur(CallbackInfoReturnable<Boolean> cir) {
        if (MurClient.actif) MurCombat.viser((Minecraft) (Object) this);
    }
}
