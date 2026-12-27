package fr.reborn.affinite.scene;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.affinite.Canal;
import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import fr.reborn.affinite.mixin.HudAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.Set;

import static fr.reborn.affinite.scene.Toile.*;

/**
 * L'interface de l'élève, réduite au plus utile : une jauge pour le chakra, le parchemin des signes, une touche et une rangée de pas
 * pour la flamme, la carte de fin. La touche de saut ou le clic pour le chakra et le feu ; la souris pour l'eau, la terre et le vent ; les touches de marche
 * pour la foudre. Fermé pendant les mudras.
 */
public final class EcranAffinite extends Screen {

    private static final Identifier JAUGE = tex("gui/jauge"), PERLE = tex("gui/perle"), TOUCHE = tex("gui/touche"), PAS = tex("gui/pas"), CARTE = tex("gui/carte"),
        PAPIER = tex("gui/papier"), BAGUETTE = tex("gui/baguette"), MAINS = tex("gui/mains");
    /** Les douze signes, dans l'ordre de ShinobiCore. */
    private static final String[] SIGNES = {"Rat", "Buffle", "Tigre", "Lièvre", "Dragon", "Serpent", "Cheval", "Bélier", "Singe", "Coq", "Chien", "Sanglier"};
    private static final java.util.Map<String, String> NOMS = java.util.Map.of("katon", "Katon", "suiton", "Suiton", "raiton", "Raiton", "doton", "Doton", "futon", "Fūton");
    private static final int BON = 0xFFF2D59A, MAUVAIS = 0xFFE07A5C;

    private final Toile t = new Toile();
    private final Set<Integer> tenues = new HashSet<>();
    private Eleve moi;
    private boolean cede, bas, quitte;
    /** Le HUD était-il déjà masqué (F1) avant l'épreuve ? */
    private Boolean masque;
    /** Le premier Échap d'une vraie séance prévient ; le second abandonne. */
    private static final long REFLEXION = 3500;
    private long echapLe;
    private int viseX = Integer.MIN_VALUE, viseY;
    /** L'aiguille de la jauge, qui glisse vers sa place. */
    private float zoneVue = -1;
    private long appuiLe, viseLe;

    public EcranAffinite(Eleve e) {
        super(Component.literal("Affinité"));
        moi = e;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        t.mesurer();
        if (masque == null) masque = hud().affinite$cache();
        hud().affinite$cacher(true);
    }

    private HudAccessor hud() { return (HudAccessor) (Object) minecraft.gui.hud; }

    public void reprendre(Eleve e) {
        moi = e;
        bas = false;
        zoneVue = -1;
    }

    /** Fermé par l'épreuve elle-même : l'exercice continue sans écran, ou il est déjà fini. */
    public static void ceder(Minecraft mc) {
        if (!(mc.gui.screen() instanceof EcranAffinite e)) return;
        e.cede = true;
        e.onClose();
    }

    @Override
    public void removed() {
        hud().affinite$cacher(masque != null && masque);
        if (quitte) {
            Canal.geste("ferme");
            Eleve.fermer(moi.id);
            CameraAffinite.INSTANCE.fermer(minecraft);
        } else if (!cede && bas) {
            // Un autre écran s'est ouvert sans que l'élève l'ait voulu : rien n'est perdu, il relâche et l'épreuve revient juste après.
            bas = false;
            if (moi.phase == Regles.Phase.CHAKRA || moi.phase == Regles.Phase.EPREUVE) agir(Epreuves.LACHE, 0, 0);
        }
        super.removed();
    }

    /* ================================================================ la commande */

