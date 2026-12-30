package fr.reborn.hud.menu.cosmetic;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.cosmetic.AncrageReel;
import fr.reborn.hud.cosmetic.CosmeticFeatureRenderer;
import fr.reborn.hud.cosmetic.CosmeticPresets;
import fr.reborn.hud.cosmetic.CosmeticTransform;
import fr.reborn.hud.cosmetic.CosmeticTransform.Anchor;
import fr.reborn.hud.cosmetic.PlacementCalcul;
import fr.reborn.hud.cosmetic.PlacementCalcul.Forme;
import fr.reborn.hud.cosmetic.PlacementDebug;
import fr.reborn.hud.cosmetic.PlacementHistorique;
import fr.reborn.hud.cosmetic.PlacementsPrets;
import fr.reborn.hud.cosmetic.PlacementsServeur;
import fr.reborn.hud.cosmetic.RepositionMode;
import fr.reborn.hud.cosmetic.RepositionMode.Allure;
import fr.reborn.hud.keybind.Entrees;
import fr.reborn.hud.keybind.SaisieLibre;
import fr.reborn.hud.menu.RebornSounds;
import fr.reborn.hud.menu.cosmetic.Gizmo.Outil;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.InventoryPayload;
import fr.reborn.hud.menu.inventory.SlotItem;
import fr.reborn.hud.notif.NotifHud;
import fr.reborn.hud.ui.DaKit;
import fr.reborn.hud.ui.LotGui;
import fr.reborn.hud.ui.LotTraits;
import fr.reborn.hud.ui.MenuScale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * <b>Placement des objets portés</b> (sacoche › clic sur un objet porté › « Repositionner »). Le personnage reste dans le
 * vrai monde ; le panneau de gauche règle l'objet choisi, les poignées ({@link Gizmo}) le déplacent, le tournent ou
 * changent sa taille là où il est dessiné, et on peut l'attraper directement.
 *
 * <p>On modifie l'instance que le rendu utilise ({@link CosmeticFeatureRenderer#live}) : tout se voit aussitôt, pour soi
 * seul. « Enregistrer » garde ({@link CosmeticPresets}) et envoie au serveur ({@code cos:tf}) ; Échap, ou une fermeture
 * forcée, remet tous les objets comme à l'ouverture.
 */
public class RepositionScreen extends Screen implements SaisieLibre, MenuScale.Compact {

    private static final int PX = 8, PW = 182, M = 10, L = PW - 2 * M, RW = 41;
    private static final String[][] LIGNES = {{"Droite", "Haut", "Avant"}, {"Angle X", "Angle Y", "Angle Z"}, {"Taille"}};
    private static final Object[][] VUES = {{"Face", 0f}, {"Dos", 180f}, {"Gauche", -90f}, {"Droite", 90f}};
    private static final Map<Anchor, String> OS = Map.of(Anchor.HEAD, "Tête", Anchor.NECK, "Cou", Anchor.TORSO, "Torse",
        Anchor.PELVIS, "Bassin", Anchor.RIGHT_ARM, "Bras droit", Anchor.LEFT_ARM, "Bras gauche",
        Anchor.RIGHT_HAND, "Main droite", Anchor.LEFT_HAND, "Main gauche");
    private static final float TAILLE_BAS = 25, TAILLE_HAUT = 250;

    /** Un objet porté. {@code t} : l'instance du rendu ; {@code avant} : comme à l'ouverture. */
    private record Objet(CosmeticSlot slot, SlotItem item, String id, String nom, CosmeticTransform t, CosmeticTransform avant) {
        boolean change() { return !t.serialize().equals(avant.serialize()); }

        /** L'armure épouse le corps : elle n'a pas de placement. */
        boolean fixe() { return slot != null && slot.name().equals("ARMURE"); }

        String cleServeur() { return CosmeticFeatureRenderer.cleServeur(id, slot == null ? avant.anchor : CosmeticFeatureRenderer.anchorForSlot(slot)); }

        CosmeticTransform defaut() {
            return slot == null ? CosmeticTransform.defaultFor(avant.anchor) : CosmeticFeatureRenderer.defaut(id, slot);
        }
    }

    /** Ce qui se clique, noté pendant le dessin. {@code cle} sert aussi au banc. */
    private record Zone(String cle, int x, int y, int w, int h, Runnable clic, IntConsumer molette, String aide) {}

    private final String demande, libelle;
    private final Anchor os;
    private final List<Objet> objets = new ArrayList<>();
    private final Gizmo gizmo = new Gizmo();
    private final PlacementHistorique historique = new PlacementHistorique();
    private final Set<String> remis = new HashSet<>();
    private Objet o;
    private Outil outil = Outil.DEPLACER;
    private boolean miens, ouvert, fini;
    /** Vue à choisir selon l'objet dès qu'on sait où il est : 0 non, 1 tout de suite, 2 en tournant. */
    private int regarder = 1;
    private int survol = Gizmo.RIEN, defileMiens;
    private boolean orbite, reglette;
    private CosmeticTransform avantReglette;
    private long confirmer;
    private final Set<PlacementsPrets> dejaLa = new HashSet<>();
    private String vuA = "";

    /** Champ en cours de saisie ({@code v0}, {@code v1}, {@code v2} ou {@code nom}) ; {@code neuf} : la première touche remplace tout. */
    private String champ, texte = "";
    private boolean neuf;

    private List<Zone> zones = new ArrayList<>();
    private int mx, my, ph, basY;

    public RepositionScreen(String cosmeticId, String cosmeticLabel, Anchor defaultAnchor) {
        super(Component.literal("Placement"));
        demande = cosmeticId != null ? cosmeticId : "cosmetic";
        libelle = cosmeticLabel != null ? cosmeticLabel : "Objet";
        os = defaultAnchor != null ? defaultAnchor : Anchor.HEAD;
    }

