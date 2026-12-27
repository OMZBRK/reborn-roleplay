package fr.reborn.affinite;

import com.google.gson.JsonObject;
import fr.reborn.affinite.scene.CameraAffinite;
import fr.reborn.affinite.scene.Chaleur;
import fr.reborn.affinite.scene.EcranAffinite;
import fr.reborn.affinite.scene.Qualite;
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
import java.util.function.BooleanSupplier;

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
        Scene.preparer();
        LevelRenderEvents.COLLECT_SUBMITS.register(Scene::dessiner);
        // Le jeu jette parfois cette tâche en quittant le monde : le tic sans monde et l'arrivée rangent aussi.
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> ranger(mc)));
        ClientPlayConnectionEvents.JOIN.register((h, envoi, mc) -> ranger(mc));
        ClientTickEvents.END_CLIENT_TICK.register(AffiniteClient::tic);
    }

    private static void ranger(Minecraft mc) {
        CameraAffinite.INSTANCE.fermer(mc);
        Eleve.oublier();
        Scene.vider();
    }

    private static void tic(Minecraft mc) {
        if (mc.level == null) {
            if (!Eleve.tous().isEmpty() || CameraAffinite.INSTANCE.active()) ranger(mc);
            return;
        }
        Qualite.relire(mc);
        if (Eleve.tous().isEmpty()) return;
        for (Eleve e : Eleve.tous()) {
            var j = mc.level.getPlayerByUUID(e.id);
            if (j != null) Eleve.voir(j);
        }
        Eleve e = Eleve.moi();
        if (e == null || mc.player == null) return;
        tenir(mc, e);
        // Le serveur juge à notre heure : il lui faut savoir où nous en sommes, même quand rien ne se presse.
        if (++tics % 5 == 0 && e.finLe == 0 && e.prete && (e.phase == Regles.Phase.CHAKRA || e.phase == Regles.Phase.MUDRAS || e.phase == Regles.Phase.EPREUVE))
            Canal.geste("ici", "phase", e.phase.ordinal(), "t", e.temps(System.currentTimeMillis()));
        boolean ecran = mc.gui.screen() instanceof EcranAffinite;
        if (e.phase == Regles.Phase.MUDRAS) {
            if (ecran) EcranAffinite.ceder(mc);
        // Le tchat se ferme juste après avoir lancé la commande, et fermerait l'écran avec lui : on attend qu'il soit parti. Mais
        // l'épreuve de l'élément n'attend pas : un écran resté ouvert pendant les mudras lui cède la place.
        } else if (!ecran && (mc.gui.screen() == null || e.phase == Regles.Phase.EPREUVE && e.avant == Regles.Phase.MUDRAS && System.currentTimeMillis() - e.phaseLe < 1000))
            mc.gui.setScreen(new EcranAffinite(e));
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
                if (e.element.equals("katon")) Chaleur.prechauffer(mc);
                if (moi) {
                    // Sous un pack de shaders, Iris ne dessine pas nos formes : le serveur referme sans rien compter.
                    if (shaders == null) shaders = shaders();
                    if (shaders.getAsBoolean()) Canal.geste("shaders");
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

    /** Un pack de shaders est-il allumé ? Par l'API publique d'Iris, s'il est là. */
    private static BooleanSupplier shaders;

    private static BooleanSupplier shaders() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) return () -> false;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object seul = api.getMethod("getInstance").invoke(null);
            var enCours = api.getMethod("isShaderPackInUse");
            return () -> {
                try {
                    return (boolean) enCours.invoke(seul);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return false;
                }
            };
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return () -> false;
        }
    }

    /** Tout se range : l'écran, la caméra, la flamme. */
    static void finir(Minecraft mc, UUID de) {
        Eleve.fermer(de);
        CameraAffinite.INSTANCE.fermer(mc);
        if (mc.gui.screen() instanceof EcranAffinite) EcranAffinite.ceder(mc);
    }
}