    private void presser(java.util.function.Predicate<KeyMapping> est, boolean b) {
        var o = minecraft.options;
        if (moi.nature != null && moi.phase == Regles.Phase.EPREUVE) {
            if (est.test(o.keyJump)) {
                bas = b;
                if (moi.element.equals("doton")) agir(b ? Epreuves.TIENT : Epreuves.LACHE, 0, 0);
            } else if (est.test(o.keyAttack)) {
                if (moi.element.equals("doton")) agir(b ? Epreuves.PREND : Epreuves.POSE, 0, 0);
            } else if (b && moi.element.equals("raiton")) {
                KeyMapping[] l = {o.keyUp, o.keyLeft, o.keyDown, o.keyRight};
                for (int i = 0; i < 4; i++) if (est.test(l[i])) agir(Epreuves.HAUT + i, 0, 0);
            }
            return;
        }
        if (!est.test(o.keyJump) && !est.test(o.keyAttack) || b == bas) return;
        bas = b;
        if (b) appuiLe = System.currentTimeMillis();
        if (moi.phase != Regles.Phase.CHAKRA && moi.phase != Regles.Phase.EPREUVE || moi.finLe > 0) return;
        agir(b ? Epreuves.TIENT : Epreuves.LACHE, 0, 0);
    }

    /** Le geste part au serveur, et se joue ici tout de suite. */
    private void agir(int g, int x, int y) {
        if (moi.finLe > 0 || !moi.prete) return;
        long quand = moi.temps(System.currentTimeMillis());
        if (g == Epreuves.POINT) Canal.geste("appui", "phase", moi.phase.ordinal(), "t", quand, "g", g, "x", x, "y", y);
        else Canal.geste("appui", "phase", moi.phase.ordinal(), "t", quand, "g", g);
        moi.agir(quand, g, x, y);
    }

    /** Vingt-cinq fois par seconde, où la souris se pose dans le plan de l'épreuve. */
    private void viser(long now) {
        if (moi.phase != Regles.Phase.EPREUVE || moi.nature == null || moi.element.equals("raiton") || now - viseLe < 40) return;
        viseLe = now;
        var w = minecraft.getWindow();
        var m = minecraft.mouseHandler;
        double[] p = CameraAffinite.INSTANCE.viser(m.xpos() / w.getScreenWidth() * 2 - 1, 1 - m.ypos() / w.getScreenHeight() * 2);
        int x = (int) Math.round(Math.clamp(p[0], -4, 4) * 1000), y = (int) Math.round(Math.clamp(p[1], -4, 4) * 1000);
        // Le moteur garde le dernier point : immobile, la souris n'a rien à dire.
        if (x == viseX && y == viseY && moi.epreuve.vise) return;
        viseX = x;
        viseY = y;
        agir(Epreuves.POINT, x, y);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent ev, boolean dbl) {
        presser(k -> k.matchesMouse(ev), true);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent ev) {
        presser(k -> k.matchesMouse(ev), false);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent ev) {
        if (!tenues.add(ev.key())) return true;                     // la répétition du clavier n'est pas un appui, Échap compris
        if (ev.key() == InputConstants.KEY_ESCAPE) {
            long now = System.currentTimeMillis();
            if (!moi.seance.isEmpty() && moi.phase != Regles.Phase.BILAN && now - echapLe > REFLEXION) {
                echapLe = now;
                return true;
            }
            quitte = true;
            onClose();
            return true;
        }
        presser(k -> k.matches(ev), true);
        if (ev.key() == InputConstants.KEY_R && moi.seance.isEmpty() && moi.phase == Regles.Phase.BILAN && System.currentTimeMillis() - moi.phaseLe > 900) Canal.geste("rejoue");
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent ev) {
        tenues.remove(ev.key());
        presser(k -> k.matches(ev), false);
        return true;
    }

