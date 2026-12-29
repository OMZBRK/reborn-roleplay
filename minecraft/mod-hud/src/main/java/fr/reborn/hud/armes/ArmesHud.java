package fr.reborn.hud.armes;

import fr.reborn.hud.allure.Allure;
import fr.reborn.hud.combat.BrushRing;
import fr.reborn.hud.combat.CombatHud;
import fr.reborn.hud.element.HudElement;
import fr.reborn.hud.keybind.TouchesArmes;
import fr.reborn.hud.runtime.HudTransform;
import fr.reborn.hud.technique.Emplacements;
import fr.reborn.hud.technique.TechniqueIcone;
import fr.reborn.hud.technique.TechniquesClient;
import fr.reborn.hud.ui.DaKit;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ce que le mode combat montre, dans le style du reste (23/12) : petit, sans plaque, sans kanji. Il remplace tout le HUD de
 * Reborn Combat (sa jauge d'énergie, ses gros carrés de recharge, ses signes, ses textes en capitales).
 *
 * <ul>
 *   <li>{@link #barre} : les techniques, à la place de la barre d'objets et à ses dimensions (élément « Barre d'objets » de
 *       l'éditeur : position, taille, masquage). Icônes de 16 px, voile et secondes de recharge ; une case vide n'est qu'un
 *       point. Emplacements imposés par le serveur ({@link BarreImposee}) : huit cases, et celle d'un autre style pâle.</li>
 *   <li>{@link #anneau} : une seule jauge sur l'ensō du viseur. La garde tant qu'elle est levée ou brisée : acier, or
 *       pendant la fenêtre de parade, vermillon quand elle cède. Sinon l'endurance, en or, dès que les coups ou le sprint en
 *       ont pris : vermillon et battante quand on est essoufflé. Sinon la garde qui se recharge, pâle.</li>
 *   <li>{@link #render} : un mot sous le viseur (Étourdi, Parade…) et une ligne au-dessus de la barre (style pris, technique
 *       lancée, « Pas assez de chakra »).</li>
 * </ul>
 * Le chakra reste dans les vitals ; le coup lourd, le Black Flash et le double saut rechargent dans
 * la rangée d'icônes de {@code combat/CooldownHud}.
 */
public final class ArmesHud {

    private static final int ACIER = 0xFF9FC3E6, OR = DaKit.OR_CLAIR, VERM = 0xFFE0563C, LAQUE = 0xFFA0182B,
        IVOIRE = 0xFFF5E9D0, ENCRE = 0xFF140A06;
    private static final int RAYON = 9, SOUS_VISEUR = 19, AU_DESSUS = 36;
    private static final int CASES = 9, PAS = 20, COTE = 16;
    private static final long STYLE_MS = 1600L, TECHNIQUE_MS = 1400L, REFUS_MS = 1600L, RETOUR_MS = 700L,
        ECLAT_MS = 300L, REFUSEE_MS = 350L, FONDU_MS = 300L;

    /* barre : relue une fois par tick */
    private static final String[] IDS = new String[CASES];
    private static final Object[] TECHNIQUES = new Object[CASES];
    private static final boolean[] PAYABLE = new boolean[CASES];
    private static final long[][] RECHARGE = new long[CASES][];
    private static final long[] LANCEE = new long[CASES], REFUSEE = new long[CASES];
    private static final Component[] TOUCHE = new Component[CASES];
    private static final Object[] TOUCHE_DE = new Object[CASES];
    /** Technique posée que le style pris ne lance pas : pâle, à sa place. */
    private static final Emplacements.Case[] PALE = new Emplacements.Case[CASES];
    private static int nombre = CASES;
    private static boolean barrePrete;
    /** Dernier appui sur une case pâle, et ce qu'on en dit. */
    private static Component manque;
    private static String manqueId;
    private static long manqueMs;

    /* anneau du viseur : valeurs lissées entre deux images, et ce qu'il montre (garde ou endurance) */
    private static float alpha, tenue = 1f, trace = 1f;
    private static boolean montreGarde = true;
    private static long derniere;

    private static final Map<String, Component> TEXTES = new HashMap<>();
    private static final Component ETOURDI = DaKit.inter("Étourdi"), BRISEE = DaKit.inter("Garde brisée"),
        PARADE = DaKit.inter("Parade"), PARE = DaKit.inter("Paré"), BLOQUE = DaKit.inter("Bloqué"),
        PERCEE = DaKit.inter("Garde percée"), ESSOUFFLE = DaKit.inter("Essoufflé"), CHAKRA = DaKit.inter("Pas assez de chakra"), RANGE = DaKit.inter("Style rangé");

    private ArmesHud() {}

    static void init() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,
            Identifier.fromNamespaceAndPath("reborn-hud", "armes"), (g, dt) -> render(g));
        // Le serveur recopie le chakra dans le niveau d'expérience : ce nombre vert répète la jauge des vitals, juste
        // au-dessus de la barre de techniques. Là où le combat d'armes tourne, une seule jauge.
        HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, orig -> (g, dt) -> {
            if (!ArmesLien.present() || !HudTransform.isVisible(HudElement.VITALS)) orig.extractRenderState(g, dt);
        });
    }

    /* ================================================================ relevé (une fois par tick) */

    static void releve(int style) {
        String[] b = ArmesLien.barre(style);
        barrePrete = b != null;
        if (b == null) return;
        KeyMapping[] touches = Minecraft.getInstance().options.keyHotbarSlots;
        Map<String, long[]> recharges = ArmesLien.recharges();
        Map<String, Long> lancees = ArmesLien.lancees(), refusees = ArmesLien.refusees();
        List<Emplacements.Case> cases = BarreImposee.prise(style, b) ? TechniquesClient.cases() : null;
        nombre = cases == null ? CASES : cases.size();
        for (int i = 0; i < CASES; i++) {
            String id = i < b.length ? b[i] : null;
            PALE[i] = id != null || i >= nombre || cases == null || cases.get(i).vide() ? null : cases.get(i);
            IDS[i] = id;
            TECHNIQUES[i] = ArmesLien.technique(style, id);
            PAYABLE[i] = id == null || ArmesLien.chakraSuffit(id);
            RECHARGE[i] = id == null ? null : recharges.get(id);
            LANCEE[i] = id == null ? 0L : lancees.getOrDefault(id, 0L);
            REFUSEE[i] = id == null ? 0L : refusees.getOrDefault(id, 0L);
            Object k = KeyMappingHelper.getBoundKeyOf(touches[i]);
            if (k != TOUCHE_DE[i]) {
                TOUCHE_DE[i] = k;
                TOUCHE[i] = DaKit.inter(TouchesArmes.chiffre(i));
            }
        }
    }

    static void ranger() {
        barrePrete = false;
        alpha = 0f;
        tenue = trace = 1f;
        montreGarde = true;
        manqueMs = 0L;
        for (int i = 0; i < CASES; i++) { IDS[i] = null; TECHNIQUES[i] = null; RECHARGE[i] = null; PALE[i] = null; }
    }

    private static boolean cache(Minecraft mc) {
        return mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null || ArmesRegles.vueBloquee();
    }

    /* ================================================================ barre de techniques */

    /** À la place de la barre du mod, qui a déjà vérifié qu'un style est pris et que ses techniques sont connues. */
    public static void barre(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (!barrePrete || mc.player == null || mc.gui.hud.isHidden() || ArmesRegles.vueBloquee() || ArmesRegles.roueOuverte()
            || !HudTransform.isVisible(HudElement.HOTBAR)) return;
        long now = System.currentTimeMillis();
        int x0 = g.guiWidth() / 2 - (nombre * PAS - PAS + COTE) / 2, y = g.guiHeight() - 19;
        // un geste suspendu (concentration, mudras…) pâlit la barre : ses touches ne répondent pas
        float a = ArmesRegles.gestesBloques() ? 0.4f : 1f;
        HudTransform.apply(g, HudElement.HOTBAR);
        for (int i = 0; i < nombre; i++) uneCase(g, mc.font, i, x0 + i * PAS, y, a, now);
        HudTransform.revert(g);
    }

    private static void uneCase(GuiGraphicsExtractor g, Font f, int i, int x, int y, float a, long now) {
        if (PALE[i] != null) {
            Emplacements.Case c = PALE[i];
            TechniqueIcone.dessiner(g, f, c.id(), TechniquesClient.nom(c), x, y, COTE, DaKit.alpha(0xFF9A9290, 0.45f * a));
            touche(g, f, i, x, y, 0.5f * a);
            long depuis = now - manqueMs;
            if (c.id().equals(manqueId) && depuis < REFUSEE_MS) {
                cadre(g, x - 1, y - 1, COTE + 2, DaKit.alpha(IVOIRE, 0.6f * a * (1f - depuis / (float) REFUSEE_MS)));
            }
            return;
        }
        if (TECHNIQUES[i] == null) {
            g.fill(x + 7, y + 7, x + 9, y + 9, DaKit.alpha(ENCRE, 0.35f * a));
            g.fill(x + 7, y + 7, x + 8, y + 8, DaKit.alpha(IVOIRE, 0.35f * a));
            return;
        }
        long[] r = RECHARGE[i];
        long reste = r == null ? 0L : Math.max(0L, r[0] - now);
        boolean prete = reste == 0L && PAYABLE[i];
        cadre(g, x - 1, y - 1, COTE + 2, DaKit.alpha(ENCRE, 0.55f * a));
        ArmesLien.dessiner(g, f, TECHNIQUES[i], x, y, COTE, prete ? a : 0.55f * a);
        if (reste > 0L) {
            int h = Math.max(1, Math.min(COTE, Math.round(COTE * (reste / (float) Math.max(1L, r[1])))));
            g.fill(x, y + COTE - h, x + COTE, y + COTE, DaKit.alpha(ENCRE, 0.6f * a));
            DaKit.inter7o(g, f, secondes(reste), x + COTE / 2f, y + COTE / 2f, DaKit.alpha(DaKit.CREME, a), 1);
        } else if (!PAYABLE[i]) {
            g.fill(x, y, x + COTE, y + COTE, DaKit.alpha(ENCRE, 0.55f * a));
        }
        long lancee = now - LANCEE[i], refusee = now - REFUSEE[i];
        if (refusee < REFUSEE_MS) cadre(g, x - 1, y - 1, COTE + 2, DaKit.alpha(VERM, a * (1f - refusee / (float) REFUSEE_MS)));
        else if (lancee < ECLAT_MS) cadre(g, x - 1, y - 1, COTE + 2, DaKit.alpha(IVOIRE, a * (1f - lancee / (float) ECLAT_MS)));
        if (reste == 0L) touche(g, f, i, x, y, (prete ? 0.9f : 0.5f) * a);
    }

    private static void touche(GuiGraphicsExtractor g, Font f, int i, int x, int y, float a) {
        if (TOUCHE[i] != null) DaKit.inter7o(g, f, TOUCHE[i], x + COTE - 0.5f, y + COTE - 2.5f, DaKit.alpha(DaKit.CREME, a), 2);
    }

    private static void cadre(GuiGraphicsExtractor g, int x, int y, int c, int col) {
        g.fill(x, y, x + c, y + 1, col);
        g.fill(x, y + c - 1, x + c, y + c, col);
        g.fill(x, y + 1, x + 1, y + c - 1, col);
        g.fill(x + c - 1, y + 1, x + c, y + c - 1, col);
    }

    /* ================================================================ garde ou endurance, sur l'ensō du viseur */

    /** L'endurance vue du joueur : celle des coups et celle du sprint, la plus basse des deux tant que le sprint se montre. */
    private static float endurance(long now) {
        float coups = ArmesLien.endurance();
        return Allure.INSTANCE.aMontrer(now) ? Math.min(coups, Allure.INSTANCE.endurance()) : coups;
    }

    private static boolean essouffle() { return ArmesLien.essouffle() || Allure.INSTANCE.essouffle(); }

    /** Appelée par {@link CombatHud} à la place de son anneau quand un style est pris. */
    public static void anneau(GuiGraphicsExtractor g, int cx, int cy, long now) {
        if (ArmesRegles.vueBloquee()) return;
        float dt = derniere == 0L ? 0.016f : Math.min(0.1f, (now - derniere) / 1000f);
        derniere = now;
        boolean enGarde = ArmesLien.enGarde(), brisee = ArmesLien.gardeBrisee();
        float garde = ArmesLien.tenue(), souffle = endurance(now);
        boolean aBout = essouffle(), effort = aBout || souffle < 0.995f, voulu = enGarde || brisee || effort || garde < 0.995f;
        boolean laGarde = voulu ? enGarde || brisee || !effort : montreGarde;   // rien à montrer : ce qui s'efface ne change pas
        float t = laGarde ? garde : souffle;
        if (laGarde != montreGarde) {
            montreGarde = laGarde;
            tenue = trace = t;
        }
        tenue += (t - tenue) * Math.min(1f, dt * 18f);
        trace = t >= trace ? t : Math.max(t, trace - dt * 0.35f);
        alpha = Math.max(0f, Math.min(1f, alpha + (voulu ? dt * 8f : -dt * 2.5f)));
        long depuis = now - ArmesLien.retourMs();
        if (ArmesLien.retour() == 1 && ArmesLien.retourMs() > 0L && depuis < 420L) {
            CombatHud.onde(g, cx, cy, RAYON + 3, depuis / 420f, IVOIRE);
        }
        if (alpha <= 0.01f) return;
        int col;
        float a;
        if (laGarde) {
            long[] recharge = ArmesLien.rechargeGeste(1);
            boolean prete = enGarde || recharge == null || recharge[0] <= now;
            col = brisee ? VERM : ArmesLien.fenetreParade() ? OR : t < 0.25f ? melange(ACIER, VERM, 1f - t * 4f) : ACIER;
            a = alpha * (enGarde || brisee ? 0.85f : prete ? 0.5f : 0.28f);
        } else {
            col = aBout ? VERM : t < 0.25f ? melange(DaKit.OR, VERM, 1f - t * 4f) : DaKit.OR;
            a = alpha * (aBout ? 0.6f + 0.2f * (float) Math.sin(now / 160.0) : 0.65f);
        }
        BrushRing.enso(g, cx, cy, RAYON, tenue, trace, DaKit.alpha(col, a), DaKit.alpha(LAQUE, a * 0.85f), DaKit.alpha(IVOIRE, a * 0.16f));
    }

    /* ================================================================ mots */

    private static void render(GuiGraphicsExtractor g) {
        if (!ArmesLien.present()) return;
        Minecraft mc = Minecraft.getInstance();
        if (cache(mc)) return;
        long now = System.currentTimeMillis();
        float cx = g.guiWidth() / 2f;
        if (ArmesLien.actif()) {
            Component mot = null;
            int col = DaKit.CREME;
            float a = 0.9f;
            if (ArmesLien.gardeBrisee()) { mot = BRISEE; col = VERM; }
            else if (ArmesLien.etourdi()) mot = ETOURDI;
            else {
                long depuis = now - ArmesLien.retourMs();
                if (ArmesLien.retourMs() > 0L && depuis < RETOUR_MS) {
                    a *= Math.min(1f, (RETOUR_MS - depuis) / (float) FONDU_MS);
                    switch (ArmesLien.retour()) {
                        case 1 -> { mot = PARADE; col = OR; }
                        case 2 -> { mot = PARE; col = VERM; }
                        case 5 -> { mot = BLOQUE; col = DaKit.DOUX; }
                        case 6 -> { mot = PERCEE; col = OR; }
                        default -> { }
                    }
                }
            }
            if (mot == null && essouffle()) { mot = ESSOUFFLE; col = VERM; a = 0.9f; }
            if (mot != null) DaKit.inter7o(g, mc.font, mot, cx, g.guiHeight() / 2f + SOUS_VISEUR, DaKit.alpha(col, a), 1);
        }
        if (!fr.reborn.hud.combat.SautHud.refusVisible()) ligne(g, mc.font, cx, g.guiHeight() - AU_DESSUS, now);
    }

    /** Appui sur une case pâle : une phrase, que les appuis suivants ne relancent pas tant qu'elle se lit. */
    static void pasPrete(Emplacements.Case c) {
        long now = System.currentTimeMillis();
        if (c.id().equals(manqueId) && now - manqueMs < REFUS_MS) return;
        int s = c.perdu() ? 0 : BarreImposee.styleRequis(c.id());
        manque = texte(c.perdu() ? "Technique perdue : remplace-la dans ta fiche."
            : s == 0 ? "Cette technique ne part pas ici." : "Il te faut le style " + ArmesLien.nomStyle(s) + ".");
        manqueId = c.id();
        manqueMs = now;
    }

    /** Une seule ligne au-dessus de la barre : le refus d'abord, puis la technique lancée, puis le style pris ou rangé. */
    private static void ligne(GuiGraphicsExtractor g, Font f, float cx, float y, long now) {
        long refus = now - ArmesLien.refusChakraMs(), technique = now - ArmesLien.derniereTechniqueMs(),
            style = now - ArmesLien.changementMs();
        Component t;
        int col = DaKit.CREME;
        long reste;
        if (ArmesLien.actif() && refus < REFUS_MS) {
            t = CHAKRA;
            col = VERM;
            reste = REFUS_MS - refus;
        } else if (ArmesLien.actif() && now - manqueMs < REFUS_MS) {
            t = manque;
            reste = REFUS_MS - (now - manqueMs);
        } else if (ArmesLien.actif() && technique < TECHNIQUE_MS && ArmesLien.derniereTechnique() != null) {
            t = texte(ArmesLien.derniereTechnique());
            reste = TECHNIQUE_MS - technique;
        } else if (style < STYLE_MS) {
            t = ArmesLien.style() == 0 ? RANGE : texte(ArmesLien.nomStyle(ArmesLien.style()));
            col = ArmesLien.style() == 0 ? DaKit.DOUX : DaKit.CREME;
            reste = STYLE_MS - style;
        } else {
            return;
        }
        DaKit.inter7o(g, f, t, cx, y, DaKit.alpha(col, 0.95f * Math.min(1f, reste / (float) FONDU_MS)), 1);
    }

    /* ================================================================ outils */

    private static Component texte(String s) { return TEXTES.computeIfAbsent(s, DaKit::inter); }

    /** Dixièmes sous 10 s, secondes entières au-delà ; composés une fois par valeur. */
    private static Component secondes(long ms) {
        return texte(ms >= 10_000L ? Long.toString((ms + 999L) / 1000L) : String.format(Locale.ROOT, "%.1f", ms / 1000f));
    }

    private static int melange(int a, int b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k),
            v = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k),
            l = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
        return 0xFF000000 | r << 16 | v << 8 | l;
    }
}
