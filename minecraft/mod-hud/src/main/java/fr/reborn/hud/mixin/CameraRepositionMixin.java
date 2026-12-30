package fr.reborn.hud.mixin;

import fr.reborn.hud.cosmetic.RepositionMode;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caméra du mode repositionnement cosmétique : orbite propre (centrée) autour du
 * joueur pendant que {@code RepositionScreen} est ouvert. Après l'update vanilla,
 * on réécrit position + rotation depuis {@link RepositionMode} (comme
 * {@code CameraPhotoMixin}), avec un clip anti-mur pour ne pas rentrer dans les
 * blocs. Priorité sur la caméra épaule Reborn (qui se retire quand ce mode est actif).
 */
@Mixin(Camera.class)
public abstract class CameraRepositionMixin {

    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Unique
    private static final fr.reborn.hud.menu.tirage.CameraTirage.Pose reborn$poseTirage =
        new fr.reborn.hud.menu.tirage.CameraTirage.Pose();

    // Après alignWithEntity (cf. CameraThirdPersonMixin) : le culling se construit ensuite
    // sur notre caméra → pas de trous de chunks.
    @Inject(method = "update", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V", shift = At.Shift.AFTER))
    private void reborn$repositionCamera(DeltaTracker deltaTracker, CallbackInfo ci) {
        // Test de la Feuille (16/10) : plan fixe de ¾ face posé dans le monde, glissements d'entrée et de retour.
        fr.reborn.hud.menu.tirage.CameraTirage tir = fr.reborn.hud.menu.tirage.CameraTirage.INSTANCE;
        if (tir.active()) {
            net.minecraft.client.Camera self = (net.minecraft.client.Camera) (Object) this;
            tir.poser(Minecraft.getInstance(), self.position(), self.yRot(), self.xRot(),
                deltaTracker.getGameTimeDeltaPartialTick(true), reborn$poseTirage);
            setRotation(reborn$poseTirage.yaw, reborn$poseTirage.pitch);
            setPosition(reborn$poseTirage.pos);
            return;
        }
        // Essayage du tailleur (boutiques, 15/10) : point de vue fixe en face du personnage, posé dans le monde.
        fr.reborn.hud.boutique.CameraEssayage ess = fr.reborn.hud.boutique.CameraEssayage.INSTANCE;
        if (ess.active()) {
            Minecraft mc = Minecraft.getInstance();
            float pt = deltaTracker.getGameTimeDeltaPartialTick(true);
            setRotation(ess.yaw(), ess.pitch());
            setPosition(ess.position(mc.player == null ? null : mc.player.getEyePosition(pt)));
            return;
        }
        RepositionMode mode = RepositionMode.INSTANCE;
        if (!mode.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        Vec3 focus = mode.focus(mc);
        Vec3 target = mode.cameraPosition(mc);
        setRotation(mode.camYaw(), mode.camPitch());
        setPosition(reborn$clip(mc.player, focus, target));
    }

    /** Le champ que le jeu utilise vraiment pour dessiner ; {@code getFov} ne fait que le relire. */
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void reborn$champFixe(float partiel, CallbackInfoReturnable<Float> cir) {
        if (RepositionMode.INSTANCE.champFixe()) cir.setReturnValue(RepositionMode.CHAMP);
    }

    /** Réduit la distance si un mur est entre le focus et la caméra. */
    @Unique
    private Vec3 reborn$clip(Entity e, Vec3 from, Vec3 to) {
        HitResult hit = e.level().clip(new ClipContext(
            from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
        if (hit.getType() != HitResult.Type.BLOCK) return to;
        Vec3 hp = hit.getLocation();
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        return len < 1.0e-4 ? hp : hp.subtract(dir.scale(0.2 / len));
    }
}