    private String nomTouche() { return minecraft.options.keyJump.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT); }

    /* ================================================================ dessin */

    @Override public void extractBackground(GuiGraphicsExtractor c, int x, int y, float d) {}

    @Override
    public void extractRenderState(GuiGraphicsExtractor c, int x, int y, float d) {
        long now = System.currentTimeMillis();
        viser(now);
        t.debut(c, font);
        // Un voile léger en haut et en bas, pour asseoir l'image et les textes.
        t.degrade(0, 0, t.w, 54, 0x66000000, 0);
        t.degrade(0, t.h - 110, t.w, t.h, 0, 0x8C000000);
        switch (moi.phase) {
            case CHAKRA -> chakra(now);
            case PARCHEMIN -> parchemin(now);
            case EPREUVE -> epreuve(now);
            case BILAN -> bilan(now);
            case MUDRAS -> { }
        }
        if (moi.phase != Regles.Phase.BILAN) prevenir(now);
        t.fin();
    }

    /** Après un premier Échap : ce que coûterait le second. */
    private void prevenir(long now) {
        float a = part(now - echapLe, 0, 120) * (1 - part(now - echapLe, REFLEXION - 300, REFLEXION));
        if (a <= 0) return;
        String n = "ÉCHAP", quoi = "encore une fois pour abandonner : la séance sera perdue";
        float l = Math.max(24, t.largeur(n, 9, true) + 16), tout = l + 8 + t.largeur(quoi, 11, false), x = t.w / 2f - tout / 2, y = Math.round(t.h * 0.24f);
        t.rect(x - 8, y - 6, x + tout + 8, y + 28, alpha(NOIR, 0.62f * a));
        touche(n, x, y, false, a);
        t.pose(quoi, x + l + 8, y + 5, 11, alpha(MAUVAIS, a), false, 0);
    }

    /** Le nom de l'étape, quelques secondes. */
    private void annonce(String titre, String quoi, long age) {
        float a = part(age, 200, 700) * (1 - part(age, 3400, 4200));
        if (a <= 0) return;
        float y = t.h * 0.055f - 6 * (1 - doux(part(age, 200, 900)));
        t.titre(titre, t.w / 2f, y, 2, alpha(OR_CLAIR, a));
        t.pose(quoi, t.w / 2f, y + 22, 11, alpha(CREME, a), false, 0.5f);
    }

    /** Une touche dessinée, enfoncée ou non ; rend sa largeur. */
    private float touche(String nom, float x, float y, boolean enfoncee, float a) {
        float l = Math.max(24, t.largeur(nom, 9, true) + 16);
        int teinte = alpha(0xFFFFFFFF, a), u = enfoncee ? 24 : 0, m = Math.round(l) - 12;
        t.image(TOUCHE, x, y, u, 0, 6, 22, 48, 22, teinte);
        for (int i = 0; i < m; i += 12) t.image(TOUCHE, x + 6 + i, y, u + 6, 0, Math.min(12, m - i), 22, 48, 22, teinte);
        t.image(TOUCHE, x + 6 + m, y, u + 18, 0, 6, 22, 48, 22, teinte);
        t.texte(nom, x + (12 + m) / 2f, y + (enfoncee ? 7 : 5), 9, alpha(ENCRE, a), true, 0.5f);
        return 12 + m;
    }

    /** « [ESPACE] ce qu'elle fait », centré. */
    private void consigne(String quoi, float y, boolean enfoncee, float a) { consigne(nomTouche(), quoi, y, enfoncee, a); }

    private void consigne(String n, String quoi, float y, boolean enfoncee, float a) {
        if (a <= 0.02f) return;
        float l = Math.max(24, t.largeur(n, 9, true) + 16), tout = l + 8 + t.largeur(quoi, 11, false), x = t.w / 2f - tout / 2;
        touche(n, x, y, enfoncee, a);
        t.pose(quoi, x + l + 8, y + 5, 11, alpha(CREME, a), false, 0);
    }

    /* ---------------------------------------------------------------- 1. le chakra */

    private void chakra(long now) {
        long age = moi.temps(now);
        Regles.Flux f = moi.flux;
        // Pendant les signes, plus d'écran : c'est ici qu'il apprend ce qui l'attend.
        if (moi.finLe > 0 && moi.finOk && !moi.seance.isEmpty()) {
            long s = now - moi.finLe;
            t.pose("Maintenant, compose les signes : de mémoire, dans l'ordre", t.w / 2f, t.h - 40, 12, alpha(OR_CLAIR, part(s, 250, 550)), true, 0.5f);
        }
        annonce("Canaliser", moi.aide ? "Ton maître te guide : la zone d'or est plus large" : "Garde ton chakra dans la zone d'or", age);
        float a = part(age, 300, 900) * (moi.finLe > 0 ? 1 - part(now - moi.finLe, 500, 900) : 1), x = Math.round(t.w / 2f + t.h * 0.36f), y = Math.round(t.h / 2f - 74);
        if (a <= 0) return;
        t.image(JAUGE, x, y, 0, 0, 26, 168, 26, 168, alpha(0xFFFFFFFF, a));
        // Le creux : 134 pixels de course, le bas à y + 151.
        float bas0 = y + 151, course = 133, e = (float) f.ecart();
        float m = (float) f.milieu();
        zoneVue = zoneVue < 0 ? m : zoneVue + (m - zoneVue) * 0.5f;
        float z0 = bas0 - (float) (zoneVue + f.zone() / 2) * course, z1 = bas0 - (float) (zoneVue - f.zone() / 2) * course;
        boolean dedans = Math.abs(e) <= 1;
        int teinte = 0xFF000000 | moi.teinte((float) f.acquis);
        // Le chakra monte dans le tube.
        float niveau = bas0 - (float) f.flux * course;
        t.degrade(x + 9, niveau, x + 17, bas0 + 1, alpha(teinte, 0.75f * a), alpha(melange(teinte, NOIR, 0.7f), 0.8f * a));
        // La zone d'or, plus vive quand on y est ; elle se remplit de gauche à droite avec ce qui est acquis.
        float vif = dedans ? 0.55f + 0.15f * (float) Math.sin(now * 0.008) : 0.25f;
        t.rect(x + 9, z0, x + 17, z1, alpha(OR, vif * a));
        t.rect(x + 7, z0, x + 19, z0 + 1, alpha(OR_CLAIR, a));
        t.rect(x + 7, z1 - 1, x + 19, z1, alpha(OR_CLAIR, a));
        t.rect(x + 7, z0, x + 8, z1, alpha(OR, a));
        t.rect(x + 18, z0, x + 19, z1, alpha(OR, a));
        int im = (int) (now / 110 % 4);
        t.image(PERLE, x + 5, Math.round(niveau) - 8, im * 16, 0, 16, 16, 64, 16, alpha(melange(teinte, 0xFFFFFFFF, 0.25f), a));
        // Ce qui est acquis : un filet d'or le long de la jauge.
        t.rect(x + 30, y + 15, x + 33, y + 153, alpha(NOIR, 0.75f * a));
        float plein = (float) Math.min(1, f.acquis) * 136;
        t.rect(x + 31, y + 152 - plein, x + 32, y + 152, alpha(dedans ? OR_CLAIR : OR, a));
        String mot = moi.finLe > 0 ? moi.finOk ? "Maîtrisé" : "Perdu" : age < 1200 ? "" : dedans ? "Stable" : e < 0 ? "Plus fort" : "Doucement";
        float danger = (float) (f.dehors / f.permis());
        int col = moi.finLe > 0 ? moi.finOk ? BON : MAUVAIS : dedans ? BON : melange(CREME, MAUVAIS, danger * 1.4f);
        t.pose(mot, x + 40, Math.clamp(niveau - 6, y + 14, y + 144), 11, alpha(col, a), true, 0);
        // Hors de la zone trop longtemps : le filet rougit et se vide.
        if (danger > 0.02f && moi.finLe == 0) {
            float reste = 136 * (1 - Math.min(1, danger));
            t.rect(x - 7, y + 15, x - 4, y + 153, alpha(NOIR, 0.75f * a));
            t.rect(x - 6, y + 152 - reste, x - 5, y + 152, alpha(melange(OR, ROUGE, danger * 2), a));
        }
        consigne("tenue, ton chakra monte ; lâchée, il redescend", t.h - 44, bas, a * (1 - part(age, 9000, 10000)));
    }

    /* ---------------------------------------------------------------- 2. le parchemin */

    private void parchemin(long now) {
        long age = now - moi.phaseLe, duree = Regles.lecture(moi.rang);
        int n = moi.suite.length;
        float ouvre = doux(part(age, 100, 750)) * (1 - doux(part(age, duree - 380, duree - 40))), a = part(age, 0, 200) * (1 - part(age, duree - 120, duree));
        float l = Math.min(340, 28 + n * 52), demi = Math.round(l / 2 * ouvre), cx = Math.round(t.w / 2f), y = Math.round(t.h * 0.66f);
        int blanc = alpha(0xFFFFFFFF, a);
        t.rect(cx - demi - 3, y + 6, cx + demi + 6, y + 108, alpha(NOIR, 0.35f * a));
        t.image(PAPIER, cx - demi, y, 170 - demi, 0, Math.round(demi * 2), 104, 340, 104, blanc);
        float pas = (l - 20) / n;
        for (int i = 0; i < n; i++) {
            float mx = cx - l / 2 + 10 + pas * (i + 0.5f), vu = a * part(age, 600 + i * 170, 850 + i * 170);
            if (Math.abs(mx - cx) + 20 > demi) continue;
            t.image(MAINS, mx - 24, y + 21, moi.suite[i] * 48, 0, 48, 48, 576, 48, alpha(0xFFFFFFFF, vu));
            t.texte(SIGNES[moi.suite[i]], mx, y + 74, 9, alpha(ENCRE, vu), true, 0.5f);
            if (i < n - 1) t.rect(mx + pas / 2 - 0.5f, y + 30, mx + pas / 2 + 0.5f, y + 80, alpha(0xFFB09468, vu * 0.6f));
        }
        t.image(BAGUETTE, cx - demi - 9, y - 10, 0, 0, 14, 124, 14, 124, blanc);
        t.image(BAGUETTE, cx + demi - 5, y - 10, 0, 0, 14, 124, 14, 124, blanc);
        annonce("Composer", "Retiens la suite, puis fais les signes", age);
    }

    /* ---------------------------------------------------------------- 3. la flamme */

    private void epreuve(long now) {
        long age = moi.temps(now);
        Epreuves.Epreuve f = moi.epreuve;
        switch (moi.element) {
            case "suiton" -> annonce("La crête de l'onde", "Rassemble l'eau, puis reste sur la crête blanche", age);
            case "raiton" -> annonce("La charge captive", "Elle cherche à fuir : rattrape-la de son côté", age);
            case "doton" -> annonce("Le poids des pierres", "Porte chaque pierre à sa place", age);
            case "futon" -> annonce("Le fil du vent", "Emmène le vent de feuille en feuille, sans le brusquer", age);
            default -> annonce("Le souffle de la flamme", "La braise s'envole : nourris-la quand elle retombe dans ta paume", age);
        }
        float a = part(age, 1200, 1900) * (moi.finLe > 0 ? 1 - part(now - moi.finLe, 700, 1100) : 1);
        if (a <= 0) return;
        int n = f.nombre();
        float x = Math.round(t.w / 2f - n * 13 / 2f), y = t.h - 26;
        for (int i = 0; i < n; i++) {
            int etat = i < f.jugements.size() ? switch (f.jugements.get(i).note()) {
                case PARFAIT, ABRITEE -> 2;
                case JUSTE -> 3;
                default -> 4;
            } : i == f.suivant && f.lancee() ? 1 : 0;
            t.image(PAS, x + i * 13, y, etat * 11, 0, 11, 11, 55, 11, alpha(0xFFFFFFFF, a));
        }
        float vent = moi.souffle(age);
        if (moi.nature != null) guider(f, age, a);
        else if (vent > 0) consigne("tiens, ta main abrite la flamme", t.h - 62, bas, a);
        else if (f.suivant < (moi.rang == 0 ? 4 : 2)) consigne("quand la braise retombe", t.h - 62, bas || now - appuiLe < 90, a);
        if (moi.note != null) {
            float q = (now - moi.noteLe) / 1000f, b = a * Math.min(1, q * 12) * (1 - part((long) (q * 1000), 550, 850));
            String mot = switch (moi.note) {
                case PARFAIT -> "Parfait";
                case JUSTE -> "Bien";
                case TOT -> switch (moi.element) { case "raiton" -> "Mauvais côté"; case "futon" -> "Trop brusque"; default -> "Trop tôt"; };
                case TARD -> switch (moi.element) { case "suiton" -> "La crête t'échappe"; case "raiton" -> "Elle t'a traversé"; case "doton" -> "Elle retombe"; case "futon" -> "Le vent faiblit"; default -> "Trop tard"; };
                case ABRITEE -> moi.element.equals("doton") ? "Elles tiennent" : "À l'abri";
                case SOUFFLEE -> moi.element.equals("doton") ? "Tout a tremblé" : "Le vent l'a prise";
            };
            t.pose(mot, t.w / 2f, t.h - 86 - 5 * Eleve.doux(q * 4), 13, alpha(moi.note.faute() ? MAUVAIS : moi.note == Regles.Note.JUSTE ? CREME : BON, b), true, 0.5f);
        }
    }

    /** Les premières fois, quoi faire de ses mains. */
    private void guider(Epreuves.Epreuve f, long age, float a) {
        float y = t.h - 62;
        boolean debut = f.suivant < (moi.rang == 0 ? 3 : 2);
        switch (f) {
            case Epreuves.Eau e when debut -> consigne("SOURIS", f.t < Epreuves.Eau.NAISSANCE ? "pose-la sur la crête" : "suis la crête qui tourne", y, false, a);
            case Epreuves.Vent e when debut -> consigne("SOURIS", "va jusqu'à la feuille qui luit", y, false, a);
            case Epreuves.Terre e when e.secousse(age) > Long.MIN_VALUE -> consigne(e.secousse(age) < 0 ? "le sol va trembler" : "tiens, retiens les pierres", y, bas, a);
            case Epreuves.Terre e when debut -> consigne("CLIC", e.prise ? "garde-le enfoncé, amène la pierre dans son contour" : "maintiens-le sur la pierre pour la porter", y, e.prise, a);
            case Epreuves.Foudre e -> {
                var o = minecraft.options;
                KeyMapping[] l = {o.keyUp, o.keyLeft, o.keyDown, o.keyRight};
                // Tant qu'il n'en a pas rattrapé une : la phrase n'a que deux secondes avant la première décharge.
                if (f.suivant == 0) {
                    String s = java.util.Arrays.stream(l).map(k -> k.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT)).reduce("", String::concat);
                    consigne(s.length() < 7 ? String.join(" ", s.split("")) : "MARCHE", "la touche du côté où elle part", y, false, a);
                }
                // La touche est écrite au bout de la décharge : toujours aux premiers rangs, les deux premières fois aux autres.
                for (int i = 0; i < 2 && (moi.rang < 2 || debut); i++) {
                    var m = moi.nature.marque(i);
                    if (m == null) continue;
                    double[] p = CameraAffinite.INSTANCE.projeter(m);
                    int c = i == 0 ? e.enCours().cote() : e.enCours().autre();
                    String n = l[c - Epreuves.HAUT].getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT);
                    float w = Math.max(24, t.largeur(n, 9, true) + 16);
                    touche(n, Math.round((float) (p[0] + 1) / 2 * t.w - w / 2), Math.round((float) (1 - p[1]) / 2 * t.h - 11), false, a);
                }
            }
            default -> { }
        }
    }

    /* ---------------------------------------------------------------- la fin */

    private void bilan(long now) {
        long age = now - moi.phaseLe;
        float a = doux(part(age, 350, 900));
        if (a <= 0) return;
        float x = Math.round(t.w / 2f + t.h * 0.17f + 14 * (1 - a)), y = Math.round(t.h / 2f - 84), c = x + 96;
        t.image(CARTE, x, y, 0, 0, 196, 156, 196, 156, alpha(0xFFFFFFFF, a));
        t.image(tex("gui/" + moi.element + "_32"), c - 16, y - 14, 0, 0, 32, 32, 32, 32, alpha(0xFFFFFFFF, a));
        t.titre(moi.ok ? moi.seance.isEmpty() ? "Maîtrisé" : "Réussi" : "Pas encore", c, y + 28, 2, alpha(moi.ok ? OR_CLAIR : MAUVAIS, a));
        t.texte(!moi.seance.isEmpty() ? t.tenir(moi.seance, 10, true, 172) : "Affinité " + NOMS.getOrDefault(moi.element, "Katon") + ", rang " + Regles.RANGS.charAt(moi.rang), c, y + 52, 10, alpha(CREME, a), true, 0.5f);
        String[] l = raconter();
        for (int i = 0; i < l.length; i++) t.texte(l[i], c, y + 72 + i * 14, 10, alpha(GRIS, a), false, 0.5f);
        float r = part(age, 1000, 1400);
        if (!moi.seance.isEmpty()) {
            float k = t.largeur("ÉCHAP", 9, true) + 16, d = c - (k + 5 + t.largeur("Continuer", 9, false)) / 2;
            touche("ÉCHAP", d, y + 118, false, a * r);
            t.texte("Continuer", d + k + 5, y + 124, 9, alpha(CREME, a * r), false, 0);
            return;
        }
        float lr = 24 + 5 + t.largeur("Rejouer", 9, false), le = t.largeur("ÉCHAP", 9, true) + 16 + 5 + t.largeur("Quitter", 9, false), dx = c - (lr + le + 12) / 2;
        touche("R", dx, y + 118, tenues.contains(InputConstants.KEY_R), a * r);
        t.texte("Rejouer", dx + 29, y + 124, 9, alpha(CREME, a * r), false, 0);
        float w = touche("ÉCHAP", dx + lr + 12, y + 118, false, a * r);
        t.texte("Quitter", dx + lr + 12 + w + 5, y + 124, 9, alpha(CREME, a * r), false, 0);
    }

    private String[] raconter() {
        if (moi.ok && moi.epreuve != null) {
            long p = moi.epreuve.jugements.stream().filter(j -> j.note() == Regles.Note.PARFAIT || j.note() == Regles.Note.ABRITEE).count();
            return new String[]{switch (moi.element) {
                case "suiton" -> "L'eau garde sa forme.";
                case "raiton" -> "La charge reste dans ta main.";
                case "doton" -> "Les pierres tiennent sans effort.";
                case "futon" -> "Le vent tourne avec toi.";
                default -> "La flamme t'obéit.";
            }, p + (p > 1 ? " gestes parfaits sur " : " geste parfait sur ") + moi.epreuve.nombre()};
        }
        return switch (moi.avant) {
            case CHAKRA -> new String[]{"Ton chakra t'a échappé.", "Cherche le calme avant la force."};
            case MUDRAS -> switch (moi.pourquoi) {
                case "rate" -> new String[]{"Un signe n'était pas le bon.", "Relis la suite sur ton parchemin."};
                case "temps" -> new String[]{"Trop lent, le signe t'a échappé.", "Relis la suite sur ton parchemin."};
                default -> new String[]{"La suite de signes n'est pas", "allée au bout."};
            };
            default -> switch (moi.element) {
                case "suiton" -> new String[]{"L'eau t'a échappé.", "Accompagne-la, ne la poursuis pas."};
                case "raiton" -> new String[]{"La charge t'a traversé.", "Regarde d'où elle s'étire."};
                case "doton" -> new String[]{"Les pierres sont retombées.", "Elles sont lourdes : va doucement."};
                case "futon" -> new String[]{"Le vent s'est dispersé.", "Un seul geste, long et souple."};
                default -> new String[]{"La flamme t'a sauté au visage.", "Attends qu'elle touche ta paume."};
            };
        };
    }
}
