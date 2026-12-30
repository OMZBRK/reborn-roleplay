package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import fr.reborn.hud.rendu.TraductionShaders;
import org.spongepowered.asm.mixin.Mixin;

/** Lecture et libération d'un shader SPIR-V, un fil à la fois ({@link TraductionShaders}). */
@Mixin(SPIRVModule.class)
public class LectureShadersMixin {

    @WrapMethod(method = "doReflection", require = 0)
    private void reborn$lire(Operation<Void> suite) {
        synchronized (TraductionShaders.TOUR) {
            suite.call();
        }
    }

    @WrapMethod(method = "close", require = 0)
    private void reborn$liberer(Operation<Void> suite) {
        synchronized (TraductionShaders.TOUR) {
            suite.call();
        }
    }
}
