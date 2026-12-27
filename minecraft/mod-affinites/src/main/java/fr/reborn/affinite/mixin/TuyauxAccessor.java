package fr.reborn.affinite.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Inscrit notre shader avec ceux du jeu : il est compilé pendant l'écran de chargement, pas au milieu d'un combat. */
@Mixin(RenderPipelines.class)
public interface TuyauxAccessor {
    @Invoker("registerOptional")
    static RenderPipeline affinite$inscrire(RenderPipeline t) { throw new AssertionError(); }
}
