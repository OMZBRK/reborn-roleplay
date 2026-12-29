package fr.reborn.hud.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

import java.util.Arrays;

/**
 * Traits et formes <b>lissés</b> (obliques, courbes, disques), soumis comme un seul élément GUI (voir {@link LotGui} pour la
 * raison). Coordonnées GUI à virgule ; le lissage est un liseré d'un pixel écran qui fond vers le transparent.
 */
public final class LotTraits {

    private final GuiGraphicsExtractor ctx;
    private final Matrix3x2f pose;
    private final ScreenRectangle ciseau;
    /** Un pixel écran, en unités GUI. */
    private final float px;
    /** Quadrilatères : 4 × (x, y), et 4 couleurs. */
    private float[] p = new float[8 * 128];
    private int[] c = new int[4 * 128];
    private int n;

    private LotTraits(GuiGraphicsExtractor ctx) {
        this.ctx = ctx;
        this.pose = new Matrix3x2f(ctx.pose());
        this.ciseau = ctx.scissorStack.peek();
        this.px = 1f / DaKit.echelleGui();
    }

    public static LotTraits ouvrir(GuiGraphicsExtractor ctx) { return new LotTraits(ctx); }

    private void quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
        if ((c0 | c1 | c2 | c3) >>> 24 == 0) return;
        if (n * 8 + 8 > p.length) {
            p = Arrays.copyOf(p, p.length * 2);
            c = Arrays.copyOf(c, c.length * 2);
        }
        // toujours dans le sens de ctx.fill (bas, droite, haut) : le jeu n'affiche qu'une face
        boolean bon = (x2 - x0) * (y3 - y1) - (x3 - x1) * (y2 - y0) < 0;
        int i = n * 8, j = n * 4;
        p[i] = x0;
        p[i + 1] = y0;
        p[i + 2] = bon ? x1 : x3;
        p[i + 3] = bon ? y1 : y3;
        p[i + 4] = x2;
        p[i + 5] = y2;
        p[i + 6] = bon ? x3 : x1;
        p[i + 7] = bon ? y3 : y1;
        c[j] = c0;
        c[j + 1] = bon ? c1 : c3;
        c[j + 2] = c2;
        c[j + 3] = bon ? c3 : c1;
        n++;
    }

    public LotTraits trait(float x0, float y0, float x1, float y1, float largeur, int col) {
        return courbe(new float[]{x0, y0, x1, y1}, 2, false, largeur, new int[]{col, col});
    }

    /** Ligne brisée de {@code k} points (x, y), une couleur par point ; {@code fermee} : le dernier rejoint le premier. */
    public LotTraits courbe(float[] xy, int k, boolean fermee, float largeur, int[] col) {
        if (k < 2) return this;
        float[] nx = new float[k], ny = new float[k];
        for (int i = 0; i < k; i++) {
            int a = i > 0 ? i - 1 : fermee ? k - 1 : 0, b = i < k - 1 ? i + 1 : fermee ? 0 : k - 1;
            float dx = xy[2 * b] - xy[2 * a], dy = xy[2 * b + 1] - xy[2 * a + 1], l = (float) Math.sqrt(dx * dx + dy * dy);
            nx[i] = l < 1e-4f ? 0 : -dy / l;
            ny[i] = l < 1e-4f ? 0 : dx / l;
        }
        float in = Math.max(0, largeur / 2 - px / 2), out = largeur / 2 + px / 2;
        for (int i = 0; i < (fermee ? k : k - 1); i++) {
            int j = (i + 1) % k, ca = col[i], cb = col[j], za = ca & 0xFFFFFF, zb = cb & 0xFFFFFF;
            float ax = xy[2 * i], ay = xy[2 * i + 1], bx = xy[2 * j], by = xy[2 * j + 1];
            quad(ax - nx[i] * in, ay - ny[i] * in, ca, ax + nx[i] * in, ay + ny[i] * in, ca,
                bx + nx[j] * in, by + ny[j] * in, cb, bx - nx[j] * in, by - ny[j] * in, cb);
            for (int s = -1; s <= 1; s += 2)
                quad(ax + s * nx[i] * in, ay + s * ny[i] * in, ca, ax + s * nx[i] * out, ay + s * ny[i] * out, za,
                    bx + s * nx[j] * out, by + s * ny[j] * out, zb, bx + s * nx[j] * in, by + s * ny[j] * in, cb);
        }
        return this;
    }

    /** Polygone convexe plein. */
    public LotTraits polygone(float[] xy, int col) {
        int k = xy.length / 2;
        float mx = 0, my = 0;
        for (int i = 0; i < k; i++) {
            mx += xy[2 * i] / k;
            my += xy[2 * i + 1] / k;
        }
        int z = col & 0xFFFFFF;
        for (int i = 0; i < k; i++) {
            int j = (i + 1) % k;
            float ax = xy[2 * i], ay = xy[2 * i + 1], bx = xy[2 * j], by = xy[2 * j + 1];
            quad(mx, my, col, ax, ay, col, bx, by, col, bx, by, col);
            quad(ax, ay, col, ax + vers(ax, ay, mx, my, true), ay + vers(ax, ay, mx, my, false), z,
                bx + vers(bx, by, mx, my, true), by + vers(bx, by, mx, my, false), z, bx, by, col);
        }
        return this;
    }

    private float vers(float x, float y, float mx, float my, boolean enX) {
        float dx = x - mx, dy = y - my, l = (float) Math.sqrt(dx * dx + dy * dy);
        return l < 1e-4f ? 0 : (enX ? dx : dy) / l * px;
    }

    public LotTraits disque(float x, float y, float r, int col) {
        int k = Math.max(12, Math.round(r * 4));
        float[] xy = new float[2 * k];
        for (int i = 0; i < k; i++) {
            double a = 2 * Math.PI * i / k;
            xy[2 * i] = x + r * (float) Math.cos(a);
            xy[2 * i + 1] = y + r * (float) Math.sin(a);
        }
        return polygone(xy, col);
    }

    public void fermer() {
        if (n == 0) return;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < n * 8; i += 2) {
            x0 = Math.min(x0, p[i]);
            x1 = Math.max(x1, p[i]);
            y0 = Math.min(y0, p[i + 1]);
            y1 = Math.max(y1, p[i + 1]);
        }
        int bx = (int) Math.floor(x0), by = (int) Math.floor(y0);
        ScreenRectangle b = new ScreenRectangle(bx, by, (int) Math.ceil(x1) - bx, (int) Math.ceil(y1) - by).transformMaxBounds(pose);
        if (ciseau != null) b = ciseau.intersection(b);
        if (b == null) return;
        ctx.guiRenderState.addGuiElement(new Element(pose, Arrays.copyOf(p, n * 8), Arrays.copyOf(c, n * 4), ciseau, b));
        n = 0;
    }

    private record Element(Matrix3x2f pose, float[] p, int[] c, ScreenRectangle scissorArea, ScreenRectangle bounds)
            implements GuiElementRenderState {

        @Override
        public void buildVertices(VertexConsumer vc) {
            for (int i = 0; i < c.length; i++) vc.addVertexWith2DPose(pose, p[2 * i], p[2 * i + 1]).setColor(c[i]);
        }

        @Override
        public RenderPipeline pipeline() { return RenderPipelines.GUI; }

        @Override
        public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
    }
}