    @Override public int compactW() { return 340; }

    @Override public int compactH() { return 340; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        if (!ouvert) {
            ouvert = true;
            lister();
            RepositionMode.INSTANCE.placer(mc);
            RepositionMode.INSTANCE.vue(mc, 0, 6, false);
        }
        if (mc.gui != null) ((fr.reborn.hud.mixin.HudAccessor) (Object) mc.gui.hud).reborn$setHidden(true);
    }

    private void lister() {
        Set<String> vus = new HashSet<>();
        Map<CosmeticSlot, SlotItem> portes = InventoryData.get() == null ? null : InventoryData.get().equipped();
        if (portes != null) for (CosmeticSlot s : CosmeticSlot.values()) {
            SlotItem it = portes.get(s);
            if (it == null) continue;
            String id = CosmeticFeatureRenderer.cosmeticId(s, it);
            if (!vus.add(id)) continue;
            CosmeticTransform t = CosmeticFeatureRenderer.live(id, s);
            objets.add(new Objet(s, it, id, it.name != null ? it.name : s.label, t, t.copy()));
        }
        for (Objet x : objets) if (x.id.equals(demande)) o = x;
        if (o == null) {
            CosmeticTransform t = CosmeticFeatureRenderer.live(demande, os);
            objets.add(0, o = new Objet(null, null, demande, libelle, t, t.copy()));
        }
    }

    @Override
    public void removed() {
        Minecraft mc = Minecraft.getInstance();
        if (!fini) annulerTout();   // mort, déconnexion, autre écran : rien n'a été enregistré
        RepositionMode.INSTANCE.end(mc);
        if (mc.gui != null) ((fr.reborn.hud.mixin.HudAccessor) (Object) mc.gui.hud).reborn$setHidden(false);
        super.removed();
    }

    /* ================================================================ actions */

    /** À enregistrer : il a bougé, ou on l'a remis par défaut (même sans bouger : il suivra alors le défaut du serveur). */
    private boolean aGarder(Objet x) {
        return x.change() || remis.contains(x.id) && CosmeticPresets.loadApplied(x.id) != null && x.t.serialize().equals(x.defaut().serialize());
    }

    private boolean change() {
        for (Objet x : objets) if (aGarder(x)) return true;
        return false;
    }

    private boolean annulerTout() {
        fini = true;
        boolean c = change();
        for (Objet x : objets) x.t.copyFrom(x.avant);
        if (c) NotifHud.message("info", null, "Rien n'est enregistré", "les objets sont remis comme avant");
        return c;
    }

    private void quitter() {
        annulerTout();
        onClose();
    }

    private void enregistrer() {
        fini = true;
        boolean c = change();
        for (Objet x : objets) {
            if (!aGarder(x)) continue;
            // revenu au placement par défaut : on n'en garde pas de copie, il suivra celui du serveur
            boolean defaut = x.t.serialize().equals(x.defaut().serialize());
            if (defaut) CosmeticPresets.oublierApplied(x.id);
            else CosmeticPresets.saveApplied(x.id, x.t);
            CosmeticFeatureRenderer.enregistre(x.id, x.t);
            String corps = "cos:tf\n" + x.id + "\n" + (defaut ? "" : x.t.serialize());
            if (ClientPlayNetworking.canSend(InventoryPayload.ID)) ClientPlayNetworking.send(new InventoryPayload(corps));
            PlacementDebug.envoi(corps);
        }
        if (c) {
            NotifHud.message("info", null, "Placement enregistré", null);
            RebornSounds.confirm();
        }
        onClose();
    }

    private void choisir(Objet x) {
        valider();
        if (x == o) return;
        o = x;
        confirmer = 0;
        defileMiens = 0;
        regarder = 2;
        RebornSounds.uiClick();
    }

    /** Change l'objet et note le pas pour « Annuler » ; {@code geste} regroupe les crans d'un même bouton. */
    private void changer(String geste, Runnable r) {
        if (o.fixe()) return;
        CosmeticTransform avant = o.t.copy();
        r.run();
        historique.noter(o.id, avant, o.t, geste, System.currentTimeMillis());
    }

    private void pas(PlacementHistorique.Pas p, boolean arriere) {
        if (p == null) { RebornSounds.deny(); return; }
        for (Objet x : objets) if (x.id.equals(p.id())) {
            if (x != o) choisir(x);
            x.t.copyFrom(arriere ? p.avant() : p.apres());
        }
    }

    private void annuler() { valider(); pas(historique.annuler(), true); }

    private void retablir() { valider(); pas(historique.retablir(), false); }

    private Forme forme(Anchor a) { return AncrageReel.forme(o.id, a); }

    /** Un emplacement tout prêt, à la taille choisie ; null tant que l'objet n'a pas été dessiné. */
    private CosmeticTransform calculer(PlacementsPrets p) {
        if (p == PlacementsPrets.DEFAUT) return o.defaut();
        if (forme(Anchor.TORSO) == null) return null;
        CosmeticTransform t = o.t.copy();
        p.poser(t, o.defaut(), forme(Anchor.TORSO), forme(Anchor.HEAD), AncrageReel.brute(o.id));
        return t;
    }

    /** Les emplacements tout prêts où l'objet se trouve déjà ; recalculé seulement quand il bouge. */
    private Set<PlacementsPrets> dejaLa(PlacementsPrets[] tous, String ici) {
        if (!(o.id + ici + (forme(Anchor.TORSO) == null)).equals(vuA)) {
            vuA = o.id + ici + (forme(Anchor.TORSO) == null);
            dejaLa.clear();
            for (PlacementsPrets p : tous) {
                CosmeticTransform t = p == PlacementsPrets.AUTRE_OREILLE ? null : calculer(p);
                if (t != null && t.serialize().equals(ici)) dejaLa.add(p);
            }
        }
        return dejaLa;
    }

