package fr.reborn.hud.creature;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** Posé sur l'état de rendu de chaque entité vivante par {@code LivingEntityRenderStateCreatureMixin}. */
public interface CreatureRenderState {

    /** null : pas une créature, ou son modèle manque ; l'animal du jeu se dessine comme d'habitude. */
    CreatureEntree reborn$creature();

    void reborn$creature(CreatureEntree entree);

    static CreatureEntree de(LivingEntityRenderState etat) { return ((CreatureRenderState) etat).reborn$creature(); }
}
