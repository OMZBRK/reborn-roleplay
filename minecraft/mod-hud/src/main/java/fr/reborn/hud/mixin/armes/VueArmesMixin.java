package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** La vue forcée du mod suit le style et la caméra de Reborn, pas ses gestes : elle ne saute pas quand ils se suspendent. */
@Pseudo
@Mixin(targets = "fr.reborn.combat.client.ThirdPerson", remap = false)
public abstract class VueArmesMixin {

    @ModifyVariable(method = "tick", at = @At("HEAD"), argsOnly = true, remap = false)
    private static boolean reborn$uneSeuleCamera(boolean demande) {
        return ArmesLien.complet() ? ArmesRegles.cameraDuMod(demande) : demande;
    }
}
