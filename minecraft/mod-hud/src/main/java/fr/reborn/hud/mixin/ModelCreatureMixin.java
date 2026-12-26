package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.reborn.hud.creature.CreatureModele;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Créatures : {@code renderToBuffer} est fermé, notre modèle prend donc la main ici. Les autres modèles du jeu passent sans
 * rien créer (un simple test de type).
 */
@Mixin(Model.class)
public abstract class ModelCreatureMixin {

    @WrapWithCondition(method = "renderToBuffer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private boolean reborn$creature(ModelPart racine, PoseStack pile, VertexConsumer tampon, int lumiere, int surcouche, int couleur) {
        if (!((Object) this instanceof CreatureModele modele)) return true;
        modele.dessiner(pile, tampon, lumiere, surcouche, couleur);
        return false;
    }
}
