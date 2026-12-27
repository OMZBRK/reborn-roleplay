package fr.reborn.affinite.mixin;

import fr.reborn.affinite.scene.Chaleur;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Ajoute le filtre de chaleur à la liste de l'image, sans toucher à l'unique filtre d'écran que reborn-hud se partage. */
@Mixin(GameRenderer.class)
public abstract class EcranMixin {

    @Shadow @Final private List<Identifier> requestedPostEffects;
    @Shadow @Final private Camera mainCamera;

    @Inject(method = "update", at = @At("TAIL"))
    private void affinite$chaleur(DeltaTracker d, CallbackInfo ci) {
        Identifier f = Chaleur.image(mainCamera);
        if (f != null) requestedPostEffects.add(f);
    }
}
