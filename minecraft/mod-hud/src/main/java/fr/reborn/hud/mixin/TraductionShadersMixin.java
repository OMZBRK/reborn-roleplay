package fr.reborn.hud.mixin;

import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler;
import fr.reborn.hud.rendu.TraductionShaders;
import org.spongepowered.asm.mixin.Mixin;

/** SPIR-V vers GLSL, un fil à la fois ({@link TraductionShaders}). */
@Mixin(GlPipelineRecompiler.class)
public class TraductionShadersMixin {

    @WrapMethod(method = "decompileShaders", require = 0)
    private Map<BackendRenderPipeline.CreateInfo.Shader, String> reborn$unSeulFil(BackendRenderPipeline.CreateInfo info,
            Operation<Map<BackendRenderPipeline.CreateInfo.Shader, String>> suite) {
        synchronized (TraductionShaders.TOUR) {
            return suite.call(info);
        }
    }
}
