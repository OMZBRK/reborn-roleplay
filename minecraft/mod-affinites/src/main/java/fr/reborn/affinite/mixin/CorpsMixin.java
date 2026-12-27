package fr.reborn.affinite.mixin;

import fr.reborn.affinite.Eleve;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Le corps de l'élève fait face à son exercice, debout, les mains libres : ce qu'il tient n'est pas dessiné le temps de l'épreuve. */
@Mixin(value = AvatarRenderer.class, priority = 4600)
public abstract class CorpsMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void affinite$corps(Avatar corps, AvatarRenderState e, float partiel, CallbackInfo ci) {
        Eleve n = Eleve.voir(corps);
        if (n == null) return;
        e.bodyRot = n.cap;
        e.yRot = 0;
        e.xRot = 0;
        e.walkAnimationSpeed = 0;
        e.pose = Pose.STANDING;
        e.swimAmount = 0;
        e.isVisuallySwimming = false;
        e.rightHandItemState.clear();
        e.leftHandItemState.clear();
    }
}
