package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import fr.reborn.hud.byakugan.ByakuganRenderState;
import fr.reborn.hud.creature.CreatureRenderState;
import fr.reborn.hud.creature.CreaturesClient;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Créatures : seuls le modèle et la texture passés au jeu changent ; le nom, la laisse, l'ombre, les flammes, la rougeur des
 * coups, les contours et l'invisibilité restent les siens. La silhouette du Byakugan
 * ({@link LivingEntityRendererByakuganMixin}) garde sa texture et prend notre forme. Tout le reste est dans
 * {@link CreaturesClient}.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererCreatureMixin {

    private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"))
    private void reborn$creatureExtraite(LivingEntity entite, LivingEntityRenderState etat, float partiel, CallbackInfo ci) {
        CreaturesClient.extraire(entite, etat, partiel);
    }

    @ModifyArg(method = SUBMIT, index = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"))
    private Model<?> reborn$creatureModele(Model<?> modele, @Local(argsOnly = true) LivingEntityRenderState etat) {
        return CreaturesClient.modele(etat, modele);
    }

    @ModifyReturnValue(method = "getRenderType", at = @At("RETURN"))
    private RenderType reborn$creatureTexture(RenderType type, LivingEntityRenderState etat, boolean visible, boolean transparent, boolean brille) {
        Identifier texture = CreaturesClient.texture(etat);
        if (texture == null || ((ByakuganRenderState) etat).reborn$byakugan()) return type;
        if (transparent) return RenderTypes.entityTranslucentCull(texture);
        return visible ? RenderTypes.entityCutoutCull(texture) : brille ? RenderTypes.outline(texture) : null;
    }

    /** Selle et autres habits sont faits pour le corps d'origine : ils flotteraient autour du nôtre. */
    @ModifyExpressionValue(method = SUBMIT, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
    private boolean reborn$creatureSansCouches(boolean couches, @Local(argsOnly = true) LivingEntityRenderState etat) {
        return couches && CreatureRenderState.de(etat) == null;
    }

    @ModifyReturnValue(method = "getBoundingBoxForCulling(Lnet/minecraft/world/entity/LivingEntity;F)Lnet/minecraft/world/phys/AABB;", at = @At("RETURN"))
    private AABB reborn$creatureBoite(AABB boite, LivingEntity entite, float partiel) {
        return CreaturesClient.boite(entite, boite);
    }
}
