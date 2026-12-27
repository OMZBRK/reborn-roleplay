package fr.reborn.affinite.scene;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import fr.reborn.affinite.mixin.TuyauxAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;

/** Tout ce qui brûle, coule, brille, fume ou souffle, en un seul lot par image, avec notre shader {@code core/feu}. */
final class Feu {

    static final int FLAMME = 0, HALO = 1, ETINCELLE = 2, FUMEE = 3, SOUFFLE = 4, EAU = 5, TRAIT = 6, PIERRE = 7, FEUILLE = 8, RUBAN = 9, GOUTTE = 10;

    private static final Identifier NOM = Identifier.fromNamespaceAndPath("reborn-affinites", "core/feu");
    private static final RenderPipeline TUYAU = TuyauxAccessor.affinite$inscrire(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath("reborn-affinites", "pipeline/feu"))
        .withVertexShader(NOM).withFragmentShader(NOM)
        .withVertexBinding(0, DefaultVertexFormat.ENTITY).withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .withCull(false).build());
    private static final RenderType TYPE = RenderType.create("reborn_affinites_feu", RenderSetup.builder(TUYAU).sortOnUpload().createRenderSetup());
    /** Par forme : quatre coins, puis teinte, mode, hauteur, graine et trois réglages. */
    private static final int PAS = 22;
    private static final Vector3f HAUT = new Vector3f(0, 1, 0);

    private final Vec3 oeil;
    /** La droite et le haut de l'image. */
    private final Vector3f droite, dessus;
    private final Quaternionf face;
    private final int temps;
    /** Gardés d'une image à l'autre, un pour celle qui se dessine et un pour celle qui se prépare : rien à jeter soixante fois par seconde. */
    private static final float[][] RESERVE = {new float[PAS * 256], new float[PAS * 256]};
    private static int tour;
    private final int place = tour++ & 1;
    private float[] v = RESERVE[place];
    private int n;

    /** Lit cette classe au lancement, pour que le shader soit inscrit avant le chargement des ressources. */
    static void inscrire() {}

    Feu(LevelRenderContext ctx, long now) {
        var c = ctx.levelState().cameraRenderState;
        oeil = c.pos;
        Quaternionf q = c.orientation;
        face = new Quaternionf(q);
        droite = new Vector3f(1, 0, 0).rotate(q);
        dessus = new Vector3f(0, 1, 0).rotate(q);
        temps = (int) (now / 10 % 30_000);
    }

    /** Le plan de l'image, à tourner à son gré. */
    Quaternionf face() { return new Quaternionf(face); }

    /** De quel côté de l'image va cette direction du monde : -1 à gauche, 1 à droite. */
    float cote(Vec3 d) { return (float) (d.x * droite.x + d.y * droite.y + d.z * droite.z); }

    private void poser(Vec3 centre, Vector3f x, Vector3f y, float bas, float haut, float demi, int mode, float taille, int graine, float r, float g, float b, float a, float n0, float n1, float n2) {
        if (a <= 0.003f) return;
        if ((n + 1) * PAS > v.length) RESERVE[place] = v = Arrays.copyOf(v, v.length * 2);
        int i = n++ * PAS;
        float cx = (float) (centre.x - oeil.x), cy = (float) (centre.y - oeil.y), cz = (float) (centre.z - oeil.z);
        for (int k = 0; k < 4; k++) {
            float u = k == 0 || k == 3 ? -demi : demi, w = k < 2 ? bas : haut;
            v[i + k * 3] = cx + x.x * u + y.x * w;
            v[i + k * 3 + 1] = cy + x.y * u + y.y * w;
            v[i + k * 3 + 2] = cz + x.z * u + y.z * w;
        }
        v[i + 12] = r;
        v[i + 13] = g;
        v[i + 14] = b;
        v[i + 15] = Math.min(1, a);
        v[i + 16] = mode;
        v[i + 17] = taille;
        v[i + 18] = graine;
        v[i + 19] = n0;
        v[i + 20] = n1;
        v[i + 21] = n2;
    }

    /** Une flamme debout, qui pivote vers l'image. {@code vent} de -1 à 1, {@code agite} et {@code chaud} de 0 à 1. */
    void flamme(Vec3 pied, float hauteur, float vent, float agite, float chaud, int graine, float a) {
        if (hauteur < 0.02f) return;
        // Un peu penchée vers l'image vue de haut, pour ne jamais se réduire à une lame.
        Vector3f y = new Vector3f(HAUT).lerp(dessus, 0.35f).normalize();
        poser(pied, droite, y, -0.02f * hauteur, hauteur, hauteur * 0.9f, FLAMME, hauteur, graine, Math.clamp(chaud, 0, 1), 0, 0, a, Math.clamp(vent, -1, 1), Math.clamp(agite, 0, 1), 0.9f);
    }

    private void image(Vec3 c, int mode, float rayon, int graine, float r, float g, float b, float a, float age) {
        poser(c, droite, dessus, -rayon, rayon, rayon, mode, rayon, graine, r, g, b, a, 0, age, 0);
    }

    void halo(Vec3 c, float rayon, float r, float g, float b, float a) { image(c, HALO, rayon, 0, r, g, b, a, 0); }

    void etincelle(Vec3 c, float rayon, float r, float g, float b, float a) { image(c, ETINCELLE, rayon, 0, r, g, b, a, 0); }

    void fumee(Vec3 c, float rayon, int graine, float r, float g, float b, float a, float age) { image(c, FUMEE, rayon, graine, r, g, b, a, Math.clamp(age, 0, 1)); }

    /** La lumière d'un feu, posée à plat sur le sol. */
    void sol(Vec3 c, float rayon, float r, float g, float b, float a) {
        poser(c, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), -rayon, rayon, rayon, HALO, rayon, 0, r, g, b, a, 0, 0, 0);
    }

    /** Un trait d'air, dans la direction {@code d}, tourné vers l'image. */
    void souffle(Vec3 c, Vec3 d, float demi, float large, float r, float g, float b, float a) {
        Vector3f x = d.toVector3f().normalize(), vers = new Vector3f((float) (oeil.x - c.x), (float) (oeil.y - c.y), (float) (oeil.z - c.z));
        Vector3f y = vers.cross(x, new Vector3f());
        if (y.lengthSquared() < 1e-6f) return;
        poser(c, x, y.normalize(), -large, large, demi, SOUFFLE, large, 0, r, g, b, a, 0, 0, 0);
    }

    /** Une sphère d'eau ; {@code angle} : où est sa crête, {@code crete} : son éclat. */
    void eau(Vec3 c, float rayon, double angle, float agite, float crete, float a) {
        double q = angle % (2 * Math.PI);
        if (q > Math.PI) q -= 2 * Math.PI;
        if (q < -Math.PI) q += 2 * Math.PI;
        float l = rayon * 1.25f;
        poser(c, droite, dessus, -l, l, l, EAU, l, 0, 1, 1, 1, a, (float) (q / Math.PI), Math.clamp(agite, 0, 1), Math.clamp(crete, 0, 1));
    }

    /** Un point d'une ligne : sa demi-largeur, sa teinte, son rang le long d'un ruban. */
    record Point(Vec3 p, float large, float r, float g, float b, float a, int rang) {}

    /** Une ligne continue, sans joint : chaque bout partage ses bords avec le suivant. {@code blanc} : l'éclat de son cœur. */
    void ligne(boolean ruban, java.util.List<Point> l, float plein, float coeur, float blanc) {
        int k = l.size();
        if (k < 2) return;
        Vector3f[] bord = new Vector3f[k];
        for (int i = 0; i < k; i++) {
            Vec3 p = l.get(i).p, d = l.get(Math.min(k - 1, i + 1)).p.subtract(l.get(Math.max(0, i - 1)).p);
            Vector3f y = oeil.subtract(p).toVector3f().cross(d.toVector3f());
            bord[i] = y.lengthSquared() < 1e-9f ? new Vector3f(dessus) : y.normalize();
            // Un demi-tour brusque ne retourne pas le bord.
            if (i > 0 && bord[i].dot(bord[i - 1]) < 0) bord[i].negate();
            bord[i].mul(Math.max(0.0005f, l.get(i).large));
        }
        for (int i = 0; i + 1 < k; i++) {
            Point a = l.get(i), b = l.get(i + 1);
            int de = n;
            poser(a.p, droite, dessus, 0, 0, 0, ruban ? RUBAN : TRAIT, a.large, a.rang, a.r, a.g, a.b, a.a, plein, coeur, blanc);
            if (n == de) continue;
            coin(de, 0, a.p, bord[i], -1);
            coin(de, 1, b.p, bord[i + 1], -1);
            coin(de, 2, b.p, bord[i + 1], 1);
            coin(de, 3, a.p, bord[i], 1);
        }
    }

    private void coin(int forme, int k, Vec3 p, Vector3f bord, float s) {
        int i = forme * PAS + k * 3;
        v[i] = (float) (p.x - oeil.x) + bord.x * s;
        v[i + 1] = (float) (p.y - oeil.y) + bord.y * s;
        v[i + 2] = (float) (p.z - oeil.z) + bord.z * s;
    }

    void goutte(Vec3 c, float rayon, float r, float g, float b, float a) { image(c, GOUTTE, rayon, 0, r, g, b, a, 0); }

    /** Une pierre : deux blocs mal équarris l'un dans l'autre. {@code veine} : le chakra qui couve dedans ; {@code fantome} : son contour seul. */
    void pierre(Vec3 c, float taille, Quaternionf tour, int graine, float lum, float veine, float a, boolean fantome) {
        java.util.Random h = new java.util.Random(graine * 7919L + 5);
        boite(c, taille * (0.86f + 0.2f * h.nextFloat()), taille * (0.66f + 0.2f * h.nextFloat()), taille * (0.80f + 0.2f * h.nextFloat()), tour, graine, lum, veine, a, fantome);
        if (fantome) return;
        Vector3f o = new Vector3f((h.nextFloat() - 0.5f) * 1.1f, (h.nextFloat() - 0.4f) * 0.7f, (h.nextFloat() - 0.5f) * 1.1f).mul(taille).rotate(tour);
        Quaternionf q = new Quaternionf(tour).rotateY(0.5f + h.nextFloat()).rotateX(0.35f * h.nextFloat());
        float t = taille * (0.52f + 0.14f * h.nextFloat());
        boite(c.add(o.x, o.y, o.z), t, t * 0.9f, t, q, graine + 31, lum * 0.94f, veine, a, false);
    }

    private static final Vector3f[] AXES = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};

    private void boite(Vec3 c, float lx, float ly, float lz, Quaternionf tour, int graine, float lum, float veine, float a, boolean fantome) {
        float[] l = {lx, ly, lz};
        for (int i = 0; i < 6; i++) {
            int n = i / 2, u = (n + 1) % 3, w = (n + 2) % 3;
            // La hauteur de la face suit la verticale quand il y en a une.
            if (u == 1) { u = w; w = 1; }
            Vector3f d = new Vector3f(AXES[n]).mul(i % 2 == 0 ? 1 : -1).rotate(tour);
            Vec3 f = c.add(d.x * l[n], d.y * l[n], d.z * l[n]);
            if (d.x * (oeil.x - f.x) + d.y * (oeil.y - f.y) + d.z * (oeil.z - f.z) <= 0) continue;
            // Le jour du jeu : dessus clair, côtés inégaux, dessous sombre.
            float jour = lum * (d.y > 0 ? 0.72f + 0.36f * d.y : 0.72f + 0.26f * d.y) * (0.88f + 0.12f * Math.abs(d.x));
            poser(f, new Vector3f(AXES[u]).rotate(tour), new Vector3f(AXES[w]).rotate(tour), -l[w], l[w], l[u], PIERRE, l[u], graine * 6 + i, fantome ? 1 : Math.min(1, jour), fantome ? 0.80f : Math.min(1, jour), fantome ? 0.46f : Math.min(1, jour), a, Math.clamp(veine, 0, 1), fantome ? 1 : 0, Math.clamp(l[u] * 40 / 16, 0.13f, 1));
        }
    }

    /** Une feuille, dans la position {@code tour}. {@code clarte} : elle luit. */
    void feuille(Vec3 c, float taille, Quaternionf tour, int graine, float r, float g, float b, float a, float clarte) {
        poser(c, new Vector3f(1, 0, 0).rotate(tour), new Vector3f(0, 1, 0).rotate(tour), -taille, taille, taille * 0.75f, FEUILLE, taille, graine, r, g, b, a, clarte, 0, 0);
    }

    void soumettre(LevelRenderContext ctx) {
        if (n > 0) ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), TYPE, this::ecrire);
    }

    private void ecrire(PoseStack.Pose pose, VertexConsumer vc) {
        for (int j = 0; j < n; j++) {
            int i = j * PAS;
            for (int k = 0; k < 4; k++) vc.addVertex(pose, v[i + k * 3], v[i + k * 3 + 1], v[i + k * 3 + 2])
                .setColor(v[i + 12], v[i + 13], v[i + 14], v[i + 15])
                .setUv(k == 0 || k == 3 ? -1 : 1, k < 2 ? 0 : 1)
                .setUv1(temps, (int) v[i + 18])
                .setUv2((int) v[i + 16], (int) (v[i + 17] * 1000))
                .setNormal(v[i + 19], v[i + 20], v[i + 21]);
        }
    }
}
