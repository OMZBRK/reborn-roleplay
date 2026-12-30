package fr.reborn.hud.mixin.modele;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import fr.reborn.hud.modele.Armures;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * L'armure portée ({@link Armures}) : retenue avec l'état du joueur, dont les couches de skin couvertes ne sont plus dessinées
 * (3D Skin Layers lit les mêmes drapeaux) ; et, à la première personne, la manche et le gantelet sur le bras du jeu.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererModeleMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void reborn$armure(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        Armures.retenir(entity, state);
    }

    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private boolean reborn$manche(boolean manche, @Local(argsOnly = true) ModelPart bras) {
        return manche && !Armures.couvreMonBras(bras == reborn$modele().rightArm);
    }

    @Inject(method = "renderHand", at = @At("TAIL"))
    private void reborn$bras(PoseStack pile, SubmitNodeCollector file, int lumiere, Identifier skin, ModelPart bras, boolean manche, CallbackInfo ci) {
        Armures.monBras(pile, file, lumiere, bras, bras == reborn$modele().rightArm, reborn$modele());
    }

    private PlayerModel reborn$modele() { return ((AvatarRenderer<?>) (Object) this).getModel(); }
}
