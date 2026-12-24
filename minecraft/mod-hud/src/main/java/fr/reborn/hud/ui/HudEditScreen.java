package fr.reborn.hud.ui;

import com.google.gson.Gson;
import fr.reborn.hud.RebornHudClient;
import fr.reborn.hud.chat.ChatSettingsScreen;
import fr.reborn.hud.config.HudConfig;
import fr.reborn.hud.config.HudConfigSnapshot;
import fr.reborn.hud.config.HudHistory;
import fr.reborn.hud.editor.AlignmentGuides;
import fr.reborn.hud.element.HudElement;
import fr.reborn.hud.element.HudElementBounds;
import fr.reborn.hud.element.HudElementState;
import fr.reborn.hud.menu.Colors;
import fr.reborn.hud.ui.style.FlatRect;
import fr.reborn.hud.ui.style.RebornColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import com.mojang.blaze3d.platform.InputConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Éditeur HUD — DA Reborn : grille shōji très légère sur le jeu, éléments marqués de coins
 * dorés (kanagu), étiquettes en plaques laquées, panneau en paravent byōbu à feuille d'or.
 *
 * <p>Deux zones :
 * <ul>
 *   <li><b>Panneau droit</b> ({@link HudEditSidePanel}), <b>repliable</b> : liste
 *       scrollable des éléments (œil + nom), inspecteur de l'élément sélectionné
 *       (X / Y / taille au clavier), presets nommables, Tout réinitialiser /
 *       Appliquer. Replié, il ne laisse qu'une languette et le canvas récupère
 *       toute la largeur. <b>Lot 3</b> (maquette t2-c) : quand l'élément choisi est à droite (il passerait sous la
 *       carte), le panneau passe au bord gauche et se replie en languette « › » ; il revient à droite (déplié s'il
 *       s'était replié tout seul) quand on choisit un élément ailleurs ({@link #ajusterCote()}).</li>
 *   <li><b>Canvas</b> (à côté du panneau) : boîtes fines draggables (déplacer),
 *       molette = échelle, poignée BR = resize. Plus de grille de points ni de
 *       chrome — juste un voile sombre subtil.</li>
 * </ul>
 *
 * <p>Raccourcis : Ctrl+Z/Y annuler/refaire, flèches = nudge (Shift ×10),
 * Ctrl+E/I export/import config, Ctrl+M paramètres chat, Échap fermer.
 */
public class HudEditScreen extends Screen {

    private static final Logger LOGGER = LoggerFactory.getLogger("reborn-hud/editor");

    private static final int RESIZE_HANDLE_SIZE = 9;
    private static final float SCALE_STEP = 0.05f;

    private final Screen parent;
    private final HudConfig config;
    private final HudEditSidePanel sidePanel;

    private HudElement draggedElement = null;
    private HudElement selectedElement = HudElement.CHAT;
    private final Set<HudElement> selectedElements = EnumSet.of(HudElement.CHAT);
    private int dragOffsetX = 0, dragOffsetY = 0;

    private boolean draggingResize = false;
    private HudElementBounds resizeStartBounds = null;
    private float resizeStartScale = 1.0f;
    /** Écart curseur ↔ coin bas-droit au moment de la saisie de la poignée : sans
     *  lui, le premier pixel de drag faisait sauter l'échelle (la poignée est
     *  centrée SUR le coin, donc dx < largeur au moment du clic). */
    private int resizeGrabDX = 0, resizeGrabDY = 0;

    private final HudHistory history = new HudHistory();
    private HudConfigSnapshot snapshotBeforeAction = null;
    private List<AlignmentGuides.Guide> activeGuides = List.of();

    private EditBox presetNameField;

    // Inspecteur : saisie chiffrée de la position et de la taille de l'élément
    // sélectionné (demande staff : « pouvoir mettre la taille que je veux en
    // écrivant la taille »). La taille est en POURCENT, plus lisible que x0,85.
    private EditBox fieldX, fieldY, fieldScale;
    /** Vrai pendant qu'on recopie la config dans les champs → le responder
     *  ne doit pas ré-appliquer ce qu'il vient de lire (boucle). */
    private boolean syncingFields = false;
    /** Debounce de l'historique : une frappe continue = une seule entrée d'undo. */
    private long lastFieldEditMs = 0L;

    /** Banc des touches : centre du bouton « Personnaliser le viseur » du pied de carte. */
    public int[] debugCentreViseur() {
        int[] r = sidePanel.viseurRect();
        return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    /** Le panneau s'est replié tout seul en passant à gauche : il se rouvre en revenant à droite. */
    private boolean autoReplie = false;

    public HudEditScreen(Screen parent) {
        this(parent, HudElement.CHAT);
    }

    /**
     * Éditeur ouvert sur un élément déjà choisi (lot 3 : Paramètres › Interface › Rappels de touches › « Déplacer »
     * ouvre l'éditeur sur {@link HudElement#RAPPELS}, voir {@code RappelsTouches#ouvrirEditeur}).
     */
    public HudEditScreen(Screen parent, HudElement focus) {
        super(Component.translatable("reborn-hud.screen.title"));
        this.parent = parent;
        this.config = RebornHudClient.config();
        if (focus != null) {
            this.selectedElement = focus;
            this.selectedElements.clear();
            this.selectedElements.add(focus);
        }
        this.sidePanel = new HudEditSidePanel(config, Minecraft.getInstance().font);
        this.sidePanel.setSelectedElement(this.selectedElement);
        this.sidePanel.onClose = this::onClose;
        this.sidePanel.onApply = () -> { config.save(); onClose(); };
        this.sidePanel.onResetAll = () -> { config.resetAll(); config.save(); showToast("HUD réinitialisé"); };
        this.sidePanel.onMutation = () -> history.push(HudConfigSnapshot.capture(config));
        this.sidePanel.onToast = this::showToast;
        this.sidePanel.onSelect = this::selectElement;
        this.sidePanel.onSavePreset = this::savePresetFromField;
        this.sidePanel.onOpenChatSettings = this::openChatSettings;
        this.sidePanel.onOpenCrosshair = () -> Minecraft.getInstance().setScreenAndShow(
            new fr.reborn.hud.crosshair.CrosshairScreen(this));
        this.sidePanel.onResetSelected = this::resetSelectedElement;
        this.sidePanel.onToggleCollapse = () -> {
            autoReplie = false;   // le joueur a choisi lui-même (ajusterCote le remet à vrai après son propre repli)
            sidePanel.layout(this.width, this.height);
            updateWidgetVisibility();
        };
    }

    /**
     * Côté du panneau selon l'élément choisi (lot 3, maquette t2-c) : un élément qui passerait sous la carte posée à
     * droite (rappels, qui parle, musique, scoreboard…) l'envoie au bord gauche, repliée en languette « › » ; un
     * élément ailleurs la ramène à droite, dépliée si elle s'était repliée toute seule. Appelé à l'ouverture, au choix
     * d'un élément et à la fin d'un glissé, jamais pendant (la carte ne saute pas sous la souris). Ne change rien tant
     * que le côté ne change pas : une carte rouverte à gauche par le joueur y reste ouverte.
     */
    private void ajusterCote() {
        if (selectedElement == null || this.width <= 0) return;
        HudElementBounds b = HudElementBounds.currentFor(selectedElement, config.stateOf(selectedElement),
            this.width, this.height);
        int bordCarte = this.width - HudEditSidePanel.WIDTH - HudEditSidePanel.MARGIN * 2;
        // à droite : l'élément passerait sous la carte, et il n'occupe pas déjà tout le bord gauche
        boolean gauche = b.right() > bordCarte && b.x() > HudEditSidePanel.WIDTH + HudEditSidePanel.MARGIN * 2;
        if (gauche == sidePanel.aGauche()) return;
        sidePanel.setAGauche(gauche);
        if (gauche) {
            if (!sidePanel.isCollapsed()) {
                sidePanel.toggleCollapsed();
                autoReplie = true;
            }
        } else if (autoReplie) {
            if (sidePanel.isCollapsed()) sidePanel.toggleCollapsed();
            autoReplie = false;
        }
        sidePanel.layout(this.width, this.height);
        replacerChamps();
        updateWidgetVisibility();
    }

    /** Recale les champs de saisie sur les rects du panneau (après un changement de côté). */
    private void replacerChamps() {
        if (presetNameField != null) {
            int[] r = sidePanel.presetInputRect();
            presetNameField.setX(r[0]);
            presetNameField.setY(r[1]);
        }
        int[][] fr = sidePanel.inspectorFieldRects();
        EditBox[] champs = {fieldX, fieldY, fieldScale};
        for (int i = 0; i < champs.length; i++) {
            if (champs[i] == null) continue;
            champs[i].setX(fr[i][0]);
            champs[i].setY(fr[i][1]);
        }
    }

    @Override
    protected void init() {
        sidePanel.layout(this.width, this.height);
        int[] r = sidePanel.presetInputRect();
        presetNameField = new EditBox(this.font, r[0], r[1], r[2], r[3], Component.literal("Nom du preset…"));
        presetNameField.setBordered(false);
        presetNameField.setMaxLength(24);
        presetNameField.setTextColor(Colors.FOREGROUND);
        this.addRenderableWidget(presetNameField);

        int[][] fr = sidePanel.inspectorFieldRects();
        fieldX = numericField(fr[0], 5, v -> applyPositionField(v, true));
        fieldY = numericField(fr[1], 5, v -> applyPositionField(v, false));
        fieldScale = numericField(fr[2], 3, this::applyScaleField);
        this.addRenderableWidget(fieldX);
        this.addRenderableWidget(fieldY);
        this.addRenderableWidget(fieldScale);

        syncInspectorFields();
        updateWidgetVisibility();
        ajusterCote();
    }

    /** Champ de saisie entier (signe autorisé), appliqué à chaque frappe valide. */
    private EditBox numericField(int[] r, int maxDigits, java.util.function.Consumer<String> onChange) {
        EditBox box = new EditBox(this.font, r[0], r[1], r[2], r[3], Component.empty());
        box.setBordered(false);
        box.setMaxLength(maxDigits + 1);
        box.setTextColor(Colors.FOREGROUND);
        // On accepte l'état intermédiaire "" et "-" pour ne pas bloquer la frappe ;
        // applyXxx ignore simplement ce qui ne parse pas. (EditBox#setFilter n'existe
        // plus en 26.2 — le responder filtre lui-même via isNumericDraft.)
        box.setResponder(v -> {
            if (syncingFields) return;
            if (isNumericDraft(v, maxDigits)) onChange.accept(v);
        });
        return box;
    }

    /** Saisie en cours acceptable : "", "-", ou jusqu'à {@code maxDigits} chiffres. */
    private static boolean isNumericDraft(String v, int maxDigits) {
        int digits = 0;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '-') {
                if (i != 0) return false;
                continue;
            }
            if (c < '0' || c > '9') return false;
            if (++digits > maxDigits) return false;
        }
        return true;
    }

    /** Recopie l'état de l'élément sélectionné dans les champs NON focus. */
    private void syncInspectorFields() {
        if (fieldX == null || selectedElement == null) return;
        HudElementState st = config.stateOf(selectedElement);
        syncingFields = true;
        if (!fieldX.isFocused()) fieldX.setValue(String.valueOf(st.x()));
        if (!fieldY.isFocused()) fieldY.setValue(String.valueOf(st.y()));
        if (!fieldScale.isFocused()) fieldScale.setValue(String.valueOf(Math.round(st.scale() * 100f)));
        syncingFields = false;
    }

    /** Panneau replié → aucun champ de saisie visible ni cliquable. */
    private void updateWidgetVisibility() {
        boolean visible = !sidePanel.isCollapsed();
        for (EditBox box : new EditBox[]{presetNameField, fieldX, fieldY, fieldScale}) {
            if (box == null) continue;
            box.setVisible(visible);
            if (!visible) box.setFocused(false);
        }
    }

    /** Historique debouncé : une rafale de frappes ne crée qu'une entrée d'undo. */
    private void pushFieldHistory() {
        long now = System.currentTimeMillis();
        if (now - lastFieldEditMs > 800L) history.push(HudConfigSnapshot.capture(config));
        lastFieldEditMs = now;
    }

    private void applyPositionField(String raw, boolean isX) {
        if (selectedElement == null) return;
        Integer v = parseIntOrNull(raw);
        if (v == null) return;
        pushFieldHistory();
        HudElementState st = config.stateOf(selectedElement);
        config.setState(selectedElement, isX ? st.withPos(v, st.y()) : st.withPos(st.x(), v));
        config.save();
    }

    /**
     * Taille saisie en pourcent. On <b>épingle le coin haut-gauche</b> : sans ça,
     * l'élément se téléporte en grandissant (l'offset est mesuré depuis l'ancre,
     * qui n'est le coin haut-gauche que pour TOP_LEFT).
     */
    private void applyScaleField(String raw) {
        if (selectedElement == null) return;
        Integer pct = parseIntOrNull(raw);
        // 25 % = plancher de HudElementState ; en dessous c'est une frappe en cours
        // ("1" de "150"), qu'on ignore plutôt que d'écraser la valeur.
        if (pct == null || pct < 25) return;
        pushFieldHistory();
        HudElementState st = config.stateOf(selectedElement);
        HudElementBounds before = HudElementBounds.currentFor(selectedElement, st, this.width, this.height);
        HudElementState scaled = st.withScale(pct / 100f);
        int[] off = HudElementBounds.offsetForTopLeft(
            selectedElement, scaled, this.width, this.height, before.x(), before.y());
        config.setState(selectedElement, scaled.withPos(off[0], off[1]));
        config.save();
    }

    private static Integer parseIntOrNull(String raw) {
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;   // "" ou "-" pendant la frappe
        }
    }

    /** Remet l'élément sélectionné à son placement d'origine (bouton « Réinit. »). */
    private void resetSelectedElement() {
        if (selectedElement == null) return;
        history.push(HudConfigSnapshot.capture(config));
        config.setState(selectedElement, selectedElement.defaultState());
        config.save();
        showToast(selectedElement.displayName() + " réinitialisé");
        ajusterCote();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // Pas de blur vanilla : on veut voir le HUD derrière clairement.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        int editLeft = sidePanel.canvasGauche(), editRight = sidePanel.canvasDroite();

        // 1) Voile sombre subtil + lignes de cordeau très légères (repère d'alignement) : un seul élément GUI.
        LotGui grille = LotGui.ouvrir(ctx);
        grille.fill(editLeft, 0, editRight, this.height, 0x40000000);
        for (int gx = 24; gx < editRight; gx += 24) {
            if (gx >= editLeft) grille.fill(gx, 0, gx + 1, this.height, gx % 120 == 0 ? 0x22F2D08A : 0x10FFF0D2);
        }
        for (int gy = 24; gy < this.height; gy += 24) grille.fill(editLeft, gy, editRight, gy + 1, gy % 120 == 0 ? 0x22F2D08A : 0x10FFF0D2);
        grille.fermer();

        // 1bis) Élément « Escouade » (radio) : des têtes d'exemple pour voir la taille (il est vide en silence).
        HudElementState esc = config.stateOf(HudElement.ESCOUADE);
        if (esc.visible()) {
            HudElementBounds eb = HudElementBounds.currentFor(HudElement.ESCOUADE, esc, this.width, this.height);
            fr.reborn.hud.radio.RadioHud.apercu(ctx, eb.x(), eb.y(), esc.scale());
        }
        // 1ter) Zone d'effets et boussole (GAMEPLAN §4, 19/10) : des effets d'exemple, la bande au cap nord-est.
        HudElementState eff = config.stateOf(HudElement.EFFETS);
        if (eff.visible()) {
            HudElementBounds fb = HudElementBounds.currentFor(HudElement.EFFETS, eff, this.width, this.height);
            fr.reborn.hud.nourriture.EffetsHud.apercu(ctx, fb.x(), fb.y(), eff.scale());
        }
        HudElementState bou = config.stateOf(HudElement.BOUSSOLE);
        if (bou.visible()) {
            HudElementBounds bb = HudElementBounds.currentFor(HudElement.BOUSSOLE, bou, this.width, this.height);
            fr.reborn.hud.boussole.BoussoleHud.apercu(ctx, bb.x(), bb.y(), bou.scale());
        }
        // 1quater) Lecteur OST (lot 2) : le bloc à 100 % sur « Mystère », à sa place en pixels écran.
        HudElementState ost = config.stateOf(HudElement.OST);
        if (ost.visible()) fr.reborn.hud.ost.OstHud.apercu(ctx, ost);
        // 1quinquies) Colonne bas-droite (lot 2) : qui parle (trois lignes, soi en bas) et rappels de touches (lot 3 : le
        // gabarit le plus grand, six lignes de la concentration), vides la plupart du temps comme Escouade.
        HudElementState qui = config.stateOf(HudElement.QUI_PARLE);
        if (qui.visible()) fr.reborn.hud.voice.QuiParleHud.apercu(ctx, qui);
        HudElementState rap = config.stateOf(HudElement.RAPPELS);
        if (rap.visible()) fr.reborn.hud.keybind.RappelsTouches.apercu(ctx, rap);

        // 2) Boîtes HUD (dessinées avant le panneau : le panneau opaque couvre
        //    tout débordement à droite).
        HudElement hovered = elementUnderMouse(mouseX, mouseY);
        for (HudElement e : HudElement.EDITABLE) {
            if (e == draggedElement) continue;
            renderHudBox(ctx, e, hovered == e,
                selectedElements.contains(e) || e == selectedElement, false, mouseX, mouseY);
        }
        if (draggedElement != null) {
            renderHudBox(ctx, draggedElement, false, true, true, mouseX, mouseY);
        }

        // 3) Guides d'alignement pendant un drag-move.
        if (!activeGuides.isEmpty() && draggedElement != null && !draggingResize) {
            AlignmentGuides.renderGuides(ctx, activeGuides, this.width, this.height, this.font);
        }

        // 4) Panneau latéral permanent.
        sidePanel.render(ctx, mouseX, mouseY);

        // 4bis) L'élément sélectionné/dragué situé SOUS le panneau (ex. scoreboard
        //       au bord droit) est redessiné PAR-DESSUS pour rester visible et
        //       saisissable.
        HudElement onTop = draggedElement != null ? draggedElement : selectedElement;
        if (onTop != null) {
            HudElementBounds ob = HudElementBounds.currentFor(onTop, config.stateOf(onTop), this.width, this.height);
            if (sidePanel.chevauche(ob.x(), ob.right())) {
                renderHudBox(ctx, onTop, false, true, draggedElement == onTop, mouseX, mouseY);
            }
        }

        // 5) Champs de l'inspecteur : ils suivent l'élément sélectionné et le drag
        //    en cours (sauf celui qu'on est en train d'éditer au clavier).
        syncInspectorFields();

        // 6) Widgets vanilla (texte des EditBox).
        super.extractRenderState(ctx, mouseX, mouseY, delta);

        // 7) Placeholder du champ preset si vide et non focus.
        if (!sidePanel.isCollapsed() && presetNameField != null
                && presetNameField.getValue().isBlank() && !presetNameField.isFocused()) {
            int[] r = sidePanel.presetInputRect();
            DaKit.inter7(ctx, this.font, DaKit.inter("Nom du preset"), r[0], r[1] + 4, DaKit.INACTIF, 0);
        }

        // 7) Feedback.
        renderLiveCoordsPill(ctx, mouseX, mouseY);
        renderToast(ctx);
    }

    // ─────────── Canvas boxes ───────────

    private void renderHudBox(GuiGraphicsExtractor ctx, HudElement element, boolean hovered, boolean selected,
                              boolean dragging, int mouseX, int mouseY) {
        HudElementState state = config.stateOf(element);
        HudElementBounds b = HudElementBounds.currentFor(element, state, this.width, this.height);
        int bx = b.x(), by = b.y(), bw = b.width(), bh = b.height();
        boolean hidden = !state.visible();
        boolean active = hovered || selected || dragging;

        // Idle : seulement des équerres dorées aux coins — le HUD reste lisible derrière.
        LotGui l = LotGui.ouvrir(ctx);
        if (!active) {
            kanagu(l, bx, by, bw, bh, hidden ? 0x99E26474 : 0x99E6D2AA);
            l.fermer();
            return;
        }

        // Actif : voile doré + équerres pleines ; sélection / drag = trait de cordeau complet.
        int border = hidden ? DaKit.ROUGE_CLAIR : 0xFFF2D08A;
        l.fill(bx, by, bx + bw, by + bh, hidden ? 0x18FF4040 : 0x14F2D08A);
        if (dragging || selected) {
            l.fill(bx, by, bx + bw, by + 1, border); l.fill(bx, by + bh - 1, bx + bw, by + bh, border);
            l.fill(bx, by, bx + 1, by + bh, border); l.fill(bx + bw - 1, by, bx + bw, by + bh, border);
        }
        kanagu(l, bx, by, bw, bh, border);
        l.fermer();

        renderBoxLabel(ctx, element, state, bx, by, bw, bh);

        // Poignée resize BR uniquement sur l'élément sélectionné/dragué.
        if (selected || dragging) {
            int[] h = resizeHandleRect(b);
            if (h != null) DaKit.blit(ctx, EditeurArt.PIECES, h[0] + (h[2] - 7) / 2, h[1] + (h[3] - 7) / 2, 40, 0, 7, 7, 160, 64);
        }
    }

    /**
     * Rect {x,y,w,h} de la poignée de redimensionnement (coin bas-droit), ou
     * {@code null} si la box est trop petite pour en porter une.
     *
     * <p>Une seule définition partagée par le rendu ET le hit-test : elles
     * divergeaient, d'où une poignée visible mais pas saisissable.
     */
    private static int[] resizeHandleRect(HudElementBounds b) {
        if (b.width() < RESIZE_HANDLE_SIZE * 2 || b.height() < RESIZE_HANDLE_SIZE * 2) return null;
        return new int[]{
            b.x() + b.width() - RESIZE_HANDLE_SIZE / 2 - 1,
            b.y() + b.height() - RESIZE_HANDLE_SIZE / 2 - 1,
            RESIZE_HANDLE_SIZE, RESIZE_HANDLE_SIZE
        };
    }

    /**
     * Élément dont la poignée de resize est sous le curseur. On ne teste QUE la
     * sélection : ce sont les seules poignées dessinées. Avant, le hit-test
     * portait sur l'élément survolé — dès qu'une autre box recouvrait le coin
     * (chat / hotbar / cooldowns se chevauchent en bas d'écran), le clic partait
     * en déplacement au lieu du redimensionnement.
     */
    private HudElement resizeHandleUnderMouse(int mx, int my) {
        for (HudElement e : selectedElements) {
            if (onResizeHandle(e, mx, my)) return e;
        }
        return selectedElement != null && onResizeHandle(selectedElement, mx, my) ? selectedElement : null;
    }

    private boolean onResizeHandle(HudElement e, int mx, int my) {
        int[] h = resizeHandleRect(
            HudElementBounds.currentFor(e, config.stateOf(e), this.width, this.height));
        return h != null && inside(mx, my, h[0], h[1], h[2], h[3]);
    }

    /** Démarre un redimensionnement sur {@code element} (poignée déjà validée). */
    private void beginResize(HudElement element, int mouseX, int mouseY) {
        HudElementState state = config.stateOf(element);
        HudElementBounds bounds = HudElementBounds.currentFor(element, state, this.width, this.height);
        snapshotBeforeAction = HudConfigSnapshot.capture(config);
        selectElement(element);
        draggedElement = element;
        draggingResize = true;
        resizeStartBounds = bounds;
        resizeStartScale = state.scale();
        resizeGrabDX = mouseX - bounds.right();
        resizeGrabDY = mouseY - bounds.bottom();
    }

    private void renderBoxLabel(GuiGraphicsExtractor ctx, HudElement element, HudElementState state,
                                int bx, int by, int bw, int bh) {
        String nameS = element.displayName();
        String coordS = state.visible()
            ? String.format("%+d, %+d  x%.2f", state.x(), state.y(), state.scale())
            : "masque";
        var nameC = DaKit.inter(nameS);
        var coordC = DaKit.inter(coordS);
        int nameW = (int) Math.ceil(DaKit.largeur7(this.font, nameC));
        int coordW = (int) Math.ceil(DaKit.largeur7(this.font, coordC));
        int pillW = nameW + coordW + 16;
        int pillH = 11;
        int px = bx;
        int py = by - pillH - 3;
        if (py < 2) py = Math.min(by + bh + 3, this.height - pillH - 2);
        plaque(ctx, px, py, pillW, pillH, 0xF00E0A0C);
        DaKit.inter7(ctx, this.font, nameC, px + 5, py + pillH / 2f, state.visible() ? DaKit.OR_CLAIR : DaKit.ROUGE_CLAIR, 0);
        DaKit.inter7(ctx, this.font, coordC, px + 11 + nameW, py + pillH / 2f, DaKit.CREME_VAL, 0);
    }

    /** Équerres dorées aux coins d'une boîte (8 aplats, dans le lot de la boîte). */
    private static void kanagu(LotGui l, int x, int y, int w, int h, int c) {
        int s = Math.max(3, Math.min(8, Math.min(w, h) / 4));
        l.fill(x, y, x + s, y + 1, c); l.fill(x, y, x + 1, y + s, c);
        l.fill(x + w - s, y, x + w, y + 1, c); l.fill(x + w - 1, y, x + w, y + s, c);
        l.fill(x, y + h - 1, x + s, y + h, c); l.fill(x, y + h - s, x + 1, y + h, c);
        l.fill(x + w - s, y + h - 1, x + w, y + h, c); l.fill(x + w - 1, y + h - s, x + w, y + h, c);
    }

    /** Petite plaque laquée à liseré d'or (étiquettes, notifications) : un seul élément GUI. */
    private static void plaque(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int fond) {
        LotGui l = LotGui.ouvrir(ctx);
        l.fill(x + 1, y + 2, x + w + 1, y + h + 2, (fond >>> 24) / 2 << 24);
        l.fill(x, y, x + w, y + h, fond);
        l.fill(x, y, x + w, y + 1, 0xFFD9A95E); l.fill(x, y + h - 1, x + w, y + h, 0xFF8E6A30);
        l.fill(x, y, x + 1, y + h, 0xFFD9A95E); l.fill(x + w - 1, y, x + w, y + h, 0xFF8E6A30);
        l.fermer();
    }

    private HudElement elementUnderMouse(int mouseX, int mouseY) {
        if (sidePanel.occupe(mouseX)) return null; // zone panneau
        if (draggedElement != null) return draggedElement;
        HudElement[] values = HudElement.EDITABLE;
        for (int i = values.length - 1; i >= 0; i--) {
            HudElement e = values[i];
            HudElementBounds b = HudElementBounds.currentFor(e, config.stateOf(e), this.width, this.height);
            if (b.contains(mouseX, mouseY)) return e;
        }
        return null;
    }

    /**
     * Permet de saisir (drag) l'élément SÉLECTIONNÉ quand sa box déborde SOUS le
     * panneau (ex. scoreboard au bord droit). Ne se déclenche que dans ce cas —
     * n'interfère pas avec les clics normaux du panneau pour les autres éléments.
     */
    private boolean reborn$tryDragSelectedUnderPanel(int mouseX, int mouseY) {
        if (selectedElement == null) return false;
        HudElementBounds b = HudElementBounds.currentFor(
            selectedElement, config.stateOf(selectedElement), this.width, this.height);
        if (!sidePanel.chevauche(b.x(), b.right())) return false; // pas sous le panneau
        // Poignée d'abord : elle est dessinée sur le coin, donc souvent pile sous
        // le panneau pour un élément ancré à droite.
        if (onResizeHandle(selectedElement, mouseX, mouseY)) {
            beginResize(selectedElement, mouseX, mouseY);
            return true;
        }
        if (!b.contains(mouseX, mouseY)) return false;
        snapshotBeforeAction = HudConfigSnapshot.capture(config);
        draggedElement = selectedElement;
        draggingResize = false;
        dragOffsetX = mouseX - b.x();
        dragOffsetY = mouseY - b.y();
        return true;
    }

    // ─────────── Mouse ───────────

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        boolean inPanel = sidePanel.occupe(mouseX);

        // Panneau : clic droit = suppr preset, clic gauche = hit targets.
        if (inPanel) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) { sidePanel.handleRightClick(mouseX, mouseY); return true; }
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                if (super.mouseClicked(event, doubleClick)) return true; // EditBox focus
                // Élément sélectionné situé SOUS le panneau (ex. scoreboard) →
                // priorité au drag de sa box (sinon impossible à saisir).
                if (reborn$tryDragSelectedUnderPanel((int) mouseX, (int) mouseY)) return true;
                sidePanel.handleClick(mouseX, mouseY);
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        if (button != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick);
        if (super.mouseClicked(event, doubleClick)) return true;

        // Canvas : défocus les champs de saisie au clic hors panneau.
        clearFieldFocus();

        // Poignée resize BR : prioritaire sur tout le reste, et testée sur la
        // SÉLECTION (seules poignées dessinées) plutôt que sur la box survolée.
        HudElement handleTarget = resizeHandleUnderMouse((int) mouseX, (int) mouseY);
        if (handleTarget != null) {
            beginResize(handleTarget, (int) mouseX, (int) mouseY);
            return true;
        }

        HudElement element = elementUnderMouse((int) mouseX, (int) mouseY);
        if (element == null) return false;

        HudElementBounds bounds = HudElementBounds.currentFor(
            element, config.stateOf(element), this.width, this.height);

        // Shift+clic = multi-sélection.
        if (rebornHasShiftDown()) {
            if (selectedElements.contains(element)) {
                selectedElements.remove(element);
                if (!selectedElements.isEmpty()) selectedElement = selectedElements.iterator().next();
            } else {
                selectedElements.add(element);
                selectedElement = element;
            }
            sidePanel.setSelectedElement(selectedElement);
            return true;
        }

        // Clic simple : si l'élément saisi fait DÉJÀ partie d'une multi-sélection, on
        // GARDE le groupe (drag groupé) ; sinon sélection unique. Sans ça, le clic de
        // saisie vidait la sélection (selectElement) → groupe impossible à déplacer.
        snapshotBeforeAction = HudConfigSnapshot.capture(config);
        if (selectedElements.size() > 1 && selectedElements.contains(element)) {
            selectedElement = element;                 // ancre du drag, sans vider le groupe
            sidePanel.setSelectedElement(element);
        } else {
            selectElement(element);                    // sélection unique
        }
        draggedElement = element;
        draggingResize = false;
        dragOffsetX = (int) (mouseX - bounds.x());
        dragOffsetY = (int) (mouseY - bounds.y());
        return true;
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double mouseX = event.x(), mouseY = event.y();
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || draggedElement == null) return super.mouseDragged(event, dx, dy);
        HudElementState state = config.stateOf(draggedElement);

        if (draggingResize) {
            // On raisonne sur le point saisi (curseur - écart au coin), pas sur le
            // curseur brut : sinon l'échelle sautait dès le 1er pixel de drag.
            int dxFromTL = (int) mouseX - resizeGrabDX - resizeStartBounds.x();
            int dyFromTL = (int) mouseY - resizeGrabDY - resizeStartBounds.y();
            int origW = Math.max(8, resizeStartBounds.width());
            int origH = Math.max(8, resizeStartBounds.height());
            float ratio = Math.max(dxFromTL / (float) origW, dyFromTL / (float) origH);
            HudElementState scaled = state.withScale(Math.max(0.05f, ratio) * resizeStartScale);
            // Le coin haut-gauche reste où il est : un resize ne doit jamais
            // déplacer l'élément, quel que soit son anchor.
            int[] off = HudElementBounds.offsetForTopLeft(draggedElement, scaled,
                this.width, this.height, resizeStartBounds.x(), resizeStartBounds.y());
            config.setState(draggedElement, scaled.withPos(off[0], off[1]));
            return true;
        }

        int targetX = (int) (mouseX - dragOffsetX);
        int targetY = (int) (mouseY - dragOffsetY);
        HudElementBounds curBounds = HudElementBounds.currentFor(draggedElement, state, this.width, this.height);
        AlignmentGuides.SnapResult snap = AlignmentGuides.compute(
            targetX, targetY, curBounds.width(), curBounds.height(), draggedElement,
            e -> HudElementBounds.currentFor(e, config.stateOf(e), this.width, this.height),
            this.width, this.height, rebornHasShiftDown());
        this.activeGuides = snap.guides();

        // Offset mesuré depuis l'ANCRE et à l'échelle courante : soustraire
        // vanilla.x() marchait par hasard à l'échelle 1 et faisait glisser la box
        // sous le curseur dès qu'elle était scalée (Vitals, Cooldowns, Endurance
        // le sont par défaut).
        int[] newOffset = HudElementBounds.offsetForTopLeft(
            draggedElement, state, this.width, this.height, snap.newX(), snap.newY());
        int newOffsetX = newOffset[0];
        int newOffsetY = newOffset[1];
        int deltaX = newOffsetX - state.x();
        int deltaY = newOffsetY - state.y();
        if (selectedElements.size() > 1 && selectedElements.contains(draggedElement)) {
            for (HudElement e : selectedElements) {
                config.setState(e, config.stateOf(e).withDelta(deltaX, deltaY));
            }
        } else {
            config.setState(draggedElement, state.withPos(newOffsetX, newOffsetY));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && draggedElement != null) {
            config.save();
            if (snapshotBeforeAction != null) { history.push(snapshotBeforeAction); snapshotBeforeAction = null; }
            draggedElement = null;
            draggingResize = false;
            activeGuides = List.of();
            ajusterCote();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double hAmount, double vAmount) {
        // Molette au-dessus de la liste d'éléments = défilement de la liste.
        if (sidePanel.handleScroll(mouseX, mouseY, vAmount)) return true;
        HudElement element = elementUnderMouse((int) mouseX, (int) mouseY);
        if (element == null) return super.mouseScrolled(mouseX, mouseY, hAmount, vAmount);
        history.push(HudConfigSnapshot.capture(config));
        HudElementState state = config.stateOf(element);
        config.setState(element, state.withScale(state.scale() + (float) vAmount * SCALE_STEP));
        config.save();
        return true;
    }

    // ─────────── Keyboard ───────────

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key();

        // Champ preset focus : Entrée = enregistrer, sinon laisse la saisie.
        if (presetNameField != null && presetNameField.isFocused()) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                savePresetFromField();
                return true;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) { presetNameField.setFocused(false); return true; }
            return super.keyPressed(event);
        }

        // Champ numérique de l'inspecteur focus : la saisie prime (sinon les
        // flèches nudgeraient l'élément au lieu de déplacer le curseur de texte).
        EditBox numeric = focusedNumericField();
        if (numeric != null) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER
                    || keyCode == InputConstants.KEY_ESCAPE) {
                numeric.setFocused(false);
                syncInspectorFields();
                return true;
            }
            return super.keyPressed(event);
        }

        if (rebornHasCtrlDown()) {
            if (keyCode == InputConstants.KEY_Z || keyCode == InputConstants.KEY_W) {
                HudConfigSnapshot prev = history.undo(HudConfigSnapshot.capture(config));
                if (prev != null) { prev.applyTo(config); showToast("Annulé (" + history.undoDepth() + " restants)"); }
                else showToast("Rien à annuler");
                return true;
            }
            if (keyCode == InputConstants.KEY_Y) {
                HudConfigSnapshot next = history.redo(HudConfigSnapshot.capture(config));
                if (next != null) { next.applyTo(config); showToast("Refait"); }
                else showToast("Rien à refaire");
                return true;
            }
            if (keyCode == InputConstants.KEY_E) { exportConfigToClipboard(); return true; }
            if (keyCode == InputConstants.KEY_I) { importConfigFromClipboard(); return true; }
            if (keyCode == InputConstants.KEY_M) { openChatSettings(); return true; }
        }

        if (keyCode == InputConstants.KEY_F1) {
            Minecraft.getInstance().setScreenAndShow(new HudHelpScreen(this));
            return true;
        }

        // Flèches = nudge l'élément sélectionné (Shift ×10).
        if (selectedElement != null) {
            int step = rebornHasShiftDown() ? 10 : 1;
            int dx = 0, dy = 0;
            switch (keyCode) {
                case InputConstants.KEY_LEFT  -> dx = -step;
                case InputConstants.KEY_RIGHT -> dx =  step;
                case InputConstants.KEY_UP    -> dy = -step;
                case InputConstants.KEY_DOWN  -> dy =  step;
            }
            if (dx != 0 || dy != 0) {
                history.push(HudConfigSnapshot.capture(config));
                if (selectedElements.size() > 1) {
                    for (HudElement e : selectedElements) config.setState(e, config.stateOf(e).withDelta(dx, dy));
                } else {
                    config.setState(selectedElement, config.stateOf(selectedElement).withDelta(dx, dy));
                }
                config.save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    /** Champ numérique de l'inspecteur actuellement focus, ou {@code null}. */
    private EditBox focusedNumericField() {
        for (EditBox box : new EditBox[]{fieldX, fieldY, fieldScale}) {
            if (box != null && box.isFocused()) return box;
        }
        return null;
    }

    private void clearFieldFocus() {
        for (EditBox box : new EditBox[]{presetNameField, fieldX, fieldY, fieldScale}) {
            if (box != null) box.setFocused(false);
        }
    }

    private static boolean rebornHasShiftDown() {
        com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
            || com.mojang.blaze3d.platform.InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    private static boolean rebornHasCtrlDown() {
        com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
            || com.mojang.blaze3d.platform.InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    // ─────────── Actions ───────────

    public void openChatSettings() {
        Minecraft.getInstance().setScreenAndShow(new ChatSettingsScreen(this));
    }

    /** Banc d'essai (REBORN_RADIO_DEBUG) : sélectionne un élément comme un clic dans la liste. */
    public void debugSelectionner(HudElement element) {
        selectElement(element);
    }

    /** Banc d'essai (REBORN_FEATURE_PREVIEW) : replie ou déplie le panneau, comme sa languette (élément au bord droit). */
    public void debugReplier(boolean replie) {
        if (sidePanel.isCollapsed() != replie) sidePanel.toggleCollapsed();
    }

    private void selectElement(HudElement element) {
        this.selectedElement = element;
        this.selectedElements.clear();
        this.selectedElements.add(element);
        this.sidePanel.setSelectedElement(element);
        // Sinon la frappe en cours s'appliquerait au NOUVEL élément sélectionné.
        clearFieldFocus();
        syncInspectorFields();
        ajusterCote();
    }

    private void savePresetFromField() {
        String name = presetNameField == null ? "" : presetNameField.getValue().trim();
        if (name.isBlank()) { showToast("Nomme d'abord le preset"); return; }
        history.push(HudConfigSnapshot.capture(config));
        config.saveAsNewPreset(name);
        presetNameField.setValue("");
        presetNameField.setFocused(false);
        showToast("Preset « " + name + " » enregistré");
    }

    private void exportConfigToClipboard() {
        try {
            HudConfigSnapshot snap = HudConfigSnapshot.capture(config);
            String json = new Gson().toJson(snap);
            String encoded = "reborn-hud-v1:" + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            Minecraft.getInstance().keyboardHandler.setClipboard(encoded);
            java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir().resolve("reborn-hud-exports");
            java.nio.file.Files.createDirectories(dir);
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date());
            java.nio.file.Files.writeString(dir.resolve("export-" + stamp + ".json"), json);
            showToast("Exporté · presse-papier + fichier ✓");
        } catch (java.io.IOException | RuntimeException e) {
            LOGGER.warn("export config echec : {}", e.getMessage());
            showToast("Échec export : " + e.getMessage());
        }
    }

    private void importConfigFromClipboard() {
        try {
            String content = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (content == null || content.isBlank() || !content.startsWith("reborn-hud-v1:")) {
                showToast("Presse-papier vide ou format invalide");
                return;
            }
            String b64 = content.substring("reborn-hud-v1:".length()).trim();
            String json = new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
            HudConfigSnapshot snap = new Gson().fromJson(json, HudConfigSnapshot.class);
            if (snap == null) { showToast("Config vide ou invalide"); return; }
            history.push(HudConfigSnapshot.capture(config));
            snap.applyTo(config);
            showToast("Importé ✓ (Ctrl+Z pour annuler)");
        } catch (RuntimeException e) {
            LOGGER.warn("import config echec : {}", e.getMessage());
            showToast("Échec import : " + e.getMessage());
        }
    }

    // ─────────── Toast + live coords ───────────

    private String toastText = null;
    private long toastShownAtMs = 0L;
    private static final long TOAST_DURATION_MS = 2400, TOAST_FADE_IN_MS = 180, TOAST_FADE_OUT_MS = 400;

    private void showToast(String text) {
        this.toastText = text;
        this.toastShownAtMs = System.currentTimeMillis();
    }

    private void renderToast(GuiGraphicsExtractor ctx) {
        if (toastText == null) return;
        long age = System.currentTimeMillis() - toastShownAtMs;
        if (age > TOAST_DURATION_MS) { toastText = null; return; }
        float opacity = age < TOAST_FADE_IN_MS ? age / (float) TOAST_FADE_IN_MS
            : age > TOAST_DURATION_MS - TOAST_FADE_OUT_MS ? (TOAST_DURATION_MS - age) / (float) TOAST_FADE_OUT_MS
            : 1f;
        int alpha = (int) (opacity * 255);
        var c = DaKit.inter(toastText);
        int pillW = (int) Math.ceil(DaKit.largeur8(this.font, c)) + 20, pillH = 16;
        int pillX = (sidePanel.canvasGauche() + sidePanel.canvasDroite() - pillW) / 2;
        int pillY = this.height - 40;
        if (alpha > 8) plaque(ctx, pillX, pillY, pillW, pillH, DaKit.alpha(0xF00E0A0C, opacity));
        DaKit.inter8(ctx, this.font, c, pillX + pillW / 2f, pillY + pillH / 2f, DaKit.alpha(DaKit.CREME, opacity), 1);
    }

    private void renderLiveCoordsPill(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        if (draggedElement == null || draggingResize) return;
        HudElementState state = config.stateOf(draggedElement);
        String raw = String.format("%+d, %+d", state.x(), state.y());
        if (selectedElements.size() > 1) raw = "(" + selectedElements.size() + ") " + raw;
        var c = DaKit.inter(raw);
        int w = (int) Math.ceil(DaKit.largeur7(this.font, c)) + 12, h = 11;
        int x = mouseX + 14, y = mouseY + 14;
        if (x + w > this.width - 4) x = mouseX - w - 14;
        if (y + h > this.height - 4) y = mouseY - h - 14;
        plaque(ctx, x, y, w, h, 0xF00E0A0C);
        DaKit.inter7(ctx, this.font, c, x + w / 2f, y + h / 2f, DaKit.OR_CLAIR, 1);
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
