package fr.reborn.hud.mixin;

import fr.reborn.hud.creature.CreatureEntree;
import fr.reborn.hud.creature.CreatureRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Ajoute la créature du serveur à l'état de rendu des entités vivantes. */
@Mixin(LivingEntityRenderState.class)
public class LivingEntityRenderStateCreatureMixin implements CreatureRenderState {

    @Unique
    private CreatureEntree reborn$creature;

    @Override
    public CreatureEntree reborn$creature() { return reborn$creature; }

    @Override
    public void reborn$creature(CreatureEntree entree) { reborn$creature = entree; }
}