    /** Suivre une autre partie du corps, sans que l'objet bouge. */
    private void changerOs(int sens) {
        Anchor[] a = Anchor.values();
        Anchor n = a[(o.t.anchor.ordinal() + sens + a.length) % a.length];
        org.joml.Matrix4f m = new org.joml.Matrix4f(), k = new org.joml.Matrix4f();
        org.joml.Vector3d zero = new org.joml.Vector3d();
        if (forme(n) == null || !AncrageReel.os(o.id, o.t.anchor, zero, m) || !AncrageReel.os(o.id, n, zero, k)) return;
        changer("os", () -> {
            PlacementCalcul.changerOs(o.t, m, k, forme(o.t.anchor), forme(n));
            o.t.anchor = n;
        });
    }

    private void regler(int ligne, float v) { gizmo.regler(outil, ligne, v); }

    private void crans(int ligne, int sens, boolean fin) {
        valider();
        float v = gizmo.valeur(outil, ligne);
        changer(outil + "" + ligne, () -> regler(ligne, fin ? v + sens * Gizmo.pasFin(outil) : PlacementCalcul.cran(v, Gizmo.pas(outil), sens)));
    }

    /* ================================================================ saisie au clavier */

    private void ouvrir(String c, String contenu) {
        valider();
        champ = c;
        texte = contenu;
        neuf = !contenu.isEmpty();
    }

