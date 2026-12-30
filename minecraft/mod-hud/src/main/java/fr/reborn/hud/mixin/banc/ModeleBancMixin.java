package fr.reborn.hud.mixin.banc;

import fr.reborn.hud.audit.ModelesDebug;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Banc des modèles : impose une pliure ou un bras levé après toutes les animations (PlayerAnimationLib est en priorité 2001). */
@Mixin(value = PlayerModel.class, priority = 4000)
public abstract class ModeleBancMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
    private void reborn$banc(AvatarRenderState etat, CallbackInfo ci) {
        ModelesDebug.apresAnimation((PlayerModel) (Object) this, etat);
    }
}
