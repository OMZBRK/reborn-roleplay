package fr.reborn.hud.technique;

import fr.reborn.hud.ui.DaKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * L'image d'une technique, prise dans le mod du combat ({@code <id>_p.png}, 64 px) sans rien lire dans son code. Une
 * technique livrée sans image montre deux lettres.
 */
public final class TechniqueIcone {

    private static final int TEX = 64;

    private static final Map<String, Identifier> IMAGES = new HashMap<>();
    private static final Map<String, Component> LETTRES = new HashMap<>();
    /** Valeur de {@link #IMAGES} pour « cherchée, absente ». */
    private static final Identifier AUCUNE = Identifier.fromNamespaceAndPath("reborn", "aucune");

    private TechniqueIcone() {}

    static void oublier() {
        IMAGES.clear();
        LETTRES.clear();
    }

    public static boolean existe(String id) { return image(id) != AUCUNE; }

    private static Identifier image(String id) {
        return IMAGES.computeIfAbsent(id, i -> {
            Identifier t = Identifier.fromNamespaceAndPath("reborn-combat", "textures/gui/technique/" + i + "_p.png");
            return Minecraft.getInstance().getResourceManager().getResource(t).isPresent() ? t : AUCUNE;
        });
    }

    /** {@code teinte} : couleur ARGB multipliée (blanc = telle quelle). */
    public static void dessiner(GuiGraphicsExtractor g, Font f, String id, String nom, int x, int y, int cote, int teinte) {
        Identifier t = image(id);
        if (t != AUCUNE) {
            g.blit(RenderPipelines.GUI_TEXTURED, t, x, y, 0f, 0f, cote, cote, TEX, TEX, TEX, TEX, teinte);
            return;
        }
        float a = (teinte >>> 24) / 255f, lum = (teinte >> 8 & 255) / 255f;
        g.fill(x, y, x + cote, y + cote, DaKit.alpha(0xFF1C1014, a));
        Component c = LETTRES.computeIfAbsent(nom == null ? id : nom, n -> DaKit.interGras(Emplacements.initiales(n)));
        int col = DaKit.alpha(DaKit.OR_MOYEN, a * lum);
        if (cote >= 24) DaKit.inter9(g, f, c, x + cote / 2f, y + cote / 2f, col, 1);
        else DaKit.inter7(g, f, c, x + cote / 2f, y + cote / 2f, col, 1);
    }
}
