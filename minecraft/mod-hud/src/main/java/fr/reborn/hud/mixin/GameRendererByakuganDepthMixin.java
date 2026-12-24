package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import fr.reborn.hud.byakugan.ByakuganClient;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Byakugan (lot 5, étape B) : la projection du monde de l'image (balancement de la marche et nausée compris) est passée au
 * filtre avec l'état de la caméra ({@link ByakuganClient#vue}) : il replace chaque pixel dans le monde, pour la grille des
 * blocs.
 *
 * <p>La profondeur du monde, dont le filtre a aussi besoin, n'est plus l'affaire de ce mixin : depuis 26.3, dès qu'un filtre
 * est posé, le jeu dessine la main sur une profondeur à part puis la réunit à celle du monde ({@code render3dHud},
 * {@code integrate3DHudDepth}). En 26.2 il la vidait juste avant la main, et ce mixin sautait ce vidage.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererByakuganDepthMixin {

    @WrapOperation(method = "renderLevel()V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private GpuBufferSlice reborn$vueDuFiltre(ProjectionMatrixBuffer buffer, Matrix4f projection, Operation<GpuBufferSlice> original,
                                             @Local CameraRenderState cam) {
        ByakuganClient.vue(projection, cam);
        return original.call(buffer, projection);
    }
}
