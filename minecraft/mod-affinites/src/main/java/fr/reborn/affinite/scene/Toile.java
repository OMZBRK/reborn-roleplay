package fr.reborn.affinite.scene;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.text.Normalizer;
import java.util.Locale;

/**
 * La surface de dessin : un pixel de la toile vaut toujours le même nombre entier de pixels d'écran (2 de 720p à 1080p),
 * quelle que soit l'échelle d'interface du joueur. De 360 à 540 pixels de haut.
 */
final class Toile {

    static final int OR = 0xFFD9A95E, OR_CLAIR = 0xFFF2D59A, CREME = 0xFFF5E9D0, GRIS = 0xFFB9A79A, NOIR = 0xFF0A0608,
        ENCRE = 0xFF1A1214, SANG = 0xFF8E1628, ROUGE = 0xFFD2664E;

    private static final boolean POLICES = FabricLoader.getInstance().isModLoaded("reborn-hud");
    private static final Style INTER = police("inter"), GRAS = police("inter_bold"), ARCADE = police("arcadepix");

    private GuiGraphicsExtractor ctx;
    private Font font;
    private float k = 1, gui = 1;
    int w, h;

    /** Les polices de reborn-hud s'il est là, celle du jeu sinon. */
    private static Style police(String nom) {
        return POLICES ? Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("reborn", nom))) : Style.EMPTY;
    }

    static Identifier tex(String nom) { return Identifier.fromNamespaceAndPath("reborn-affinites", "textures/" + nom + ".png"); }

    void mesurer() {
        var f = Minecraft.getInstance().getWindow();
        gui = f.getGuiScale();
        float v = f.getHeight() / 540f;
        k = Math.max(1, Math.round(v + 0.2f));
        w = Math.round(f.getWidth() / k);
        h = Math.round(f.getHeight() / k);
    }

    void debut(GuiGraphicsExtractor c, Font f) {
        ctx = c;
        font = f;
        mesurer();
        c.pose().pushMatrix();
        c.pose().scale(k / gui, k / gui);
    }

    void fin() { ctx.pose().popMatrix(); }

    /** Le même texte, coupé proprement s'il dépasse. */
    String tenir(String s, float taille, boolean gras, float max) {
        if (largeur(s, taille, gras) <= max) return s;
        int n = s.length();
        while (n > 1 && largeur(s.substring(0, n).strip() + "…", taille, gras) > max) n--;
        return s.substring(0, n).strip() + "…";
    }

    GuiGraphicsExtractor ctx() { return ctx; }

    /** De l'interface du jeu à la toile. */
    double depuis(double gui) { return gui * this.gui / k; }

    /* ---------------------------------------------------------------- images */

    void image(Identifier id, float x, float y, float u, float v, int l, int ht, int tl, int th, int teinte) {
        if (l <= 0 || ht <= 0 || teinte >>> 24 == 0) return;
        ctx.pose().pushMatrix();
        ctx.pose().translate(Math.round(x), Math.round(y));
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, l, ht, tl, th, teinte);
        ctx.pose().popMatrix();
    }

    void etire(Identifier id, float x, float y, float l, float ht, int tl, int th, int teinte) {
        if (teinte >>> 24 == 0) return;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y);
        ctx.pose().scale(l / tl, ht / th);
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, tl, th, tl, th, teinte);
        ctx.pose().popMatrix();
    }

    void rect(float x0, float y0, float x1, float y1, int c) { ctx.fill(Math.round(x0), Math.round(y0), Math.round(x1), Math.round(y1), c); }

    void degrade(float x0, float y0, float x1, float y1, int haut, int bas) {
        ctx.fillGradient(Math.round(x0), Math.round(y0), Math.round(x1), Math.round(y1), haut, bas);
    }

    /* ---------------------------------------------------------------- textes */

    private float ecrire(Component c, float x, float y, float s, int col, float ancre) {
        float l = font.width(c) * s;
        if (col >>> 24 < 5) return l;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x - l * ancre, y);
        ctx.pose().scale(s, s);
        ctx.text(font, c, 0, 0, col, false);
        ctx.pose().popMatrix();
        return l;
    }

    private static Component mots(String s, boolean gras) { return Component.literal(s).setStyle(gras ? GRAS : INTER); }

    /** {@code ancre} : 0 à gauche, 0,5 au milieu, 1 à droite. */
    float texte(String s, float x, float y, float taille, int col, boolean gras, float ancre) { return ecrire(mots(s, gras), x, y, taille / 9f, col, ancre); }

    /** Lisible sur le jeu : une ombre portée d'un pixel. */
    float pose(String s, float x, float y, float taille, int col, boolean gras, float ancre) {
        texte(s, x + 1, y + 1, taille, alpha(NOIR, (col >>> 24) / 255f * 0.85f), gras, ancre);
        return texte(s, x, y, taille, col, gras, ancre);
    }

    float largeur(String s, float taille, boolean gras) { return font.width(mots(s, gras)) * taille / 9f; }

    /** Grand titre : ArcadePix, capitales sans accents. */
    void titre(String s, float x, float y, float s0, int col) {
        Component c = Component.literal(POLICES ? Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT) : s).setStyle(ARCADE);
        ecrire(c, x + s0, y + s0, s0, alpha(NOIR, (col >>> 24) / 255f), 0.5f);
        ecrire(c, x, y, s0, col, 0.5f);
    }

    /* ---------------------------------------------------------------- couleurs et courbes */

    static int alpha(int c, float a) { return c & 0xFFFFFF | Math.round(Math.clamp(a, 0, 1) * (c >>> 24 == 0 ? 255 : c >>> 24)) << 24; }

    static int melange(int a, int b, float t) {
        t = Math.clamp(t, 0, 1);
        int r = 0;
        for (int s = 24; s >= 0; s -= 8) {
            int x = a >>> s & 255, y = b >>> s & 255;
            r |= Math.round(x + (y - x) * t) << s;
        }
        return r;
    }

    static float doux(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static float part(long t, long de, long a) { return Math.clamp((t - de) / (float) (a - de), 0, 1); }
}
