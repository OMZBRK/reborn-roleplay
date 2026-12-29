package fr.reborn.hud.mixin.modele;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Les couches qu'un modèle ordinaire vient d'ajouter : {@code ModeleObjet} garde leurs réglages et change leur forme. */
@Mixin(ItemStackRenderState.class)
public interface ItemStackRenderStateAccessor {

    @Accessor("activeLayerCount")
    int reborn$couches();

    @Accessor("activeLayerCount")
    void reborn$couches(int nombre);

    @Accessor("layers")
    ItemStackRenderState.LayerRenderState[] reborn$tableau();
}
