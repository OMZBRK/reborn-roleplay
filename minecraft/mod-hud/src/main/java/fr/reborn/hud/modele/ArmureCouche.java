package fr.reborn.hud.modele;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.reborn.hud.creature.CreaturesClient;
import fr.reborn.hud.modele.ArmureForme.Piece;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.player.PlayerModelType;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * L'armure sur le corps d'un joueur. La pose est lue ici, quand le modèle partagé est dans celle de ce joueur, animations
 * comprises ; la géométrie est écrite plus tard, quand le jeu vide sa file.
 */
public final class ArmureCouche extends RenderLayer<AvatarRenderState, PlayerModel> {

    /** Poses prêtées : la file est vidée dans l'image en cours, une pose plus vieille est libre. */
    private static final ArrayDeque<ArmurePose> RESERVE = new ArrayDeque<>();
    private static final long LIBRE = 200_000_000L;
    private static final int RESERVE_MAX = 256;
    private static final Map<Integer, ArmurePose.Retard> RETARDS = new HashMap<>();
    private static final long RETARD_OUBLI = 5_000_000_000L;

    private static boolean shaders;
    /** Banc : temps passé à lire les poses et à écrire les sommets. */
    private static boolean mesure;
    private static long poses, posesNs, dessins, dessinsNs;

    public ArmureCouche(RenderLayerParent<AvatarRenderState, PlayerModel> parent) { super(parent); }

    @Override
    public void submit(PoseStack pile, SubmitNodeCollector file, int lumiere, AvatarRenderState etat, float yRot, float xRot) {
        ModeleObjet a = Armures.de(etat);
        if (a == null || etat.isSpectator || etat.isInvisible) return;
        ModeleObjet.Vue vue = a.vue();
        if (vue == null) return;
        PlayerModel modele = getParentModel();
        var m = pile.last().pose();
        double loin = m.m30() * (double) m.m30() + m.m31() * (double) m.m31() + m.m32() * (double) m.m32();
        // dans le monde, la pile part de la caméra ; dans un portrait de menu, elle n'a rien à voir avec la distance du joueur
        boolean monde = Minecraft.getInstance().level != null && Math.abs(loin - etat.distanceToCameraSq) < 4 + 0.15 * etat.distanceToCameraSq;

        long debut = mesure ? System.nanoTime() : 0;
        ArmurePose pose = reserver();
        pose.sansHaut = !modele.head.visible;   // corps vu à la première personne : rien devant les yeux
        pose.distance = monde ? (float) Math.sqrt(loin) : -1;
        pose.facesDeDos = shaders;
        pose.manche[0] = etat.showRightSleeve;
        pose.manche[1] = etat.showLeftSleeve;
        boolean mince = etat.skin.model() == PlayerModelType.SLIM;
        pose.lire(m, modele, mince, monde && etat.id != 0 ? RETARDS.computeIfAbsent(etat.id, k -> new ArmurePose.Retard()) : null);
        if (mesure) {
            poses++;
            posesNs += System.nanoTime() - debut;
        }
        envoyer(pile, file, vue, pose, mince, lumiere, LivingEntityRenderer.getOverlayCoords(etat, 0), etat.outlineColor);
    }

    static void envoyer(PoseStack pile, SubmitNodeCollector file, ModeleObjet.Vue vue, ArmurePose pose, boolean mince, int lumiere, int surcouche, int contour) {
        ArmureForme f = vue.forme().armure();
        Piece[] pieces = mince ? f.mince : f.large;
        Identifier carte = vue.texture().carte();
        var genre = RenderTypes.entityCutoutCull(carte);
        file.submitCustomGeometry(pile, genre, (p, t) -> {
            long debut = mesure ? System.nanoTime() : 0;
            pose.dessiner(pieces, t, lumiere, surcouche, -1);
            if (mesure) {
                dessins++;
                dessinsNs += System.nanoTime() - debut;
            }
        });
        if (contour != 0) {
            genre.outline().ifPresent(o -> file.submitCustomGeometry(pile, o,
                (p, t) -> pose.dessiner(pieces, t, LightCoordsUtil.FULL_BRIGHT, surcouche, contour)));
        }
    }

    static ArmurePose reserver() {
        long maintenant = System.nanoTime();
        ArmurePose p = RESERVE.peekFirst();
        p = p != null && maintenant - p.ne > LIBRE ? RESERVE.pollFirst() : new ArmurePose();
        p.ne = maintenant;
        if (RESERVE.size() < RESERVE_MAX) RESERVE.addLast(p);
        return p;
    }

    static void mesurer(boolean oui) {
        mesure = oui;
        poses = posesNs = dessins = dessinsNs = 0;
    }

    static String bilan() {
        return String.format(java.util.Locale.ROOT, "par armure : pose %.1f µs, sommets %.1f µs (%d dessins)",
            poses == 0 ? 0 : posesNs / 1e3 / poses, dessins == 0 ? 0 : dessinsNs / 1e3 / dessins, dessins);
    }

    static void tick() {
        shaders = CreaturesClient.shaders();
        if (RETARDS.isEmpty()) return;
        long maintenant = System.nanoTime();
        RETARDS.values().removeIf(r -> maintenant - r.vu > RETARD_OUBLI);
    }
}
