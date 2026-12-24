package fr.reborn.hud.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import fr.reborn.hud.rendu.DessinsDirects;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Trace les maillages de {@link DessinsDirects} après l'eau translucide, dans la passe de rendu du monde (26.3). */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererDessinsMixin {

    @Inject(method = "executeClassicTransparency", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucentAfterTerrain(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    private void reborn$apresEau(ChunkSectionsToRender terrain, FeatureRenderDispatcher.PreparedFrame objets,
                                 RenderPass passe, CallbackInfo ci) {
        DessinsDirects.tirer(passe);
    }

    @Inject(method = "executeOit", at = @At("RETURN"))
    private void reborn$apresMelange(ChunkSectionsToRender terrain, FeatureRenderDispatcher.PreparedFrame objets,
                                     CallbackInfo ci) {
        DessinsDirects.tirerApresMelange();
    }
}
