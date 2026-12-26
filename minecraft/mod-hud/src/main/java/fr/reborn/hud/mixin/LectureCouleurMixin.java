package fr.reborn.hud.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures d'écran noires avec Distant Horizons (défaut du jeu 26.3, vu le 26/12). Relire une image de profondeur coupe la lecture
 * des couleurs du cadre partagé ({@code glReadBuffer(GL_NONE)}), et le jeu ne la rallume jamais. Distant Horizons lit la profondeur à
 * chaque image : F2 et le Mode Photo échouent alors (« GL error 1282 ») et laissent une image noire. On rallume la lecture après chaque
 * profondeur. Reborn Light fait la même chose de son côté, les deux ensemble ne se gênent pas.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
abstract class LectureCouleurMixin {
    @Shadow @Final private int readFbo;

    @Inject(method = "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V",
            at = @At("RETURN"), require = 0)
    private void reborn$rallumerLesCouleurs(GpuTexture source, GpuBuffer destination, long offset, Runnable callback, int mip, int x, int y,
                                            int width, int height, CallbackInfo ci) {
        if (!source.getFormat().hasDepthAspect()) return;
        GlStateManager._glBindFramebuffer(GL33C.GL_READ_FRAMEBUFFER, readFbo);
        GL33C.glReadBuffer(GL33C.GL_COLOR_ATTACHMENT0);
        GlStateManager._glBindFramebuffer(GL33C.GL_READ_FRAMEBUFFER, 0);
    }
}
