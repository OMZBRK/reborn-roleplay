package fr.reborn.hud.menu.fiche;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.etat.EtatClient;
import fr.reborn.hud.keybind.TouchesArmes;
import fr.reborn.hud.menu.stats.StatsData;
import fr.reborn.hud.menu.stats.StatsSounds;
import fr.reborn.hud.technique.Emplacements;
import fr.reborn.hud.technique.Emplacements.Case;
import fr.reborn.hud.technique.Emplacements.Geste;
import fr.reborn.hud.technique.Emplacements.Tech;
import fr.reborn.hud.technique.TechniqueIcone;
import fr.reborn.hud.technique.TechniquesClient;
import fr.reborn.hud.ui.DaKit;
import fr.reborn.hud.ui.LotBlit;
import fr.reborn.hud.ui.LotGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Les huit emplacements dans l'onglet Techniques (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §3) : une rangée sous le
 * personnage, dans l'ordre des touches. Un clic ouvre le choix : à droite les techniques connues, à gauche celle qu'on
 * regarde. Glisser une case sur une autre échange leurs touches. Remplacer une technique se confirme sur un calque, qui
 * annonce le jeton, et le délai s'il y en a un.
 *
 * <p>Deux réglages du serveur ({@link TechniquesClient#sansRang()}) : une case prend n'importe quel rang, et la liste montre
 * tout, groupé par rang ; ou chaque case attend le sien, et la liste ne montre que celui-là.
 *
 * <p>Tout n'est qu'une demande : le serveur répond par un nouvel état ({@link TechniquesClient}). Tant qu'il n'impose rien,
 * {@link #present()} est faux et l'onglet est celui d'avant.
 */
final class EmplacementsFiche {

    /* emplacements.png : une rangée de cellules par taille, une colonne par état */
    private static final Identifier CASES = FicheArt.tex("emplacements"), LIGNE = FicheArt.tex("ligne_choix");
    private static final int CASES_W = 240, CASES_H = 84, V_SCEAUX = 72;
    private static final int REPOS = 0, SURVOL = 1, CHOISIE = 2, ETEINTE = 3, PERDUE = 4, CIBLE = 5;
    private static final int GRANDE = 36, PETITE = 28;
    private static final FicheArt.Panneau P_CHOIX = new FicheArt.Panneau(FicheArt.tex("panneau_choix"), FicheArt.PW, 336);

    private static final int BLANC = 0xFFFFFFFF, SOMBRE = 0xFF6A6264, FANEE = 0xFF6E5A58, REFUS = 0xFFE07A62;
    /** Hauteur d'une ligne du choix, et de l'intitulé qui ouvre un rang. */
    private static final int LIGNE_H = 30, TITRE_H = 16;
    private static final int CALQUE_W = 218, BOUTON_H = 20;
    private static final long REDEMANDE_MS = 3000L, ECLAIR_MS = 700L;

    /* rangée */
    private int cote, pas, x0, y0, yLigne;
    /** Échelle 1 (1280×720) : les petits corps d'Inter et d'ArcadePix perdent des pixels, on écrit en taille pleine. */
    private boolean plein;
    private int choisi = -1, survol = -1;
    /** Case sous le bouton enfoncé ; elle suit la souris une fois qu'elle a bougé. */
    private int prise = -1;
    private boolean glisse;
    private double departX, departY;

    /* choix */
    private final List<Tech> liste = new ArrayList<>();
    /** Haut de chaque ligne dans le contenu ; {@code titres} : l'intitulé juste au-dessus de la ligne, null presque partout. */
    private final List<Integer> hauts = new ArrayList<>();
    private final List<Component> titres = new ArrayList<>();
    private int contenuH;
    private int ligneSurvol = -1, ligneClavier = -1;
    private float defile, defileCible;
    private boolean glisseAscenseur, survolRetour;
    private int hListe, hDetail;

    /* technique regardée, mise en page au changement */
    private String vue;
    private Component titre, meta, etatVue;
    private boolean poseeVue;
    private Component maitrise;
    private FicheArt.Paragraphe desc = FicheArt.VIDE;
    private final List<FicheArt.Paragraphe> notes = new ArrayList<>();
    private int noteRefus = -1;

    /** Remplacement en attente de confirmation : la technique qui prendrait l'emplacement choisi. */
    private Tech aConfirmer;
    private int annulerW, remplacerW;
    /** La question a été dessinée : deux clics ou deux Entrée de la même image ne dépensent pas un jeton sans qu'on l'ait lue. */
    private boolean calqueVu;

    private int versionVue = -1;
    private Emplacements.Avis avisVu;
    private String verrouVu, etatVu;
    private long redemandeA, eclairA;
    private final Map<String, Component> textes = new HashMap<>();
    private FicheArt.Etiq eMaitrise;

    /* ================================================================ état */

    boolean present() { return TechniquesClient.actif(); }

    /** Les deux planches montrent le choix d'un emplacement au lieu de la liste habituelle. */
    boolean choix() { return present() && choisi >= 0; }

    /** Rien n'empêche de toucher aux emplacements. */
    boolean ouvert() { return present() && verrou() == null; }

    /** La confirmation prend tous les clics. */
    boolean modale() { return present() && aConfirmer != null; }

    private static List<Case> cases() { return TechniquesClient.cases(); }

    private static boolean sansRang() { return TechniquesClient.sansRang(); }

    private Case choisie() { return cases().get(choisi); }

    /** Deux cases vides sans rang sont la même chose : le serveur refuserait. */
    private static boolean rienAEchanger(int a, int b) { return sansRang() && cases().get(a).vide() && cases().get(b).vide(); }

    /** Pourquoi rien ne se change maintenant ; null = libre. Le serveur a le dernier mot, le mod prévient plus vite. */
    private static String verrou() {
        if (ArmesLien.actif()) return "Range ton style d'abord.";
        EtatClient.Mod combat = EtatClient.mod("en_combat");
        if (combat != null) return combat.resteS() > 0 ? "Tu es en combat (encore " + combat.resteS() + " s)." : "Tu es en combat.";
        if (EtatClient.etat() != null && "DUEL".equals(EtatClient.etat().cadre())) return "Tu es en duel.";
        return TechniquesClient.etat() == null ? null : TechniquesClient.etat().verrou();
    }

    /** État principal tenu par le serveur (libre, à terre, porté…) ; null tant qu'il n'en a pas envoyé. */
    private static String etatServeur() { return EtatClient.etat() == null ? null : EtatClient.etat().principal(); }

    void entrer() {
        fermer();
        etatVu = etatServeur();
        if (present()) TechniquesClient.demander();
    }

    private void fermer() {
        choisi = prise = ligneClavier = -1;
        glisse = glisseAscenseur = false;
        aConfirmer = null;
        defile = defileCible = 0;
        vue = null;
    }

    /* ================================================================ mise en page */

    void layout(FicheScreen s) {
        // la case a pu changer sous la confirmation, et la fiche se remet aussi en page sans passer par suivre()
        if (versionVue != TechniquesClient.version()) aConfirmer = null;
        versionVue = TechniquesClient.version();
        textes.clear();
        if (!present()) { fermer(); return; }
        FicheLayout L = s.lay();
        int n = cases().size();
        plein = Minecraft.getInstance().getWindow().getGuiScale() == 1;
        annulerW = plein ? 84 : 70;
        remplacerW = plein ? 96 : 82;
        cote = L.compact ? PETITE : GRANDE;
        // petit écran : trop peu de place entre les planches, la rangée passe dessous, entre le nom et les aides
        y0 = L.compact ? L.h - 40 : L.barreY;
        yLigne = L.compact ? L.h - 6 : y0 + cote + 8;
        int large = L.compact ? L.w - 400 : L.panD - L.panG - FicheArt.PW - 12;
        pas = cote + Math.max(2, Math.min(4, n < 2 ? 4 : (large - n * cote) / (n - 1)));
        x0 = L.cx - (n * pas - pas + cote) / 2;
        hListe = L.hauteurPanneau(P_CHOIX.h(), true);
        hDetail = L.hauteurPanneau(FicheArt.P_DETAIL.h(), false);
        eMaitrise = FicheArt.etiq(s.police(), "MAITRISE");
        if (choisi >= n) fermer();
        lister();
        ligneClavier = Math.min(ligneClavier, liste.size() - 1);
        defileCible = Math.max(0, Math.min(maxDefile(), defileCible));
        defile = defileCible;
        vue = null;
    }

    private void lister() {
        liste.clear();
        hauts.clear();
        titres.clear();
        contenuH = 0;
        if (choisi < 0 || TechniquesClient.etat() == null) return;
        liste.addAll(Emplacements.choix(TechniquesClient.etat().techniques(), sansRang(), choisie().rang()));
        String rang = null;
        for (Tech t : liste) {
            boolean ouvre = sansRang() && !t.rang().equals(rang);
            rang = t.rang();
            if (ouvre) contenuH += TITRE_H;
            titres.add(ouvre ? intitule(rang.isEmpty() ? "Sans rang" : "Rang " + rang) : null);
            hauts.add(contenuH);
            contenuH += LIGNE_H;
        }
    }

    /** À chaque image, avant de dessiner : nouvel état du serveur, verrou, demande à refaire. */
    void suivre(FicheScreen s) {
        if (versionVue != TechniquesClient.version()) {
            Emplacements.Avis a = TechniquesClient.avis();
            if (a != null && a != avisVu && !a.ok()) StatsSounds.deny();
            avisVu = a;
            layout(s);
        }
        if (!present()) return;
        // mis à terre, porté, relevé : le verrou du serveur a pu changer, et il ne le dit pas
        if (!Objects.equals(etatVu, etatServeur())) {
            etatVu = etatServeur();
            TechniquesClient.perimer();
        }
        String v = verrou();
        if (v != null && (choisi >= 0 || prise >= 0)) { fermer(); layout(s); }
        if (TechniquesClient.aDemander()) TechniquesClient.demander();
        // le verrou du serveur ne se lève pas tout seul ici : on redemande tant qu'il est affiché, ou dès que le nôtre change
        long now = System.currentTimeMillis();
        boolean change = (v == null) != (verrouVu == null);
        verrouVu = v;
        if (change || v != null && now - redemandeA > REDEMANDE_MS) {
            redemandeA = now;
            TechniquesClient.demander();
        }
    }

    private void choisir(FicheScreen s, int n) {
        if (verrou() != null) { refuser(); return; }
        boolean meme = n == choisi;
        // sans rang, la liste est la même pour toutes les cases : on la garde où on la lisait
        float garde = sansRang() && choisi >= 0 ? defileCible : 0;
        fermer();
        if (!meme) {
            choisi = n;
            defileCible = garde;
        }
        layout(s);
        StatsSounds.tab();
    }

    private void refuser() {
        eclairA = System.currentTimeMillis();
        StatsSounds.deny();
    }

    /** Texte secondaire. {@code ancre} : 0 gauche, 1 centre, 2 droite. */
    private void petit(GuiGraphicsExtractor ctx, Font f, Component c, float x, float ymil, int col, int ancre) {
        if (plein) FicheArt.inter9(ctx, f, c, x, ymil, col, ancre);
        else FicheArt.inter8(ctx, f, c, x - f.width(c) * FicheArt.S8 * ancre / 2f, ymil, col);
    }

    private void bouton(GuiGraphicsExtractor ctx, Font f, String t, float cx, float ymil, int col, boolean ombre) {
        Component c = FicheArt.arcade(t);
        if (plein) FicheArt.arcadeX1(ctx, f, c, Math.round(cx - f.width(c) / 2f), Math.round(ymil - 3.5f), col, ombre);
        else FicheArt.arcFin(ctx, f, c, cx, ymil - 1.75f, col, 1, ombre);
    }

    private Component texte(String t) { return textes.computeIfAbsent(t, FicheArt::inter); }

    /* ================================================================ rangée */

    private int caseSous(double mx, double my) {
        for (int i = 0; i < cases().size(); i++) {
            int x = x0 + i * pas;
            if (mx >= x && mx < x + cote && my >= y0 - 2 && my < y0 + cote) return i;
        }
        return -1;
    }

    void rangee(FicheScreen s, GuiGraphicsExtractor ctx, int mx, int my) {
        Font f = s.police();
        List<Case> cases = cases();
        boolean eteinte = verrou() != null;
        survol = modale() ? -1 : caseSous(mx, my);
        if (survol >= 0) s.survol("emplacement" + survol);
        int cell = cote + 4, v = cote == GRANDE ? 0 : 40, image = cote - 4;

        LotBlit cadres = LotBlit.ouvrir(ctx, CASES, CASES_W, CASES_H);
        for (int i = 0; i < cases.size(); i++) {
            int e = eteinte ? ETEINTE : glisse && survol == i && i != prise ? CIBLE : i == choisi ? CHOISIE
                : survol == i ? SURVOL : cases.get(i).perdu() ? PERDUE : REPOS;
            cadres.blit(x0 + i * pas - 1, haut(i) - 1, e * cell, v, cell, cell);
        }
        cadres.fermer();

        LotBlit vides = LotBlit.ouvrir(ctx, FicheArt.HANKO, 240, 100);
        for (int i = 0; i < cases.size(); i++) {
            Case c = cases.get(i);
            int cx = x0 + i * pas + cote / 2, cy = haut(i) + cote / 2;
            if (!c.vide() || c.rang().isEmpty()) continue;
            vides.blit(cx - 9, cy - 9, (FicheArt.H_RANG_D + "DCBAS".indexOf(c.rang())) * 20, FicheArt.H_STATS * 20, 18, 18,
                FicheArt.argb(0xFFFFFF, eteinte ? 0.22f : i == choisi || survol == i ? 0.95f : 0.55f));
        }
        vides.fermer();
        if (sansRang()) {
            LotGui croix = LotGui.ouvrir(ctx);
            for (int i = 0; i < cases.size(); i++) {
                if (cases.get(i).vide() && !(glisse && i == prise)) {
                    croix(croix, x0 + i * pas + cote / 2, haut(i) + cote / 2, eteinte ? 0.18f : i == choisi || survol == i ? 0.95f : 0.4f);
                }
            }
            croix.fermer();
        }

        for (int i = 0; i < cases.size(); i++) {
            Case c = cases.get(i);
            if (c.vide()) continue;
            int teinte = eteinte ? SOMBRE : c.perdu() || fermee(c) ? FANEE : BLANC;
            if (glisse && i == prise) teinte = FicheArt.argb(teinte, 0.3f);
            TechniqueIcone.dessiner(ctx, f, c.id(), TechniquesClient.nom(c), x0 + i * pas + 2, haut(i) + 2, image, teinte);
        }

        LotBlit sceaux = LotBlit.ouvrir(ctx, CASES, CASES_W, CASES_H);
        for (int i = 0; i < cases.size(); i++) {
            Case c = cases.get(i);
            if (c.vide() || c.rang().isEmpty() || glisse && i == prise) continue;
            sceaux.blit(x0 + i * pas + 1, haut(i) + 1, "DCBAS".indexOf(c.rang()) * 12, V_SCEAUX, 12, 12,
                eteinte ? 0xFF8A8284 : BLANC);
        }
        sceaux.fermer();

        // touche : plaque sombre au coin, sinon le chiffre se perd dans les images claires
        LotGui plaques = LotGui.ouvrir(ctx);
        for (int i = 0; i < cases.size(); i++) {
            if (cases.get(i).vide() || glisse && i == prise) continue;
            int xd = x0 + i * pas + cote - 2, yb = haut(i) + cote - 2, w = f.width(texte(touche(i)));
            plaques.fill(xd - w - 4, yb - 10, xd, yb, 0xE60A0608);
        }
        plaques.fermer();
        for (int i = 0; i < cases.size(); i++) {
            if (glisse && i == prise) continue;
            FicheArt.inter9(ctx, f, texte(touche(i)), x0 + i * pas + cote - 4, haut(i) + cote - 7, eteinte ? FicheArt.INACTIF : FicheArt.CREME, 2);
        }
        ligneEtat(ctx, f, s.lay().cx, eteinte);
    }

    /** Au milieu d'une case sans rang et sans technique : rien d'autre ne dirait qu'elle se clique. */
    private static void croix(LotGui lot, int cx, int cy, float a) {
        int col = FicheArt.argb(FicheArt.OR, a);
        lot.fill(cx - 4, cy - 1, cx + 4, cy + 1, col).fill(cx - 1, cy - 4, cx + 1, cy - 1, col).fill(cx - 1, cy + 1, cx + 1, cy + 4, col);
    }

    /** La case choisie se soulève un peu. */
    private int haut(int i) { return y0 - (i == choisi ? 2 : 0); }

    /** Une seule ligne sous la rangée : la réponse du serveur, ce qui empêche, la case survolée, sinon les jetons. */
    private void ligneEtat(GuiGraphicsExtractor ctx, Font f, int cx, boolean eteinte) {
        Emplacements.Avis avis = TechniquesClient.avis();
        String t;
        int col = FicheArt.DOUX;
        if (avis != null) {
            t = avis.texte();
            col = avis.ok() ? FicheArt.OR_CLAIR : REFUS;
        } else if (eteinte) {
            t = verrou();
            if (System.currentTimeMillis() - eclairA < ECLAIR_MS) col = REFUS;
        } else if (glisse) {
            t = survol >= 0 && survol != prise && !rienAEchanger(prise, survol) ? "Échanger les touches " + touche(prise) + " et " + touche(survol)
                : "Pose-la sur une autre case pour échanger leurs touches";
            col = FicheArt.CREME;
        } else if (survol >= 0) {
            Case c = cases().get(survol);
            t = c.vide() ? sansRang() ? "Emplacement libre, pour n'importe quel rang" : "Emplacement de rang " + c.rang() + ", libre"
                : TechniquesClient.nom(c) + (c.perdu() ? "  ·  perdue, à remplacer sans jeton" : fermee(c) ? "  ·  pas débloquée" : "");
            col = c.perdu() || fermee(c) ? REFUS : FicheArt.CREME;
        } else if (TechniquesClient.etat() == null) {
            return;
        } else if (cases().stream().allMatch(Case::vide) && !(sansRang() && choisi >= 0)) {
            t = "Choisis un emplacement pour y poser une technique.";
        } else {
            t = Emplacements.solde(TechniquesClient.etat().jetons(), TechniquesClient.prochain());
        }
        petit(ctx, f, texte(t), cx, yLigne, col, 1);
    }

    private static String touche(int i) { return TouchesArmes.chiffre(i); }

    /** Au-dessus de tout : la case qu'on déplace, puis la confirmation. */
    void dessus(FicheScreen s, GuiGraphicsExtractor ctx, int mx, int my) {
        if (!present()) return;
        if (glisse && prise >= 0 && prise < cases().size()) {
            Case c = cases().get(prise);
            int x = mx - cote / 2, y = my - cote / 2, cell = cote + 4;
            FicheArt.blit(ctx, CASES, x - 1, y - 1, SURVOL * cell, cote == GRANDE ? 0 : 40, cell, cell, CASES_W, CASES_H);
            if (c.vide()) {
                if (!sansRang()) FicheArt.sceauRang(ctx, c.rang(), x + cote / 2, y + cote / 2);
            } else TechniqueIcone.dessiner(ctx, s.police(), c.id(), TechniquesClient.nom(c), x + 2, y + 2, cote - 4, BLANC);
        }
        if (modale()) calque(s, ctx, mx, my);
    }

    /* ================================================================ choix : planche de droite */

    private int vueH() { return hListe - 50; }

    private float maxDefile() { return Math.max(0, contenuH + 8 - vueH()); }

    void planches(FicheScreen s, GuiGraphicsExtractor ctx, int mx, int my) {
        defile += (defileCible - defile) * 0.35f;
        if (Math.abs(defileCible - defile) < 0.3f) defile = defileCible;
        droite(s, ctx, mx, my);
        regarder(s);
        gauche(s, ctx);
    }

    private void droite(FicheScreen s, GuiGraphicsExtractor ctx, int mx, int my) {
        FicheLayout L = s.lay();
        Font f = s.police();
        int x = L.listeX, y = L.panY, w = FicheArt.PW, X1 = x + w - 16;
        FicheArt.panneau(ctx, P_CHOIX, x, y, hListe);
        FicheArt.arcadeX1(ctx, f, FicheArt.arcade(sansRang() ? "TES TECHNIQUES" : "TECHNIQUES DE RANG " + choisie().rang()), x + 14, y + 13, FicheArt.OR_CLAIR, true);
        Component echap = FicheArt.arcade("ECHAP");
        int xe = x + w - 12 - (plein ? f.width(echap) : FicheArt.largeurCabochon(f, echap));
        survolRetour = !modale() && mx >= xe - 3 && mx < x + w - 6 && my >= y + 8 && my < y + 26;
        if (survolRetour) s.survol("retour");
        if (plein) FicheArt.arcadeX1(ctx, f, echap, xe, y + 13, survolRetour ? FicheArt.CREME : FicheArt.OR, true);
        else FicheArt.cabochon(ctx, f, echap, xe, y + 16.5f);

        int ancienne = ligneSurvol;
        ligneSurvol = -1;
        if (liste.isEmpty()) {
            boolean su = TechniquesClient.etat() != null;
            FicheArt.inter9(ctx, f, texte(su ? Emplacements.aucune(sansRang() ? null : choisie().rang()) : "Un instant…"), x + w / 2f, y + 80, FicheArt.CREME_VAL, 1);
            if (!su) return;
            String arbre = TouchesArmes.nom(TouchesArmes.ARBRE);
            petit(ctx, f, texte(sansRang() ? "Un parchemin ou un professeur t'en apprendra une," : "Cherche un parchemin ou un maître,"), x + w / 2f, y + 97, FicheArt.DOUX, 1);
            petit(ctx, f, texte("ou débloque ton style dans l'arbre" + (arbre.isEmpty() ? "." : " [" + arbre + "].")), x + w / 2f, y + 109, FicheArt.DOUX, 1);
            return;
        }
        int clipTop = y + 32, clipBas = y + hListe - 4, oy = y + 38 - Math.round(defile);
        ctx.enableScissor(x + 1, clipTop, x + w - 1, clipBas);
        String posee = choisie().id();
        for (int i = 0; i < liste.size(); i++) {
            Tech t = liste.get(i);
            int yt = oy + hauts.get(i);
            if (titres.get(i) != null && yt > clipTop && yt - TITRE_H < clipBas) intitule(ctx, f, titres.get(i), x + 12, X1, yt - TITRE_H);
            if (yt + LIGNE_H < clipTop || yt > clipBas) continue;
            boolean sv = !modale() && prise < 0 && mx >= x + 6 && mx < X1 && my >= Math.max(yt, clipTop) && my < Math.min(yt + LIGNE_H, clipBas);
            if (sv) {
                ligneSurvol = i;
                s.survol("choix" + i);
            }
            if (t.id().equals(posee)) FicheArt.blit(ctx, LIGNE, x - 3, yt, 0, 0, 228, 32, 228, 32);
            else if (sv || i == ligneClavier) ctx.fill(x + 6, yt, x + w - 16, yt + LIGNE_H, 0x18F2D08A);
            ctx.fill(x + 12, yt + 2, x + 38, yt + 28, FicheArt.R_OR[sv ? 5 : 2]);
            TechniqueIcone.dessiner(ctx, f, t.id(), t.nom(), x + 13, yt + 3, 24, BLANC);
            FicheArt.inter9(ctx, f, texte(FicheArt.ellipse(f, court(t), X1 - x - 48)), x + 45, yt + 10, FicheArt.CREME, 0);
            petit(ctx, f, texte(FicheArt.ellipse(f, origine(t), 120)), x + 45, yt + 21, FicheArt.DOUX, 0);
            int deja = Emplacements.place(cases(), t.id());
            if (deja >= 0) petit(ctx, f, texte("touche " + touche(deja)), X1 - 4, yt + 21, FicheArt.OR_CLAIR, 2);
        }
        if (sansRang()) {
            // le même petit sceau que dans la rangée : la ligne garde son rang quand l'intitulé a défilé
            LotBlit sceaux = LotBlit.ouvrir(ctx, CASES, CASES_W, CASES_H);
            for (int i = 0; i < liste.size(); i++) {
                int yt = oy + hauts.get(i), r = "DCBAS".indexOf(liste.get(i).rang());
                if (yt + LIGNE_H < clipTop || yt > clipBas || liste.get(i).rang().isEmpty()) continue;
                sceaux.blit(x + 12, yt + 2, r * 12, V_SCEAUX, 12, 12);
            }
            sceaux.fermer();
        }
        ctx.disableScissor();
        if (ligneSurvol >= 0 && ligneSurvol != ancienne) ligneClavier = -1;
        FicheArt.blit(ctx, FicheArt.LISTE_BAS, x - 4, y + hListe - 22, 0, 0, 248, 28, 248, 28);
        float max = maxDefile();
        if (max > 0) {
            int railY = y + 36, railH = hListe - 48, th = Math.max(12, Math.round(railH * vueH() / (float) (contenuH + 8)));
            int ty = railY + 4 + Math.round((railH - 8 - th) * (defile / max));
            LotGui.ouvrir(ctx).fill(X1 + 8, railY, X1 + 9, railY + railH, FicheArt.R_OR[1]).fill(X1 + 7, ty, X1 + 10, ty + th, FicheArt.R_OR[3])
                .fill(X1 + 7, ty, X1 + 8, ty + th, FicheArt.R_OR[5]).fermer();
        }
    }

    /** En ArcadePix comme les groupes de l'onglet, sauf en taille pleine : il y serait aussi gros que le titre de la planche. */
    private Component intitule(String t) { return plein ? FicheArt.inter(t) : FicheArt.arcade(t); }

    /** Un rang s'ouvre. */
    private void intitule(GuiGraphicsExtractor ctx, Font f, Component t, int x, int X1, int y) {
        int ym = y + 7;
        FicheArt.ornementCoin(ctx, FicheArt.ORN_LOSANGE, x, ym - 1);
        float w = plein ? FicheArt.inter9(ctx, f, t, x + 7, ym, FicheArt.OR_MOYEN, 0)
            : FicheArt.arcFin(ctx, f, t, x + 7, ym - 1.75f, FicheArt.OR_MOYEN, 0, false);
        ctx.fill(Math.round(x + 12 + w), ym, X1, ym + 1, FicheArt.R_OR[2]);
    }

    /** Le nom sans sa nature, que la planche écrit dessous et que l'image montre. */
    private static String court(Tech t) { return Emplacements.sansNature(t.nom(), t.id()); }

    private static String court(Case c) { return Emplacements.sansNature(TechniquesClient.nom(c), c.id()); }

    /** « Katon », « Style Katana », ou rien de connu. */
    private static String origine(Tech t) {
        int n = FicheTextes.nature(t.nature());
        if (n >= 0) return FicheTextes.NATURES.get(n).nom();
        if (t.nature() != null) return t.nature();
        return t.style() == null ? "Tous les styles" : "Style " + t.style();
    }

    /* ================================================================ choix : planche de gauche */

    /** Posée mais plus débloquée dans l'arbre : elle garde sa case, ne part pas, et la remplacer coûte un jeton. */
    private static boolean fermee(Case c) {
        return !c.vide() && !c.perdu() && TechniquesClient.etat() != null && TechniquesClient.connue(c.id()) == null;
    }

    private Tech regardee() {
        int i = ligneSurvol >= 0 ? ligneSurvol : ligneClavier;
        if (i >= 0 && i < liste.size()) return liste.get(i);
        if (aConfirmer != null) return aConfirmer;
        return choisie().perdu() ? null : TechniquesClient.connue(choisie().id());
    }

    /** Met en page la technique regardée, seulement quand elle change ou que le solde bouge. */
    private void regarder(FicheScreen s) {
        Font f = s.police();
        Tech t = regardee();
        Case c = choisie();
        Geste g = t == null ? Geste.RIEN : Emplacements.geste(cases(), choisi, t.id());
        String non = g == Geste.CONFIRMER ? Emplacements.empechement(TechniquesClient.etat().jetons(), TechniquesClient.prochain()) : null;
        String cle = choisi + "|" + (t == null ? "" : t.id()) + "|" + non;
        if (cle.equals(vue)) return;
        vue = cle;
        notes.clear();
        noteRefus = -1;
        desc = FicheArt.VIDE;
        maitrise = null;
        poseeVue = false;
        int large = FicheArt.PW - 28;
        if (t == null) {
            boolean perdue = c.perdu(), fermee = fermee(c);
            // perdue, elle n'est plus décrite : son identifiant dit encore sa nature
            int n = perdue ? FicheTextes.nature(c.id().split("_")[0]) : -1;
            titre = titre(f, c.vide() ? "Touche " + touche(choisi) : court(c));
            String rang = !c.rang().isEmpty() || !sansRang() ? "Rang " + c.rang() : c.vide() ? "Tous les rangs" : "Retirée du jeu";
            meta = FicheArt.inter(rang + (n < 0 ? "" : "  ·  " + FicheTextes.NATURES.get(n).nom()));
            etatVue = FicheArt.inter(perdue ? "Perdue" : fermee ? "Pas débloquée" : "Emplacement libre");
            boolean delai = TechniquesClient.etat() != null && TechniquesClient.etat().delaiJours() > 0;
            String remplace = "Remplace-la quand tu veux, sans jeton" + (delai ? " ni délai." : ".");
            desc = FicheArt.paragraphe(f, perdue ? (!sansRang() ? "Cette technique ne tient plus ici. "
                    : c.rang().isEmpty() ? "Cette technique n'existe plus. " : "Tu ne connais plus cette technique. ") + remplace
                : fermee ? "Rouvre-la dans l'arbre de ton style pour la lancer. La remplacer coûte un jeton."
                : sansRang() ? "Une technique de n'importe quel rang tient ici. La première se pose librement."
                : "Une technique de rang " + c.rang() + " tient ici. La première se pose librement.", large, false, 13, 4);
            if (!liste.isEmpty()) note(f, "Choisis une technique à droite.");
            return;
        }
        int deja = Emplacements.place(cases(), t.id());
        poseeVue = deja >= 0;
        titre = titre(f, court(t));
        meta = FicheArt.inter(FicheArt.ellipse(f, (t.rang().isEmpty() ? "" : "Rang " + t.rang() + "  ·  ") + origine(t), large - 46));
        etatVue = FicheArt.inter(deja < 0 ? "Pas encore posée" : cases().get(deja).perdu() ? "Perdue" : "Touche " + touche(deja));
        for (StatsData.Tech st : s.snap().techniques()) {
            if (st.id().equals(t.id())) maitrise = FicheArt.inter(FicheTextes.PALIERS_MAITRISE[FicheTextes.palierMaitrise(st.mastery())]);
        }
        String ancienne = c.vide() ? null : court(c);
        switch (g) {
            case RIEN -> note(f, "Déjà sur cette touche.");
            case ECHANGER -> note(f, "Clic : les touches " + touche(choisi) + " et " + touche(deja) + " s'échangent.");
            case POSER -> note(f, ancienne == null ? "Clic : la poser sur la touche " + touche(choisi) + "."
                : "Clic : elle remplace " + ancienne + ", sans jeton.");
            case CONFIRMER -> {
                if (non == null) note(f, "Clic : elle remplace " + ancienne + ", pour 1 jeton.");
                else {
                    noteRefus = 0;
                    note(f, non);
                }
            }
        }
        if (FicheTextes.nature(t.nature()) < 0 && t.style() != null) note(f, "Ne part qu'avec le style " + t.style() + ".");
        // la description prend ce qui reste au-dessus des notes : l'en-tête en occupe 96, plus 16 avec la maîtrise
        int reste = hDetail - 16 - (maitrise == null ? 96 : 112);
        for (FicheArt.Paragraphe n : notes) reste -= n.hauteur() + 6;
        desc = FicheArt.paragraphe(f, t.desc(), large, false, 13, Math.max(3, reste / 13));
    }

    private void note(Font f, String t) { notes.add(FicheArt.paragraphe(f, t, FicheArt.PW - 40, !plein, plein ? 12 : 10, 3)); }

    /** Titre de planche en capitales, coupé par « ... » s'il déborde. */
    private static Component titre(Font f, String nom) {
        String court = nom.contains("—") ? nom.substring(nom.indexOf('—') + 1).trim() : nom, t = FicheArt.sansAccents(court);
        if (f.width(FicheArt.arcade(t)) <= 212) return FicheArt.arcade(t);
        while (t.length() > 4 && f.width(FicheArt.arcade(t + "...")) > 212) t = t.substring(0, t.length() - 1);
        return FicheArt.arcade(t.strip() + "...");
    }

    private void gauche(FicheScreen s, GuiGraphicsExtractor ctx) {
        FicheLayout L = s.lay();
        Font f = s.police();
        Tech t = regardee();
        Case c = choisie();
        int x = L.panG, y = L.panY, X = x + 14, X1 = x + FicheArt.PW - 14;
        FicheArt.panneau(ctx, FicheArt.P_DETAIL, x, y, hDetail);
        FicheArt.arcadeX1(ctx, f, titre, X, y + 13, FicheArt.OR_CLAIR, true);
        ctx.enableScissor(x, y + 30, x + FicheArt.PW, y + hDetail - 4);
        boolean eteinte = t == null && !c.vide();
        int yy = y + 40;
        FicheArt.blit(ctx, CASES, X - 1, yy - 1, (c.perdu() && eteinte ? PERDUE : REPOS) * 40, 0, 40, 40, CASES_W, CASES_H);
        if (t == null && c.vide()) {
            if (!sansRang()) FicheArt.sceauRang(ctx, c.rang(), X + 18, yy + 18);
            else {
                LotGui croix = LotGui.ouvrir(ctx);
                croix(croix, X + 18, yy + 18, 0.4f);
                croix.fermer();
            }
        } else if (t == null) TechniqueIcone.dessiner(ctx, f, c.id(), TechniquesClient.nom(c), X + 2, yy + 2, 32, FANEE);
        else TechniqueIcone.dessiner(ctx, f, t.id(), t.nom(), X + 2, yy + 2, 32, BLANC);
        FicheArt.inter9(ctx, f, meta, X + 46, yy + 11, FicheArt.CREME, 0);
        FicheArt.inter9(ctx, f, etatVue, X + 46, yy + 26, eteinte ? REFUS : poseeVue ? FicheArt.OR_CLAIR : FicheArt.DOUX, 0);
        yy += 46;
        if (maitrise != null) {
            FicheArt.etiq(ctx, f, eMaitrise, X, yy + 4, FicheArt.OR_ETIQ);
            FicheArt.inter9(ctx, f, maitrise, X + 70, yy + 4, FicheArt.CREME, 0);
            yy += 16;
        }
        ctx.fill(X, yy, X1, yy + 1, FicheArt.R_OR[3]);
        ctx.fill(X, yy + 1, X1, yy + 2, FicheArt.R_OR[0]);
        yy += 10;
        if (!desc.lignes().isEmpty()) {
            desc.dessiner(ctx, f, X, yy - 1, FicheArt.CREME);
            yy += desc.hauteur() + 8;
        }
        for (int i = 0; i < notes.size(); i++) {
            FicheArt.ornementCoin(ctx, FicheArt.ORN_LOSANGE, X + 2, yy + (plein ? 4 : 3));
            notes.get(i).dessiner(ctx, f, X + 12, yy, i == noteRefus ? REFUS : FicheArt.DOUX);
            yy += notes.get(i).hauteur() + 6;
        }
        ctx.disableScissor();
    }

    /* ================================================================ calque de confirmation */

    private int calqueX, calqueY, calqueH;

    private String empechement() {
        Emplacements.Etat e = TechniquesClient.etat();
        return e == null ? "Un instant…" : Emplacements.empechement(e.jetons(), TechniquesClient.prochain());
    }

    private void calque(FicheScreen s, GuiGraphicsExtractor ctx, int mx, int my) {
        Font f = s.police();
        Case c = choisie();
        String ancienne = court(c), non = empechement();
        // une ligne, sinon la coupure se fait devant « par » : un nom de technique ne se casse pas en deux
        String remplacer = "Remplacer " + ancienne, par = "par " + court(aConfirmer) + " ?";
        boolean courte = f.width(texte(remplacer + " " + par)) <= CALQUE_W - 24;
        List<String> question = courte ? List.of(remplacer + " " + par)
            : List.of(FicheArt.ellipse(f, remplacer, CALQUE_W - 24), FicheArt.ellipse(f, par, CALQUE_W - 24));
        String suite = non != null || TechniquesClient.etat() == null ? null : Emplacements.suite(TechniquesClient.etat().delaiJours());
        calqueH = 14 + 36 + 12 + question.size() * 12 + 10 + 12 + (suite == null ? 0 : 12) + 8 + BOUTON_H + 14;
        calqueX = s.lay().cx - CALQUE_W / 2;
        calqueY = (s.lay().h - calqueH) / 2;
        ctx.fill(0, 0, s.lay().w, s.lay().h, 0xB80A0608);
        FicheArt.infobulle(ctx, calqueX, calqueY, calqueH);
        int cx = s.lay().cx, y = calqueY + 14;

        LotBlit cadres = LotBlit.ouvrir(ctx, CASES, CASES_W, CASES_H);
        cadres.blit(cx - 13 - 36 - 1, y - 1, REPOS * 40, 0, 40, 40).blit(cx + 13 - 1, y - 1, SURVOL * 40, 0, 40, 40).fermer();
        TechniqueIcone.dessiner(ctx, f, c.id(), TechniquesClient.nom(c), cx - 13 - 34, y + 2, 32, SOMBRE);
        TechniqueIcone.dessiner(ctx, f, aConfirmer.id(), aConfirmer.nom(), cx + 15, y + 2, 32, BLANC);
        LotGui fleche = LotGui.ouvrir(ctx).fill(cx - 6, y + 17, cx + 3, y + 19, FicheArt.OR);
        for (int k = 0; k < 4; k++) fleche.fill(cx + 3 + k, y + 14 + k, cx + 4 + k, y + 22 - k, FicheArt.OR);
        fleche.fermer();
        y += 36 + 12;
        for (int i = 0; i < question.size(); i++) FicheArt.inter9(ctx, f, texte(question.get(i)), cx, y + 4 + i * 12, FicheArt.CREME, 1);
        y += question.size() * 12 + 10;
        FicheArt.inter9(ctx, f, texte(non != null ? non : Emplacements.prix(TechniquesClient.etat().jetons())), cx, y + 3, non != null ? REFUS : FicheArt.OR_CLAIR, 1);
        y += 12;
        if (suite != null) {
            petit(ctx, f, texte(suite), cx, y + 3, FicheArt.DOUX, 1);
        }
        int yb = calqueY + calqueH - 14 - BOUTON_H, xa = xAnnuler(), xr = xa + annulerW + 10;
        int boutonSurvol = boutonSous(mx, my);
        if (boutonSurvol == 1 || boutonSurvol == 2 && non == null) s.survol("calque" + boutonSurvol);
        FicheArt.bouton(ctx, FicheArt.BTN_ANN, boutonSurvol == 1 ? 1 : 0, xa, yb, annulerW);
        FicheArt.bouton(ctx, FicheArt.BTN_VAL, non != null ? 1 : boutonSurvol == 2 ? 2 : 0, xr, yb, remplacerW);
        bouton(ctx, f, "ANNULER", xa + annulerW / 2f, yb + 10, FicheArt.BOUTON_TXT, true);
        bouton(ctx, f, "REMPLACER", xr + remplacerW / 2f, yb + 10, non != null ? FicheArt.INACTIF : FicheArt.CREME, non == null);
        calqueVu = true;
    }

    private int xAnnuler() { return calqueX + CALQUE_W / 2 - (annulerW + 10 + remplacerW) / 2; }

    /** 1 = Annuler, 2 = Remplacer, 0 = à côté. Au clic, relu là où est la souris : elle a pu bouger depuis l'image. */
    private int boutonSous(double mx, double my) {
        int yb = calqueY + calqueH - 14 - BOUTON_H, xa = xAnnuler(), xr = xa + annulerW + 10;
        return my < yb || my >= yb + BOUTON_H ? 0 : mx >= xa && mx < xa + annulerW ? 1 : mx >= xr && mx < xr + remplacerW ? 2 : 0;
    }

    private void confirmer() {
        if (empechement() != null) { refuser(); return; }
        TechniquesClient.poser(choisi, aConfirmer.id(), true);
        aConfirmer = null;
        StatsSounds.validate();
    }

    /* ================================================================ entrées */

    boolean click(FicheScreen s, double mx, double my) {
        if (!present()) return false;
        prise = -1;   // un relâchement perdu (fenêtre quittée) ne laisse pas la case dans la main
        glisse = glisseAscenseur = false;
        if (modale()) {
            if (!calqueVu) return true;
            int bouton = boutonSous(mx, my);
            if (bouton == 2) confirmer();
            else if (bouton == 1 || mx < calqueX || mx >= calqueX + CALQUE_W || my < calqueY || my >= calqueY + calqueH) aConfirmer = null;
            return true;
        }
        int i = caseSous(mx, my);
        if (i >= 0) {
            if (verrou() != null) { refuser(); return true; }
            prise = i;
            departX = mx;
            departY = my;
            return true;
        }
        if (choisi < 0) return false;
        if (survolRetour) { choisir(s, choisi); return true; }
        FicheLayout L = s.lay();
        int X1 = L.listeX + FicheArt.PW - 16;
        if (maxDefile() > 0 && mx >= X1 + 4 && mx < X1 + 13 && my >= L.panY + 36 && my < L.panY + hListe - 12) {
            glisseAscenseur = true;
            glisser(s, mx, my);
            return true;
        }
        if (ligneSurvol >= 0) prendre(liste.get(ligneSurvol));
        return ligneSurvol >= 0;
    }

    /** Clic (ou Entrée) sur une technique du choix. */
    private void prendre(Tech t) {
        int deja = Emplacements.place(cases(), t.id());
        switch (Emplacements.geste(cases(), choisi, t.id())) {
            case RIEN -> StatsSounds.deny();
            case POSER -> {
                TechniquesClient.poser(choisi, t.id(), false);
                StatsSounds.validate();
            }
            case ECHANGER -> {
                TechniquesClient.echanger(choisi, deja);
                StatsSounds.validate();
            }
            case CONFIRMER -> {
                aConfirmer = t;
                calqueVu = false;
                StatsSounds.tab();
            }
        }
    }

    boolean glisser(FicheScreen s, double mx, double my) {
        if (glisseAscenseur) {
            float t = (float) ((my - (s.lay().panY + 36)) / Math.max(1, hListe - 48));
            defile = defileCible = Math.max(0, Math.min(maxDefile(), t * maxDefile()));
            return true;
        }
        if (prise < 0) return false;
        if (Math.hypot(mx - departX, my - departY) > 4) glisse = true;
        return true;
    }

    void relacher(FicheScreen s, double mx, double my) {
        glisser(s, mx, my);   // le jeu n'annonce un déplacement qu'une fois par image : la souris a pu bouger depuis
        glisseAscenseur = false;
        int i = prise;
        boolean deplacee = glisse;
        prise = -1;
        glisse = false;
        if (i < 0 || !present() || i >= cases().size()) return;
        if (!deplacee) { choisir(s, i); return; }
        int vers = caseSous(mx, my);
        if (vers < 0 || vers == i || rienAEchanger(i, vers)) return;
        TechniquesClient.echanger(i, vers);
        StatsSounds.validate();
    }

    boolean scroll(double dy) {
        if (!choix()) return false;
        if (!modale()) defileCible = Math.max(0, Math.min(maxDefile(), defileCible - (float) dy * LIGNE_H));
        return true;
    }

    boolean touche(FicheScreen s, int k) {
        if (!present()) return false;
        boolean entree = k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER;
        if (modale()) {
            if (k == InputConstants.KEY_ESCAPE) aConfirmer = null;
            else if (entree && calqueVu) confirmer();
            return true;
        }
        if (k == InputConstants.KEY_ESCAPE) {
            if (glisse) { prise = -1; glisse = false; return true; }
            if (choisi < 0) return false;
            choisir(s, choisi);
            return true;
        }
        int n = TouchesArmes.caseDe(k);
        if (n >= 0 && n < cases().size()) {
            choisir(s, n);
            return true;
        }
        if (choisi < 0 || liste.isEmpty()) return false;
        if (k == InputConstants.KEY_UP || k == InputConstants.KEY_DOWN) {
            int de = ligneSurvol >= 0 ? ligneSurvol : ligneClavier;
            ligneClavier = Math.max(0, Math.min(liste.size() - 1, de < 0 ? 0 : de + (k == InputConstants.KEY_UP ? -1 : 1)));
            montrer(ligneClavier);
            StatsSounds.hover();
            return true;
        }
        if (entree && ligneClavier >= 0) prendre(liste.get(ligneClavier));
        return entree;
    }

    /** Fait défiler juste assez pour voir la ligne {@code i}, avec l'intitulé de son rang si elle l'ouvre. */
    private void montrer(int i) {
        float bas = hauts.get(i) + LIGNE_H + 4 - vueH(), haut = hauts.get(i) - (titres.get(i) == null ? 0 : TITRE_H);
        defileCible = Math.max(0, Math.min(maxDefile(), Math.max(bas, Math.min(haut, defileCible))));
    }

    /* ================================================================ banc */

    /** Un cas du banc : l'emplacement ouvert, la technique cliquée, et où poser la souris (null = nulle part). */
    int[] debugCas(FicheScreen s, String cas) {
        fermer();
        layout(s);
        int n = switch (cas) {
            case "empl_vide", "empl_noms" -> 3;
            case "empl_posee", "empl_perdue_choix", "empl_retiree", "empl_fermee", "empl_liste", "empl_defile", "empl_fin", "empl_confirmation",
                 "empl_sans_jeton", "empl_aucune", "empl_rang_liste", "empl_rang_confirmation", "empl_rang_delai", "empl_rang_aucune" -> 2;
            default -> -1;
        };
        choisi = n;
        layout(s);
        return switch (cas) {
            case "empl_liste" -> debugLigne(s, "katon_meteores");
            case "empl_defile", "empl_rang_liste" -> debugLigne(s, "futon_vide");
            case "empl_fin" -> debugLigne(s, liste.getLast().id());
            case "empl_noms" -> debugLigne(s, "raiton_jugement");
            case "empl_confirmation", "empl_sans_jeton", "empl_rang_confirmation", "empl_rang_delai" -> {
                prendre(TechniquesClient.connue("suiton_canon"));
                yield new int[] {s.lay().cx + 40, s.lay().h / 2 + 50};
            }
            case "empl_survol" -> debugCase(4);
            case "empl_neuf" -> debugCase(1);
            case "empl_glisser" -> {
                prise = 2;
                glisse = true;
                yield debugCase(5);
            }
            default -> null;
        };
    }

    /** Centre de la case {@code n}. */
    int[] debugCase(int n) { return new int[] {x0 + n * pas + cote / 2, y0 + cote / 2}; }

    /** Centre de la ligne de cette technique, amenée à l'écran d'un coup. */
    int[] debugLigne(FicheScreen s, String id) {
        int i = debugListe().indexOf(id);
        montrer(i);
        defile = defileCible;
        return new int[] {s.lay().listeX + 100, s.lay().panY + 38 + hauts.get(i) + LIGNE_H / 2 - Math.round(defile)};
    }

    List<String> debugListe() { return liste.stream().map(Tech::id).toList(); }

    /** Défilement visé, et le plus loin possible. */
    float[] debugDefile() { return new float[] {defileCible, maxDefile()}; }
}
