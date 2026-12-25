package fr.reborn.hud.mixin.armes;

import fr.reborn.hud.armes.ArmesRegles;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Os sortis du corps (Shikotsumyaku), chaînes et chakra du Jūken (paumes, dôme, lions) : le mod les dessine dans le monde,
 * à part du joueur, et garde les derniers 400 ms après lui. Ils flottaient donc seuls au rangement, au KO, à la déconnexion
 * ou derrière un joueur sorti de l'écran. Ici, ils ne se voient que sur un corps dessiné à cette image et libre
 * ({@link ArmesRegles#osVisibles}).
 */
@Pseudo
@Mixin(targets = {"fr.reborn.combat.client.OsFx", "fr.reborn.combat.client.ChaineFx", "fr.reborn.combat.client.JukenFx"},
    remap = false)
public abstract class OsArmesMixin {

    @Shadow(remap = false) @Final private static Map<Integer, Object> ETATS;

    /** Joueurs relevés depuis la dernière image. */
    @Unique private static final Set<Integer> reborn$vus = new HashSet<>();
    /** Mis de côté le temps d'une image : hors champ, ils reprennent sans repousser. */
    @Unique private static final Map<Integer, Object> reborn$horsChamp = new HashMap<>();

    @Inject(method = "capture", at = @At("HEAD"), cancellable = true, remap = false)
    private static void reborn$corpsLibre(int id, float dt, double x, double y, double z, float lacet, CallbackInfo ci) {
        if (ArmesRegles.osVisibles(id)) {
            reborn$vus.add(id);
        } else {
            ETATS.remove(id);
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("HEAD"), remap = false)
    private static void reborn$sansFantome(LevelRenderContext c, CallbackInfo ci) {
        if (!ETATS.isEmpty()) {
            ETATS.keySet().removeIf(id -> !ArmesRegles.osVisibles(id));
            ETATS.entrySet().removeIf(e -> {
                if (reborn$vus.contains(e.getKey())) return false;
                reborn$horsChamp.put(e.getKey(), e.getValue());
                return true;
            });
        }
        reborn$vus.clear();
    }

    @Inject(method = "render", at = @At("RETURN"), remap = false)
    private static void reborn$rendre(LevelRenderContext c, CallbackInfo ci) {
        if (reborn$horsChamp.isEmpty()) return;
        ETATS.putAll(reborn$horsChamp);
        reborn$horsChamp.clear();
    }
}
