package fr.reborn.affinite;

import com.google.gson.JsonObject;
import fr.reborn.affinite.scene.CameraAffinite;
import fr.reborn.affinite.scene.EcranAffinite;
import fr.reborn.affinite.scene.Scene;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * L'apprentissage des affinités, côté image. ShinobiAbilities (paquet affinite) tire les épreuves et juge ; ici, on filme, on
 * anime, on dessine et on envoie les appuis. Les mudras restent ceux de ShinobiCore et de reborn-hud : pendant cette étape, aucun
 * écran n'est ouvert, et leur barre prend les touches comme toujours.
 */
public final class AffiniteClient implements ClientModInitializer {

    private static int tics;

    @Override
    public void onInitializeClient() {
        Canal.ouvrir(AffiniteClient::recevoir);
        if (FabricLoader.getInstance().isModLoaded("player_animation_library")) Gestes.brancher();
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, rendu, aide, ctx) -> {
            if (rendu instanceof AvatarRenderer<?> r) aide.register(new Corps(r));
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(Scene::dessiner);
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
            CameraAffinite.INSTANCE.fermer(mc);
            Eleve.oublier();
            Scene.vider();
        }));
        ClientTickEvents.END_CLIENT_TICK.register(AffiniteClient::tic);
    }

    private static void tic(Minecraft mc) {
        if (mc.level == null) return;
        for (Eleve e : Eleve.tous()) {
            var j = mc.level.getPlayerByUUID(e.id);
            if (j != null) Eleve.voir(j);
        }
        Eleve e = Eleve.moi();
        if (e == null || mc.player == null) return;
        tenir(mc, e);
        if (++tics % 20 == 0) Canal.geste("ici");
        boolean ecran = mc.gui.screen() instanceof EcranAffinite;
        if (e.phase == Regles.Phase.MUDRAS) {
            if (ecran) EcranAffinite.ceder(mc);
        // Le tchat se ferme juste après avoir lancé la commande, et fermerait l'écran avec lui : on attend qu'il soit parti.
        } else if (!ecran && mc.gui.screen() == null) mc.gui.setScreen(new EcranAffinite(e));
    }

    /** Le vrai joueur reste sur place, face à la caméra. */
    private static void tenir(Minecraft mc, Eleve e) {
        var p = mc.player;
        p.setDeltaMovement(Vec3.ZERO);
        p.setPos(e.place.x, e.place.y, e.place.z);
        p.setSprinting(false);
        p.setYRot(e.cap);
        p.setXRot(0);
    }

    private static void recevoir(JsonObject o) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        UUID de = UUID.fromString(o.get("de").getAsString());
        boolean moi = de.equals(mc.player.getUUID());
        switch (o.get("t").getAsString()) {
            case "debut" -> {
                Eleve e = Eleve.ouvrir(de, moi, o);
                if (moi) {
                    CameraAffinite.INSTANCE.ouvrir(mc, e);
                    if (mc.gui.screen() instanceof EcranAffinite x) x.reprendre(e);
                }
            }
            case "rien" -> Eleve.fermer(de);
            case "ferme" -> finir(mc, de);
            default -> {
                Eleve e = Eleve.de(de);
                if (e != null) e.recevoir(o);
            }
        }
    }

    /** Tout se range : l'écran, la caméra, la flamme. */
    static void finir(Minecraft mc, UUID de) {
        Eleve.fermer(de);
        CameraAffinite.INSTANCE.fermer(mc);
        if (mc.gui.screen() instanceof EcranAffinite) EcranAffinite.ceder(mc);
    }
}
