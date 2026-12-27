package fr.reborn.affinite.scene;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * L'air qui tremble au-dessus des flammes : un filtre d'image, qui relit tout l'écran deux fois. Il n'est donc demandé que si une flamme
 * proche et visible brûle vraiment, jamais en qualité réduite, et il suit l'option « Distorsion de l'écran » du jeu.
 */
public final class Chaleur {

    private static final Identifier FILTRE = Identifier.fromNamespaceAndPath("reborn-affinites", "chaleur"),
        FOYERS = Identifier.fromNamespaceAndPath("reborn-affinites", "textures/effect/foyers.png");
    private static final int NOMBRE = 3;

    /** La pointe d'une flamme, la largeur de la colonne d'air (blocs), sa force. */
    private record Foyer(Vec3 pointe, float large, float force) {}

    private static final List<Foyer> VUS = new ArrayList<>();
    private static DynamicTexture image;

    private Chaleur() {}

    static void vider() { VUS.clear(); }

    static void ajouter(Vec3 pointe, float large, float force) {
        force *= (float) (double) Minecraft.getInstance().options.screenEffectScale().get();
        if (force > 0.02f && !Qualite.reduite()) VUS.add(new Foyer(pointe, large, force));
    }

    /** Charge le filtre avant la première flamme : le compiler en plein jeu fige l'image. */
    public static void prechauffer(Minecraft mc) {
        if (Qualite.reduite() || mc.getShaderManager() == null || mc.getTextureManager() == null) return;
        preparer(mc);
        mc.getShaderManager().getPostChain(FILTRE, LevelTargetBundle.MAIN_TARGETS);
    }

    private static void preparer(Minecraft mc) {
        if (image != null) return;
        image = new DynamicTexture("reborn-affinites foyers", 8, 1, false);
        mc.getTextureManager().register(FOYERS, image);
    }

    /** Un mur entre l'œil et la flamme : rien ne tremble. */
    private static boolean cache(Vec3 oeil, Vec3 pointe) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null || mc.player == null || mc.level.clip(new ClipContext(oeil, pointe, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.BLOCK;
    }

    /** Après la caméra de cette image : les foyers visibles vont au filtre. Dit s'il faut le poser. */
    public static Identifier image(Camera c) {
        if (VUS.isEmpty()) return null;
        Matrix4f m = c.getViewRotationProjectionMatrix(new Matrix4f());
        List<Foyer> l = new ArrayList<>(VUS);
        l.sort(Comparator.comparingDouble(f -> f.pointe.distanceToSqr(c.position())));
        preparer(Minecraft.getInstance());
        NativeImage i = image.getPixels();
        int n = 0;
        double t = System.currentTimeMillis() % 20_000 / 20_000.0;
        i.setPixel(0, 0, 0xFF000000 | seize(t) << 8);
        for (Foyer f : l) {
            if (n == NOMBRE) break;
            Vec3 d = f.pointe.subtract(c.position());
            Vector4f p = m.transform(new Vector4f((float) d.x, (float) d.y, (float) d.z, 1));
            if (p.w < 0.2f) continue;
            float x = p.x / p.w * 0.5f + 0.5f, y = p.y / p.w * 0.5f + 0.5f;
            if (x < -0.2f || x > 1.2f || y < -0.45f || y > 1.2f) continue;
            // Une longueur debout, projetée au même endroit.
            Vector4f q = m.transform(new Vector4f((float) d.x, (float) d.y + f.large, (float) d.z, 1));
            float large = Math.abs(q.y / q.w - p.y / p.w) * 0.5f;
            // Plus loin, l'air ne bougerait que d'un pixel.
            if (large < 0.012f || cache(c.position(), f.pointe)) continue;
            int a = seize((x + 0.5) / 2), b = seize((y + 0.5) / 2), w = seize(large);
            i.setPixel(1 + n * 2, 0, (b & 255) << 24 | (a >> 8) << 16 | (a & 255) << 8 | b >> 8);
            i.setPixel(2 + n * 2, 0, 0xFF000000 | w << 8 | Math.round(Math.clamp(f.force, 0, 1) * 255));
            n++;
        }
        if (n == 0) return null;
        for (int k = n; k < NOMBRE; k++) i.setPixel(2 + k * 2, 0, 0xFF000000);
        image.upload();
        return FILTRE;
    }

    private static int seize(double v) { return (int) Math.round(Math.clamp(v, 0, 1) * 65535); }
}
