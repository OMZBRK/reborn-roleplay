package fr.reborn.hud.mixin;

import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Un seul fil à la fois traduit les shaders. Minecraft 26.3 le fait sur tous ses fils de travail à chaque chargement de
 * ressources, et {@code spirv-cross.dll} arrête alors parfois le jeu net (code 0xC0000409, sans rapport) : mesures dans
 * MIGRATION_26.3.md §3 (« Arrêt net au rechargement »).
 */
@Mixin(GlPipelineRecompiler.class)
public class TraductionShadersMixin {

    @Unique
    private static final Object REBORN$TOUR = new Object();

    @WrapMethod(method = "decompileShaders", require = 0)
    private Map<BackendRenderPipeline.CreateInfo.Shader, String> reborn$unSeulFil(BackendRenderPipeline.CreateInfo info,
            Operation<Map<BackendRenderPipeline.CreateInfo.Shader, String>> suite) {
        synchronized (REBORN$TOUR) {
            return suite.call(info);
        }
    }
}
