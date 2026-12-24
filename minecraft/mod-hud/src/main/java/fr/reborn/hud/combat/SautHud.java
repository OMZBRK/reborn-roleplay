package fr.reborn.hud.combat;

import fr.reborn.hud.ui.DaKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Ce que le saut chargé (lot 5, étape A ; refait le 20/12) écrit à l'écran : la <b>jauge de charge</b> près du réticule,
 * là où l'on regarde, la même en 1re et en 3e personne, et la raison d'un refus. C'est tout : depuis le 20/12 (« juste avoir
 * le chargement c'est bien »), plus de trajectoire, de cercle d'arrivée ni de texte de portée.
 *
 * <p><b>Jauge</b> (6e tour du 10/11) : en pixels d'interface entiers, sans fond ni plaque ; remplie du violet chakra
 * ({@link SautApercu#VIOLET}, plus pâle sous le seuil), la piste vide en violet très transparent (pas un gris
 * de plaque), un liseré sombre d'un pixel à faible opacité pour la tenir sur un ciel clair, un repère crème au seuil pris
 * dans l'épaisseur, une crête claire au bout du plein. Jauge <b>verticale fine juste à droite du réticule</b>
 * ({@value #A_L} × {@value #A_H} px, à {@value #A_DX} px du centre), remplie du bas : choisie par le propriétaire le 10/11
 * (« a c'est mieux ») contre un croissant et une règle horizontale, retirés. Elle apparaît en 0,1 s au début de la charge,
 * s'efface en 0,15 s à la relâche.
 *
 * <p>Quand la réserve ne paie pas toute la charge, la jauge cesse de monter à la part payable et sa crête passe au
 * vermillon : on voit que tenir plus ne sert à rien, sans texte.
 *
 * <p>La ligne de texte, au-dessus de la barre d'action, centrée, seulement pour un refus, en vermillon (1,6 s : « Pas assez
 * de chakra », « Étourdi »…).
 */
public final class SautHud {

    private static final int AU_DESSUS = 36;
    private static final int VERM = 0xFFE0563C;
    private static final long GO_MS = 450L, REFUS_MS = 1600L;
    /* jauge : plein (violet chakra), crête, piste vide, liseré sombre, repère du seuil */
    private static final int PLEIN = SautApercu.VIOLET, CRETE = 0xD9CCFA, PISTE = SautApercu.VIOLET, LISERE = 0x0E0A18, REPERE = 0xF4E8D2;
    private static final float PISTE_A = 0.22f, LISERE_A = 0.26f, SOUS_SEUIL_A = 0.55f;
    /* jauge verticale (px d'interface) : largeur, hauteur, écart au centre du réticule */
    private static final int A_L = 3, A_H = 24, A_DX = 10;

    private static float alpha;
    /* part payable figée à la dernière image de charge : pendant l'effacement, le chakra déjà débité ne compte plus */
    private static float payFige = 1f;
    private static long dernierRendu;
    /* texte mis en cache : aucune chaîne ni aucun Component créés par image (seulement quand le texte change) */
    private static String txtCache;
    private static net.minecraft.network.chat.Component compCache;
    /** Banc : horloge figée, pas de fondu d'apparition. */
    public static boolean banc;

    private SautHud() {}

    /** Le geste occupe la place du filet de sprint (lu par {@code AllureHud}) : la ligne de texte s'y écrit. */
    public static boolean occupe() {
        ChakraJump j = ChakraJump.INSTANCE;
        long now = ChakraJump.horloge.getAsLong();
        return j.phase() == ChakraJump.Phase.CHARGE || j.phase() == ChakraJump.Phase.ATTENTE
            || (j.goMs() >= 0 && now - j.goMs() < GO_MS) || (j.refusMs() >= 0 && now - j.refusMs() < REFUS_MS);
    }

    /** La ligne au-dessus de la barre est prise par un refus ({@code armes/ArmesHud} écrit au même endroit). */
    public static boolean refusVisible() {
        ChakraJump j = ChakraJump.INSTANCE;
        return j.phase() == ChakraJump.Phase.REPOS && j.refusMs() >= 0 && ChakraJump.horloge.getAsLong() - j.refusMs() < REFUS_MS;
    }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
        barre(g, mc);

        ChakraJump j = ChakraJump.INSTANCE;
        long now = ChakraJump.horloge.getAsLong();
        long reel = System.currentTimeMillis();
        float dt = dernierRendu == 0 ? 0.05f : Math.min(0.1f, Math.max(0f, (reel - dernierRendu) / 1000f));
        dernierRendu = reel;

        boolean charge = j.phase() == ChakraJump.Phase.CHARGE, attente = j.phase() == ChakraJump.Phase.ATTENTE;
        boolean go = !charge && !attente && j.goMs() >= 0 && now - j.goMs() < GO_MS;
        boolean refus = !charge && !attente && j.refusMs() >= 0 && now - j.refusMs() < REFUS_MS;
        boolean voulu = charge || attente || go || refus;
        // banc (horloge figée) : apparition franche
        if (banc && voulu) alpha = 1f;
        alpha = voulu ? Math.min(1f, alpha + dt * 8f) : Math.max(0f, alpha - dt * 3f);
        if (alpha <= 0.01f) return;
        float a = alpha;
        if (go) a *= 1f - Math.max(0f, (now - j.goMs() - 200f) / (GO_MS - 200f));
        if (refus) a *= Math.min(1f, (REFUS_MS - (now - j.refusMs())) / 300f);
        if (a <= 0.01f) return;

        if (!refus) return;
        String r = j.refusTexte();
        if (r == null || r.isEmpty()) return;
        if (!r.equals(txtCache)) { txtCache = r; compCache = DaKit.inter(r); }
        int gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
        DaKit.inter7o(g, mc.font, compCache, gw / 2f, gh - AU_DESSUS, DaKit.alpha(VERM, a), 1);
    }

    /**
     * Part de charge que la réserve paie (1 = toute), d'après les vitals ; le serveur garde toujours un fond de réserve
     * ({@link SautChargeLoi#dispoPct}) : le mod, qui ne connaît que la part, le retire comme pour une réserve de 100.
     */
    private static float payable(ChakraJump j) {
        float ck = fr.reborn.hud.runtime.VitalsMode.chakraPart();
        if (ck < 0) return 1f;
        return (float) SautChargeLoi.chargePayable(Math.max(0, ck * 100.0 - 0.02), j.regles());
    }

    /* ================================================================ barre de charge */

    /**
     * La barre de charge autour du réticule (1re et 3e personne), en pixels d'interface entiers : on dessine en pixels écran
     * ({@link DaKit#debutPx}), une unité = {@code echelleGui} pixels, à partir du centre du réticule.
     */
    private static void barre(GuiGraphicsExtractor g, Minecraft mc) {
        SautApercu.maj();
        float a = SautApercu.barre();
        if (a <= 0.01f) return;
        ChakraJump j = ChakraJump.INSTANCE;
        float c = Math.max(0f, Math.min(1f, SautApercu.chargeBarre())), seuil = (float) j.regles().seuil();
        // la réserve ne paie pas plus : la jauge s'arrête là, crête vermillon
        if (j.phase() == ChakraJump.Phase.CHARGE) payFige = payable(j);
        float pay = payFige;
        boolean bornee = c > pay + 1e-4f && pay + 1e-5f >= seuil;
        if (bornee) c = pay;
        int u = DaKit.echelleGui();
        int cx = mc.getWindow().getGuiScaledWidth() / 2 * u, cy = mc.getWindow().getGuiScaledHeight() / 2 * u;
        int plein = DaKit.argb(PLEIN, (c + 1e-5f >= seuil ? 1f : SOUS_SEUIL_A) * a),
            crete = bornee ? DaKit.argb(VERM & 0xFFFFFF, a) : DaKit.argb(CRETE, a),
            piste = DaKit.argb(PISTE, PISTE_A * a), lisere = DaKit.argb(LISERE, LISERE_A * a), repere = DaKit.argb(REPERE, 0.95f * a);
        DaKit.debutPx(g);
        jauge(g, cx, cy, u, c, seuil, plein, crete, piste, lisere, repere);
        DaKit.finPx(g);
    }

    /** Jauge verticale à droite du réticule, remplie du bas ; repère du seuil en travers, dans l'épaisseur. */
    private static void jauge(GuiGraphicsExtractor g, int cx, int cy, int u, float c, float seuil,
                              int plein, int crete, int piste, int lisere, int repere) {
        int x0 = cx + A_DX * u, x1 = x0 + A_L * u, y1 = cy + A_H / 2 * u, y0 = y1 - A_H * u;
        int n = Math.round(A_H * c), yc = y1 - n * u, ys = y1 - Math.round(A_H * seuil) * u;
        g.fill(x0 - u, y0 - u, x1 + u, y0, lisere);
        g.fill(x0 - u, y1, x1 + u, y1 + u, lisere);
        g.fill(x0 - u, y0, x0, y1, lisere);
        g.fill(x1, y0, x1 + u, y1, lisere);
        if (yc > y0) g.fill(x0, y0, x1, yc, piste);
        if (n > 0) {
            g.fill(x0, yc + u, x1, y1, plein);
            g.fill(x0, yc, x1, yc + u, crete);
        }
        g.fill(x0, ys, x1, ys + u, repere);
    }
}
