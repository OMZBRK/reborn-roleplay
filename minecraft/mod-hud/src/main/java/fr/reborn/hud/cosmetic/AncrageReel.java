package fr.reborn.hud.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.reborn.hud.anchor.TeteAncre;
import fr.reborn.hud.cosmetic.CosmeticTransform.Anchor;
import fr.reborn.hud.cosmetic.PlacementCalcul.Forme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Où sont <b>vraiment</b> les objets portés par le joueur local : la matrice de chaque os et les sommets de chaque modèle,
 * captés pendant que {@link CosmeticFeatureRenderer} les dessine, tant que l'outil de placement est ouvert. Le gizmo s'y
 * pose : il ne devine rien, il suit les animations, la taille du personnage, le {@code display} du modèle et tout écart
 * ajouté entre l'os et l'objet (une armure qui pousse le sac vers l'arrière).
 *
 * <p>Les os captés à une image servent à l'écran de l'image suivante (l'interface est extraite avant le monde). Thread de
 * rendu uniquement.
 */
public final class AncrageReel {

    private static final Anchor[] OS = Anchor.values();
    /** Os → axes monde, relatif à la caméra du moment de la capture. */
    private static final Matrix4f[] MONDE = new Matrix4f[OS.length];
    /** Repère où ce placement s'applique vraiment : matrice de dessin, placement défait. */
    private record Pose(Anchor os, Matrix4f repere, long image) {}
    private static final Map<String, Pose> POSES = new HashMap<>();
    private static Vec3 camera;
    private static long image = -1;
    private static final Map<String, Map<ItemDisplayContext, Forme>> FORMES = new HashMap<>();

    private AncrageReel() {}

    static {
        for (int i = 0; i < OS.length; i++) MONDE[i] = new Matrix4f();
    }

    static void oublier() {
        camera = null;
        image = -1;
        POSES.clear();
        FORMES.clear();
    }

    /** Crochet de {@code CosmeticFeatureRenderer.renderCosmetic} ; {@code pose} : l'objet tel que dessiné, {@code pile} : avant tout ancrage. */
    static void capter(String id, CosmeticTransform t, Matrix4f pose, ItemStack objet, ItemModelResolver modeles, LivingEntity porteur, PlayerModel corps,
                       AvatarRenderState etat, PoseStack pile) {
        Minecraft mc = Minecraft.getInstance();
        var cam = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        if (porteur != mc.player || !TeteAncre.passeMonde(cam)) return;
        if (image != TeteAncre.image() || camera == null) {
            image = TeteAncre.image();
            camera = cam.pos;
            for (Anchor a : OS) {
                pile.pushPose();
                CosmeticFeatureRenderer.anchorPose(corps, etat, a, pile);
                MONDE[a.ordinal()].set(pile.last().pose());
                pile.popPose();
            }
        }
        POSES.put(id, new Pose(t.anchor, pose.mul(PlacementCalcul.matrice(t).invert()), image));
        if (!FORMES.containsKey(id)) {
            Map<ItemDisplayContext, Forme> m = new EnumMap<>(ItemDisplayContext.class);
            for (ItemDisplayContext c : new ItemDisplayContext[]{CosmeticFeatureRenderer.displayContextFor(Anchor.TORSO),
                CosmeticFeatureRenderer.displayContextFor(Anchor.HEAD), ItemDisplayContext.NONE}) {
                ItemStackRenderState rs = new ItemStackRenderState();
                modeles.updateForLiving(rs, objet, c, porteur);
                List<Vector3f> l = new ArrayList<>();
                rs.visitExtents(p -> l.add(new Vector3f(p)));
                m.put(c, new Forme(l.toArray(new Vector3f[0])));
            }
            FORMES.put(id, m);
        }
    }

    /**
     * Repère de l'objet sur cet os, en axes monde, relatif à cette caméra ; {@code false} tant que rien n'a été dessiné. Un
     * objet qui vient de changer d'os prend l'os seul, le temps d'une image.
     */
    public static boolean os(String id, Anchor a, Vector3d cam, Matrix4f out) {
        if (camera == null) return false;
        Pose p = POSES.get(id);
        out.translation((float) (camera.x - cam.x), (float) (camera.y - cam.y), (float) (camera.z - cam.z))
            .mul(p != null && p.os == a && p.image == image ? p.repere : MONDE[a.ordinal()]);
        return true;
    }

    /** Forme de l'objet telle que dessinée sur cet os ; null tant qu'il n'a pas été dessiné. */
    public static Forme forme(String id, Anchor a) { return forme(id, CosmeticFeatureRenderer.displayContextFor(a)); }

    /** Forme de l'objet sans {@code display}. */
    public static Forme brute(String id) { return forme(id, ItemDisplayContext.NONE); }

    private static Forme forme(String id, ItemDisplayContext c) {
        Map<ItemDisplayContext, Forme> m = FORMES.get(id);
        return m == null ? null : m.get(c);
    }
}
