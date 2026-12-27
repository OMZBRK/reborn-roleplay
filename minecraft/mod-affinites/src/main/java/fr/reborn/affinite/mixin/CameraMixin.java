package fr.reborn.affinite.mixin;

import fr.reborn.affinite.scene.CameraAffinite;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * La caméra de l'épreuve. Posée juste avant {@code calculateFov}, donc après toutes les caméras accrochées à
 * {@code alignWithEntity} (reborn-hud, TestReborn) et avant le calcul du champ visible : aucune des deux n'a à la connaître.
 */
@Mixin(value = Camera.class, priority = 3500)
public abstract class CameraMixin {

    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    /** Drapeaux « matrice de vue » (1) et « vue × projection » (2) à refaire. */
    @Shadow private int matrixPropertiesDirty;

    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float lacet, float tangage);

    @Inject(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;calculateFov(F)F"))
    private void affinite$camera(DeltaTracker d, CallbackInfo ci) {
        CameraAffinite c = CameraAffinite.INSTANCE;
        if (!c.active()) return;
        Camera moi = (Camera) (Object) this;
        c.image(moi.position(), d.getGameTimeDeltaPartialTick(true));
        setRotation(c.lacet(), c.tangage());
        // Le jeu ne sait pas rouler la caméra : on pose son orientation complète, « haut » compris.
        rotation.set(c.orientation());
        forwards.set(0, 0, -1).rotate(rotation);
        up.set(0, 1, 0).rotate(rotation);
        left.set(-1, 0, 0).rotate(rotation);
        matrixPropertiesDirty |= 3;
        setPosition(c.position());
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void affinite$champ(float partiel, CallbackInfoReturnable<Float> cir) {
        if (CameraAffinite.INSTANCE.active()) cir.setReturnValue(CameraAffinite.INSTANCE.fov());
    }
}