    /** Garde ce qui est tapé (une valeur illisible est ignorée) et referme le champ. */
    private void valider() {
        String c = champ, s = texte.trim();
        champ = null;
        if (c == null || neuf || s.isEmpty()) return;
        if (c.equals("nom")) {
            CosmeticPresets.save(o.id, s, o.t);
            RebornSounds.confirm();
            return;
        }
        try {
            float v = Float.parseFloat(s.replace(',', '.').replace('−', '-'));
            if (Float.isFinite(v)) changer(null, () -> regler(c.charAt(1) - '0', v));
        } catch (NumberFormatException e) {
            RebornSounds.deny();
        }
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (champ == null || !e.isAllowedChatCharacter()) return false;
        String c = e.codepointAsString();
        if (!champ.equals("nom") && !"0123456789.,-−".contains(c)) return true;
        String s = neuf ? c : texte + c;
        if (champ.equals("nom") ? font.width(DaKit.inter(s)) * DaKit.S8 < L / 2f - 14 : s.length() <= 7) texte = s;
        neuf = false;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        int k = e.key();
        boolean entree = k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER;
        if (e.hasControlDownWithQuirk()) {
            if (gizmo.enMain() || reglette) return true;   // le geste en cours tient cet objet-là : le lâcher d'abord
            int l = Entrees.lettre(k);
            if (l == InputConstants.KEY_Z) { if (e.hasShiftDown()) retablir(); else annuler(); }
            else if (l == InputConstants.KEY_Y) retablir();
            return true;
        }
        if (champ != null) {
            if (k == InputConstants.KEY_ESCAPE) champ = null;
            else if (entree) valider();
            else if (k == InputConstants.KEY_BACKSPACE) {
                texte = neuf || texte.isEmpty() ? "" : texte.substring(0, texte.length() - 1);
                neuf = false;
            } else if (k == InputConstants.KEY_TAB && !champ.equals("nom")) {
                int n = LIGNES[outil.ordinal()].length, i = (champ.charAt(1) - '0' + (e.hasShiftDown() ? n - 1 : 1)) % n;
                valider();
                ouvrir("v" + i, nombre(gizmo.valeur(outil, i), 1));
            }
            return true;
        }
        if (gizmo.enMain()) {
            if (k == InputConstants.KEY_ESCAPE) o.t.copyFrom(gizmo.lacher());   // lâcher sans rien changer
            return true;
        }
        if (k == InputConstants.KEY_ESCAPE) quitter();
        else if (entree) enregistrer();
        else if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_3 && !o.fixe()) outil = Outil.values()[k - InputConstants.KEY_1];
        return true;
    }

    /* ================================================================ souris */

    private static boolean libre() { return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT) || PlacementDebug.maj; }

    private boolean surMonde(double x, double y) { return !DaKit.dans(x, y, PX - 2, PX - 2, PW + 4, ph + 4) && y < basY; }

    private Zone zone(double x, double y) { return zone(x, y, false); }

    private Zone zone(double x, double y, boolean molette) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if ((!molette || z.molette != null) && DaKit.dans(x, y, z.x, z.y, z.w, z.h)) return z;
        }
        return null;
    }

    /** Ce que la souris toucherait : une poignée, l'objet en réglage, ou rien (alors voir {@link #autre}). */
    private int touche(float x, float y) {
        int p = o.fixe() ? Gizmo.RIEN : gizmo.survol(outil, x, y);
        // l'objet en réglage est derrière un autre à cet endroit : c'est l'autre qu'on voit, et qu'on prend
        if (p == Gizmo.OBJET && gizmo.ecran().distance(x, y) >= Gizmo.POINT) {
            Objet a = autre(x, y);
            if (a != null && gizmo.recul(a.id, a.t) < gizmo.recul(o.id, o.t)) return Gizmo.RIEN;
        }
        return p;
    }

    /** Un autre objet porté sous la souris ; le plus petit s'ils se recouvrent. */
    private Objet autre(float x, float y) {
        Objet r = null;
        float mieux = Float.MAX_VALUE;
        for (Objet p : objets) {
            if (p == o || p.fixe()) continue;
            float[] c = gizmo.contour(p.id, p.t);
            if (PlacementCalcul.dedans(c, x, y, 3) && PlacementCalcul.aire(c) < mieux) {
                mieux = PlacementCalcul.aire(c);
                r = p;
            }
        }
        return r;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        boolean gauche = e.button() == InputConstants.MOUSE_BUTTON_LEFT;
        Zone z = zone(e.x(), e.y());
        if (z != null && gauche) {
            if (!z.cle.equals(champ)) valider();
            z.clic.run();
            return true;
        }
        valider();
        if (!surMonde(e.x(), e.y())) return true;
        float x = (float) e.x(), y = (float) e.y();
        int p = touche(x, y);
        Objet a = gauche && p == Gizmo.RIEN ? autre(x, y) : null;
        if (gauche && p != Gizmo.RIEN) gizmo.prendre(p, x, y);
        else if (a != null) choisir(a);
        else orbite = true;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (gizmo.enMain()) gizmo.tirer((float) e.x(), (float) e.y(), libre());
        else if (reglette) glisserReglette(e.x());
        else if (orbite) RepositionMode.INSTANCE.orbit(dx, dy);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (gizmo.enMain()) historique.noter(o.id, gizmo.lacher(), o.t, null, 0);
        if (reglette) historique.noter(o.id, avantReglette, o.t, null, 0);
        reglette = orbite = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        int sens = v > 0 ? 1 : v < 0 ? -1 : 0;
        Zone z = zone(x, y, true);
        if (z != null) z.molette.accept(sens);
        else if (surMonde(x, y) && !gizmo.enMain()) {
            int p = o.fixe() ? Gizmo.RIEN : gizmo.survol(outil, (float) x, (float) y);
            if (p != Gizmo.RIEN && p != Gizmo.OBJET) changer("molette" + p, () -> gizmo.affiner(p, sens));
            else RepositionMode.INSTANCE.zoom(v);
        }
        return true;
    }

    /** La réglette de taille est plus précise vers le petit : une même distance multiplie par autant. */
    private void glisserReglette(double x) {
        float k = Math.max(0, Math.min(1, (float) (x - PX - M - 4) / (L - 8)));
        float v = (float) (TAILLE_BAS * Math.pow(TAILLE_HAUT / TAILLE_BAS, k));
        regler(0, libre() ? v : PlacementCalcul.accrocher(v, 5));
    }

    /* ================================================================ dessin */

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {}

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        mx = mouseX;
        my = mouseY;
        zones = new ArrayList<>();
        int gx = PX + PW + 8, lx = width - gx - 8;
        boolean etroit = lx < 360;
        basY = height - 8 - 16 - (etroit ? 20 : 0);
        RepositionMode.INSTANCE.cadrer(o.t.anchor == Anchor.HEAD || o.t.anchor == Anchor.NECK, (lx - (etroit ? 24 : 0)) / (double) height, (basY - 16) / (double) height,
            (gx + lx / 2.0 - width / 2.0) / height, (basY / 2.0 - height / 2.0) / height);

        gizmo.preparer(width, height, o.fixe() ? null : o.id, o.t);
        if (regarder != 0 && (gizmo.pret() || o.fixe())) {
            RepositionMode.INSTANCE.vue(mc, o.fixe() ? 25 : angleDe(o.t.anchor, gizmo.centre()), 6, regarder == 2);
            regarder = 0;
        }
        boolean monde = surMonde(mx, my) && zone(mx, my) == null && !orbite && !reglette;
        survol = monde && !gizmo.enMain() ? touche(mx, my) : Gizmo.RIEN;
        Objet a = monde && survol == Gizmo.RIEN && !gizmo.enMain() ? autre(mx, my) : null;
        if (a != null) Gizmo.entourer(ctx, gizmo.contour(a.id, a.t), DaKit.alpha(DaKit.CREME, 0.8f));
        if (!o.fixe()) gizmo.dessiner(ctx, outil, survol);

        panneau(ctx);
        bas(ctx, gx, lx, etroit);
        if (gizmo.enMain() && gizmo.bulle(libre()) != null) bulle(ctx, gizmo.bulle(libre()), mx + 10, my - 16);
        else if (a != null) bulle(ctx, a.nom, mx + 10, my - 16);
        Zone z = zone(mx, my);
        if (z != null && z.aide != null && !gizmo.enMain()) bulle(ctx, z.aide, z.x < PX + PW ? PX + PW + 6 : mx + 10, z.x < PX + PW ? z.y + z.h / 2 - 7 : z.y - 18);
    }

    /** D'où regarder pour bien voir l'objet et ses trois axes : de trois quarts, de son côté du corps. */
    private static float angleDe(Anchor a, Vector3f c) {
        float x = c.x + (a == Anchor.RIGHT_ARM || a == Anchor.RIGHT_HAND ? -0.31f : a == Anchor.LEFT_ARM || a == Anchor.LEFT_HAND ? 0.31f : 0);
        int cote = Math.hypot(x, c.z) < 0.1 ? 0 : Math.round((float) Math.toDegrees(Math.atan2(-x, -c.z)) / 90);
        return cote == 0 ? 15 : Math.abs(cote) == 2 ? -165 : cote * 65;
    }

    private void panneau(GuiGraphicsExtractor ctx) {
        Font f = font;
        int x = PX + M, parLigne = L / 22 + 1, rangs = (objets.size() + parLigne - 1) / parLigne;
        boolean staff = (PlacementsServeur.staff() || PlacementDebug.staff) && !o.fixe();
        ph = o.fixe() ? 121 + rangs * 22 : 265 + rangs * 22 + (staff ? 20 : 0);
        TeintureScreen.panneau(ctx, PX, PX, PW, ph);
        int y = PX + M;
        DaKit.arcX1(ctx, f, DaKit.arcade("PLACEMENT"), x, y + 4, DaKit.CREME, 0, true);
        retour(ctx, "annuler", x + L - 2 * RW - 3, y, false, historique.peutAnnuler(), this::annuler, Entrees.RACCOURCI + "+Z");
        retour(ctx, "retablir", x + L - RW, y, true, historique.peutRetablir(), this::retablir, Entrees.RACCOURCI + "+Y");
        y += 22;

        // ce qu'on porte
        for (int i = 0; i < objets.size(); i++) {
            Objet p = objets.get(i);
            int cx = x + i % parLigne * 22, cy = y + i / parLigne * 22;
            boolean sur = DaKit.dans(mx, my, cx, cy, 20, 20);
            LotGui l = LotGui.ouvrir(ctx);
            l.fill(cx, cy, cx + 20, cy + 20, p == o ? DaKit.R_OR[6] : sur ? DaKit.R_OR[4] : DaKit.R_OR[2]);
            l.fill(cx + 1, cy + 1, cx + 19, cy + 19, p == o ? 0xFF33201A : 0xFF150C0E);
            l.fermer();
            if (p.item != null) ctx.item(p.item.toStack(), cx + 2, cy + 2);
            if (p.change()) LotTraits.ouvrir(ctx).disque(cx + 16.5f, cy + 3.5f, 2.6f, 0xFF150C0E).disque(cx + 16.5f, cy + 3.5f, 1.7f, DaKit.OR_CLAIR).fermer();
            zones.add(new Zone("objet" + i, cx, cy, 20, 20, () -> choisir(p), null, p == o ? null : p.nom));
        }
        y += rangs * 22 + 2;
        DaKit.inter9(ctx, f, DaKit.inter(DaKit.ellipse(f, o.nom, L)), x, y + 5, DaKit.CREME, 0);
        y += 14;
        if (o.fixe()) {
            DaKit.paragraphe(f, "L'armure épouse le corps : elle ne se déplace pas.", L, DaKit.S8, 11, 3).dessiner(ctx, f, x, y + 2, DaKit.DOUX);
            y += 38;
            fin(ctx, x, y);
            return;
        }

        // outils
        for (Outil q : Outil.values()) {
            int w = (L - 4) / 3, bx = x + q.ordinal() * (w + 2);
            puce(ctx, "outil" + q.ordinal(), bx, y, q == Outil.TAILLE ? x + L - bx : w, (q.ordinal() + 1) + "  " + q.nom, outil == q, true, () -> outil = q, null);
        }
        y += 21;

        // valeurs
        String[] noms = LIGNES[outil.ordinal()];
        for (int i = 0; i < noms.length; i++) valeur(ctx, x, y + i * 16, i, noms[i]);
        if (outil == Outil.TAILLE) reglette(ctx, x, y + 20);
        y += 48;
        DaKit.inter8(ctx, f, DaKit.inter("Suit"), x, y + 7, DaKit.DOUX, 0);
        fleche(ctx, "os-", x + 62, y, false, () -> changerOs(-1));
        fleche(ctx, "os+", x + L - 14, y, true, () -> changerOs(1));
        DaKit.inter8(ctx, f, DaKit.inter(OS.get(o.t.anchor)), x + 62 + (L - 62) / 2f, y + 7, DaKit.CREME, 1);
        zones.add(new Zone("os", x + 76, y, L - 90, 14, () -> changerOs(1), s -> changerOs(-s), "La partie du corps que l'objet suit"));
        y += 19;
        ctx.fill(x, y, x + L, y + 1, DaKit.SEP);
        y += 6;

        // emplacements
        List<String> gardes = CosmeticPresets.list(o.id);
        float t0 = onglet(ctx, "prets", x, y, "Tout prêts", !miens, () -> miens = false);
        onglet(ctx, "miens", x + t0 + 12, y, gardes.isEmpty() ? "Les miens" : "Les miens (" + gardes.size() + ")", miens, () -> miens = true);
        y += 13;
        int cw = (L - 4) / 2;
        String ici = o.t.serialize();
        if (!miens) {
            PlacementsPrets[] tous = PlacementsPrets.pour(o.slot == null ? CosmeticSlot.CHAPEAU : o.slot);
            Set<PlacementsPrets> la = dejaLa(tous, ici);
            for (int i = 0; i < tous.length; i++) {
                PlacementsPrets p = tous[i];
                puce(ctx, p.name(), x + i % 2 * (cw + 4), y + i / 2 * 17, cw, p.nom, la.contains(p),
                    p == PlacementsPrets.DEFAUT || forme(Anchor.TORSO) != null, () -> {
                    changer(null, () -> o.t.copyFrom(calculer(p)));
                    if (p == PlacementsPrets.DEFAUT) remis.add(o.id);
                    regarder = 2;
                }, null);
            }
        } else miens(ctx, x, y, cw, gardes, ici);
        y += 53;
        puce(ctx, "symetrie", x, y, L, "Symétrie gauche-droite", false, forme(o.t.anchor) != null, () -> {
            changer(null, () -> PlacementCalcul.symetrie(o.t, forme(o.t.anchor)));
            regarder = 2;
        }, null);
        y += 20;
        if (staff) {
            staff(ctx, x, y);
            y += 20;
        }
        fin(ctx, x, y);
    }

    private void miens(GuiGraphicsExtractor ctx, int x, int y, int cw, List<String> gardes, String ici) {
        int max = Math.max(0, (gardes.size() - 4) / 2 * 2);
        defileMiens = Math.max(0, Math.min(defileMiens, max));
        zones.add(new Zone("liste", x, y, L, 50, () -> { }, s -> defileMiens -= 2 * s, null));
        for (int i = 0; i < 6; i++) {
            int n = i + defileMiens, bx = x + i % 2 * (cw + 4), by = y + i / 2 * 17;
            if (n > gardes.size()) break;
            if (n == gardes.size()) {
                if ("nom".equals(champ)) champ(ctx, "nom", bx, by, cw, 14, texte, 0);
                else puce(ctx, "garder", bx, by, cw, "+  Garder celui-ci", false, true, () -> ouvrir("nom", ""), "Lui donner un nom pour le reprendre plus tard");
                break;
            }
            String nom = gardes.get(n);
            CosmeticTransform t = CosmeticPresets.load(o.id, nom);
            boolean sur = DaKit.dans(mx, my, bx, by, cw, 14);
            puce(ctx, "mien" + n, bx, by, cw, DaKit.ellipse(font, nom, Math.round((cw - 26) / DaKit.S8)), t != null && ici.equals(t.serialize()), true, () -> {
                changer(null, () -> { if (t != null) o.t.copyFrom(t); });
                regarder = 2;
            }, null);
            if (sur) {
                boolean croix = DaKit.dans(mx, my, bx + cw - 13, by, 13, 14);
                int col = croix ? DaKit.ROUGE_CLAIR : DaKit.DOUX;
                float cx = bx + cw - 7, cy = by + 7;
                LotTraits.ouvrir(ctx).trait(cx - 2, cy - 2, cx + 2, cy + 2, 1.2f, col).trait(cx - 2, cy + 2, cx + 2, cy - 2, 1.2f, col).fermer();
                zones.add(new Zone("oublier" + n, bx + cw - 13, by, 13, 14, () -> CosmeticPresets.delete(o.id, nom), null, "Supprimer « " + nom + " »"));
            }
        }
    }

    private void staff(GuiGraphicsExtractor ctx, int x, int y) {
        boolean sur = System.currentTimeMillis() - confirmer < 4000, existe = PlacementsServeur.get(o.cleServeur()) != null;
        int w = existe ? L - 48 : L;
        puce(ctx, "tous", x, y, w, sur ? "Cliquer encore : tout le serveur" : "Par défaut pour tous", sur, true, () -> {
            if (System.currentTimeMillis() - confirmer < 4000) {
                PlacementsServeur.definir(o.cleServeur(), o.t);
                PlacementDebug.envoi("placement:defaut:" + o.cleServeur() + " " + o.t.serialize());
                confirmer = 0;
                RebornSounds.confirm();
            } else confirmer = System.currentTimeMillis();
        }, "Staff : pour tous ceux qui n'ont pas réglé cet objet");
        if (existe) puce(ctx, "tousOublier", x + w + 4, y, 44, "Oublier", false, true, () -> {
            PlacementsServeur.oublier(o.cleServeur());
            PlacementDebug.envoi("placement:oublier:" + o.cleServeur());
        }, "Staff : le serveur n'impose plus rien pour cet objet");
    }

    private void fin(GuiGraphicsExtractor ctx, int x, int y) {
        int w = (L - 4) / 2;
        boolean c = change();
        ctx.fill(x, y, x + L, y + 1, DaKit.SEP);
        y += 7;
        principal(ctx, "quitter", x, y, w, c ? "Tout annuler" : "Fermer", "Échap", false, this::quitter);
        principal(ctx, "enregistrer", x + w + 4, y, w, "Enregistrer", "Entrée", c, this::enregistrer);
    }

    private void bas(GuiGraphicsExtractor ctx, int gx, int lx, boolean etroit) {
        Minecraft mc = Minecraft.getInstance();
        String[] vues = new String[4], allures = {"Debout", "Marche", "Accroupi", "Course"};
        for (int i = 0; i < 4; i++) vues[i] = (String) VUES[i][0];
        int[] a = largeurs(vues, etroit ? lx : 174), b = largeurs(allures, etroit ? lx : 174);
        int x = etroit ? gx + (lx - a[4]) / 2 : gx + (lx - a[4] - b[4] - 12) / 2, x2 = etroit ? gx + (lx - b[4]) / 2 : x + a[4] + 12;
        float ici = RepositionMode.INSTANCE.angle(mc);
        for (int i = 0; i < 4; i++) {
            float angle = (float) VUES[i][1];
            puce(ctx, "vue" + i, x, basY, a[i], vues[i], Math.abs(PlacementCalcul.tour(ici - angle)) < 1, true,
                () -> RepositionMode.INSTANCE.vue(mc, angle, 0, true), null);
            x += a[i] + 2;
        }
        for (Allure q : Allure.values()) {
            int i = q.ordinal();
            puce(ctx, "allure" + i, x2, etroit ? basY + 18 : basY, b[i], allures[i], RepositionMode.INSTANCE.allure() == q, true,
                () -> RepositionMode.INSTANCE.allure(q), null);
            x2 += b[i] + 2;
        }
        Component aide = DaKit.inter("Glisser : tourner autour   ·   Molette : zoom   ·   Maj : sans accroche");
        if (DaKit.largeur7(font, aide) < lx) DaKit.inter7o(ctx, font, aide, gx + lx / 2f, basY - 8, DaKit.argb(0xF5E9D0, 0.75f), 1);
    }

    /** Largeurs de quatre boutons côte à côte, marge partagée, et leur total ({@code place} au plus). */
    private int[] largeurs(String[] noms, int place) {
        int[] l = new int[5];
        for (int i = 0; i < 4; i++) l[4] += l[i] = (int) Math.ceil(DaKit.largeur8(font, DaKit.inter(noms[i])));
        int marge = Math.max(4, Math.min(14, (place - 6 - l[4]) / 4));
        for (int i = 0; i < 4; i++) l[i] += marge;
        l[4] += 4 * marge + 6;
        return l;
    }

    /* ================================================================ pièces */

    static String nombre(float v, int decimales) {
        String s = String.format(Locale.FRANCE, "%." + decimales + "f", v);
        if (decimales > 0 && s.endsWith(",0")) s = s.substring(0, s.length() - 2);
        return s.equals("-0") ? "0" : s.replace('-', '−');
    }

    private void cadre(GuiGraphicsExtractor ctx, int x, int y, int w, int h, boolean actif, boolean sur, boolean choisi) {
        LotGui l = LotGui.ouvrir(ctx);
        l.fill(x, y, x + w, y + h, !actif ? DaKit.R_OR[1] : choisi ? DaKit.R_OR[5] : sur ? DaKit.R_OR[4] : DaKit.R_OR[2]);
        l.fill(x + 1, y + 1, x + w - 1, y + h - 1, choisi ? 0xFF4A1A1E : sur && actif ? 0xFF2A1A1E : 0xFF1E1215);
        l.fermer();
    }

    private void puce(GuiGraphicsExtractor ctx, String cle, int x, int y, int w, String nom, boolean choisi, boolean actif, Runnable r, String aide) {
        boolean sur = DaKit.dans(mx, my, x, y, w, 14);
        cadre(ctx, x, y, w, 14, actif, sur, choisi);
        DaKit.inter8(ctx, font, DaKit.inter(nom), x + w / 2f, y + 7, !actif ? DaKit.INACTIF : choisi ? DaKit.CREME : sur ? DaKit.CREME : DaKit.CREME_VAL, 1);
        zones.add(new Zone(cle, x, y, w, 14, () -> {
            if (!actif) { RebornSounds.deny(); return; }
            r.run();
            RebornSounds.uiClick();
        }, null, aide));
    }

    private float onglet(GuiGraphicsExtractor ctx, String cle, float x, int y, String nom, boolean choisi, Runnable r) {
        Component c = DaKit.inter(nom);
        float w = DaKit.largeur8(font, c);
        boolean sur = DaKit.dans(mx, my, (int) x - 2, y - 2, (int) w + 4, 13);
        DaKit.inter8(ctx, font, c, x, y + 4, choisi ? DaKit.OR_CLAIR : sur ? DaKit.CREME : DaKit.INACTIF, 0);
        if (choisi) ctx.fill((int) x, y + 10, Math.round(x + w), y + 11, DaKit.R_OR[4]);
        zones.add(new Zone(cle, (int) x - 2, y - 2, (int) w + 4, 13, () -> { r.run(); RebornSounds.uiClick(); }, null, null));
        return w;
    }

    /** Annuler, Rétablir : flèche qui revient, et son raccourci. */
    private void retour(GuiGraphicsExtractor ctx, String cle, int x, int y, boolean avant, boolean actif, Runnable r, String touches) {
        boolean sur = DaKit.dans(mx, my, x, y, RW, 14);
        cadre(ctx, x, y, RW, 14, actif, sur, false);
        int col = !actif ? DaKit.INACTIF : sur ? DaKit.OR_CLAIR : DaKit.OR;
        float s = avant ? -1 : 1, cx = x + 9, cy = y + 7.5f;
        float[] arc = new float[2 * 13];
        int[] c = new int[13];
        for (int i = 0; i < 13; i++) {
            double a = Math.toRadians(-165 + i * 20);
            arc[2 * i] = cx + s * 3.6f * (float) Math.cos(a);
            arc[2 * i + 1] = cy + 3.6f * (float) Math.sin(a);
            c[i] = col;
        }
        LotTraits.ouvrir(ctx).courbe(arc, 13, false, 1.3f, c)
            .polygone(new float[]{cx - s * 6, cy - 2.4f, cx - s * 1.2f, cy - 2.6f, cx - s * 3.9f, cy + 1.6f}, col).fermer();
        DaKit.inter7(ctx, font, DaKit.inter(touches), x + 27, y + 7, !actif ? DaKit.INACTIF : DaKit.CREME_VAL, 1);
        zones.add(new Zone(cle, x, y, RW, 14, r, null, avant ? "Rétablir" : "Annuler le dernier geste"));
    }

    private void valeur(GuiGraphicsExtractor ctx, int x, int y, int i, String nom) {
        boolean taille = outil == Outil.TAILLE;
        if (!taille) LotTraits.ouvrir(ctx).disque(x + 3, y + 7, 2.6f, Gizmo.COULEURS[i]).fermer();
        DaKit.inter8(ctx, font, DaKit.inter(nom), x + (taille ? 0 : 10), y + 7, DaKit.DOUX, 0);
        int vx = x + 62;
        plus(ctx, "moins" + i, vx, y, false, () -> crans(i, -1, libre()));
        plus(ctx, "plus" + i, x + L - 14, y, true, () -> crans(i, 1, libre()));
        String unite = outil == Outil.DEPLACER ? " px" : taille ? " %" : "°";
        String cle = "v" + i, val = nombre(gizmo.valeur(outil, i), 1);
        champ(ctx, cle, vx + 16, y, L - 62 - 32, 14, cle.equals(champ) ? texte : val + unite, 1);
        zones.add(new Zone(cle, vx + 16, y, L - 62 - 32, 14, () -> { if (!cle.equals(champ)) ouvrir(cle, nombre(gizmo.valeur(outil, i), 1)); },
            s -> crans(i, s, true), cle.equals(champ) ? null : "Cliquer pour écrire, molette pour affiner"));
    }

    private void champ(GuiGraphicsExtractor ctx, String cle, int x, int y, int w, int h, String s, int ancre) {
        boolean ici = cle.equals(champ), sur = DaKit.dans(mx, my, x, y, w, h);
        LotGui l = LotGui.ouvrir(ctx);
        l.fill(x, y, x + w, y + h, ici ? DaKit.R_OR[6] : sur ? DaKit.R_OR[4] : DaKit.R_OR[1]);
        l.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0F0809);
        l.fermer();
        Component c = DaKit.inter(s);
        float tw = DaKit.largeur8(font, c), tx = ancre == 1 ? x + (w - tw) / 2 : x + 5;
        if (ici && neuf) ctx.fill(Math.round(tx) - 1, y + 3, Math.round(tx + tw) + 1, y + h - 3, 0xFF6A4E24);
        DaKit.inter8(ctx, font, c, tx, y + h / 2f, DaKit.CREME, 0);
        if (ici && System.currentTimeMillis() / 500 % 2 == 0) ctx.fill(Math.round(tx + tw) + 1, y + 3, Math.round(tx + tw) + 2, y + h - 3, DaKit.OR_CLAIR);
    }

    private void plus(GuiGraphicsExtractor ctx, String cle, int x, int y, boolean plus, Runnable r) {
        boolean sur = DaKit.dans(mx, my, x, y, 14, 14);
        cadre(ctx, x, y, 14, 14, true, sur, false);
        int col = sur ? DaKit.CREME : DaKit.OR;
        ctx.fill(x + 4, y + 7, x + 10, y + 8, col);
        if (plus) ctx.fill(x + 7, y + 4, x + 8, y + 10, col);
        zones.add(new Zone(cle, x, y, 14, 14, r, null, null));
    }

    private void fleche(GuiGraphicsExtractor ctx, String cle, int x, int y, boolean droite, Runnable r) {
        boolean sur = DaKit.dans(mx, my, x, y, 14, 14);
        cadre(ctx, x, y, 14, 14, true, sur, false);
        int col = sur ? DaKit.CREME : DaKit.OR;
        float s = droite ? 1 : -1, cx = x + 7, cy = y + 7;
        LotTraits.ouvrir(ctx).courbe(new float[]{cx - s * 1.5f, cy - 3, cx + s * 1.5f, cy, cx - s * 1.5f, cy + 3}, 3, false, 1.4f, new int[]{col, col, col}).fermer();
        zones.add(new Zone(cle, x, y, 14, 14, () -> { valider(); r.run(); RebornSounds.uiClick(); }, null, null));
    }

    private void reglette(GuiGraphicsExtractor ctx, int x, int y) {
        float k = (float) (Math.log(gizmo.valeur(Outil.TAILLE, 0) / TAILLE_BAS) / Math.log(TAILLE_HAUT / TAILLE_BAS));
        int cx = x + 4 + Math.round(Math.max(0, Math.min(1, k)) * (L - 8));
        LotGui l = LotGui.ouvrir(ctx);
        l.fill(x, y + 8, x + L, y + 11, DaKit.R_OR[1]);
        l.fill(x, y + 8, cx, y + 11, DaKit.R_OR[4]);
        l.fermer();
        LotTraits.ouvrir(ctx).disque(cx, y + 9.5f, 5, 0xFF150C0E).disque(cx, y + 9.5f, 4, reglette ? DaKit.CREME : DaKit.OR).fermer();
        zones.add(new Zone("reglette", x, y + 2, L, 15, () -> {
            avantReglette = o.t.copy();
            reglette = true;
            glisserReglette(mx);
        }, s -> crans(0, s, true), null));
    }

    private void principal(GuiGraphicsExtractor ctx, String cle, int x, int y, int w, String nom, String touche, boolean fort, Runnable r) {
        boolean sur = DaKit.dans(mx, my, x, y, w, 18);
        TeintureScreen.bouton(ctx, font, new int[]{x, y, w, 18}, "", fort, sur, true);
        Component a = DaKit.inter(nom), t = DaKit.inter(touche);   // Inter : même largeur à toutes les échelles (ArcadePix déborde à l'échelle 3)
        float wa = DaKit.largeur8(font, a), wt = DaKit.largeur7(font, t), x0 = x + (w - wa - 5 - wt) / 2;
        DaKit.inter8(ctx, font, a, x0, y + 9, sur || fort ? DaKit.CREME : 0xFFD8CCB0, 0);
        DaKit.inter7(ctx, font, t, x0 + wa + 5, y + 9, DaKit.alpha(DaKit.CREME, 0.55f), 0);
        zones.add(new Zone(cle, x, y, w, 18, r, null, null));
    }

    private void bulle(GuiGraphicsExtractor ctx, String s, int x, int y) {
        Component c = DaKit.inter(s);
        int w = Math.round(DaKit.largeur8(font, c)) + 10;
        x = Math.max(2, Math.min(width - w - 2, x));
        y = Math.max(2, Math.min(height - 16, y));
        LotGui l = LotGui.ouvrir(ctx);
        l.fill(x, y, x + w, y + 14, DaKit.R_OR[3]);
        l.fill(x + 1, y + 1, x + w - 1, y + 13, 0xF0140B0D);
        l.fermer();
        DaKit.inter8(ctx, font, c, x + 5, y + 7, DaKit.CREME, 0);
    }

    /* ================================================================ banc */

    /** Banc : milieu d'une zone cliquable, ou null. */
    public int[] bancZone(String cle) {
        for (Zone z : zones) if (z.cle.equals(cle)) return new int[]{z.x + z.w / 2, z.y + z.h / 2};
        return null;
    }

    /** Banc : un point d'une poignée, à l'écran ({@link Gizmo}). */
    public float[] bancPoignee(int p) { return gizmo.milieu(p); }

    /** Banc : le milieu d'un objet porté, à l'écran. */
    public float[] bancObjet(int i) {
        float[] c = gizmo.contour(objets.get(i).id, objets.get(i).t);
        float[] m = new float[2];
        for (int k = 0; k < c.length; k++) m[k % 2] += c[k] * 2 / c.length;
        return m;
    }

    /** Banc : ce que l'écran règle en ce moment. */
    public String bancEtat() {
        return o.id + " " + o.t.serialize() + " | centre à l'écran " + nombre(gizmo.ecran().x, 2) + " ; " + nombre(gizmo.ecran().y, 2) + " | survol " + survol;
    }
}
