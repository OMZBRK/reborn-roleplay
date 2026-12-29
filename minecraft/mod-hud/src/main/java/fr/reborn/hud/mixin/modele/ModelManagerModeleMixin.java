package fr.reborn.hud.mixin.modele;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fr.reborn.hud.modele.Modeles;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Un objet qui a une fiche dans {@code modeles/objets/} est dessiné par le mod, dans tous les affichages du jeu. */
@Mixin(ModelManager.class)
public abstract class ModelManagerModeleMixin {

    @ModifyReturnValue(method = "getItemModel", at = @At("RETURN"))
    private ItemModel reborn$modele(ItemModel duJeu, Identifier id) {
        return Modeles.habiller(id, duJeu);
    }
}
