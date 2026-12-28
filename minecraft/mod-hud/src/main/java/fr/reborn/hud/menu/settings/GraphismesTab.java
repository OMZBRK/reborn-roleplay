package fr.reborn.hud.menu.settings;

import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.menu.Colors;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Onglet GRAPHISMES (gabarit o2 du lot 3) : Affichage, Rendu, Effets, et Lumière si Reborn Light est installé. Remplace l'onglet Vidéo et les options vidéo de
 * Minecraft (CADRAGE §8.2, §8.4) : <b>uniquement des réglages réellement câblés</b> sur {@code mc.options}, plus la
 * « Taille des menus Reborn » ({@link RebornPrefs#menusPetits}, lue par {@code ui/MenuScale}).
 */
public final class GraphismesTab {

    private GraphismesTab() {}

    /** Images par seconde proposées ; 260 = « Sans limite » (le défaut Reborn, {@code runtime/FpsDefauts}). */
    private static final int[] FPS = {30, 60, 120, 144, 240, 260};
    private static final String[] FPS_LIB = {"30 i/s", "60 i/s", "120 i/s", "144 i/s", "240 i/s", "Sans limite"};

    public static OngletPages onglet() {
        List<OngletPages.Page> pages = new ArrayList<>(List.of(
            new OngletPages.Page("Affichage", new PageReglages(GraphismesTab::affichage), GraphismesTab::resetAffichage),
            new OngletPages.Page("Rendu", new PageReglages(GraphismesTab::rendu), GraphismesTab::resetRendu),
            new OngletPages.Page("Effets", new PageReglages(GraphismesTab::effets), GraphismesTab::resetEffets)));
        // en dernier : les rangs des autres pages ne bougent pas, que le mod soit là ou non
        if (LumiereLien.present()) {
            pages.add(new OngletPages.Page("Lumière", new PageReglages(GraphismesTab::lumiere), LumiereLien::reinitialiser));
        }
        return new OngletPages(pages.toArray(OngletPages.Page[]::new));
    }

    private static Options options() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? null : mc.options;
    }

    // ─── Affichage ───────────────────────────────────────
    private static void affichage(PageReglages p) {
        Options o = options();
        if (o == null) return;
        RebornPrefs prefs = RebornPrefs.INSTANCE;

        p.choix("Taille des menus Reborn", "Automatique : comme avant, à la hauteur de l'écran. Petite : un cran plus petit.",
            new SegmentedControl.Option[] {
                new SegmentedControl.Option("auto", "Automatique"),
                new SegmentedControl.Option("petite", "Petite"),
            },
            prefs.menusPetits ? "petite" : "auto",
            v -> {
                prefs.menusPetits = "petite".equals(v);
                prefs.save();
                SectionedTab.demanderRedimension();
            });

        p.choix("Taille du HUD en jeu", "Barre de vie, rappels, tchat, écrans de Minecraft ; les menus Reborn ne bougent pas.",
            new SegmentedControl.Option[] {
                new SegmentedControl.Option("0", "Auto"),
                new SegmentedControl.Option("1", "1"),
                new SegmentedControl.Option("2", "2"),
                new SegmentedControl.Option("3", "3"),
                new SegmentedControl.Option("4", "4"),
            },
            String.valueOf(o.guiScale().get()),
            v -> applyGuiScale(parseInt(v, 0)));

        p.curseur("Distance de rendu", "Plus haut : plus lourd à charger.", o.renderDistance().get(), 2, 32, "",
            v -> set(o, o.renderDistance(), v));
        p.curseur("Champ de vision", "70 par défaut ; plus large, la vue se déforme sur les bords.", o.fov().get(), 30, 110,
            "", v -> set(o, o.fov(), v));
        p.curseur("Luminosité", null, (int) Math.round(o.gamma().get() * 100), 0, 100, "%",
            v -> set(o, o.gamma(), v / 100.0));
        p.liste("Images par seconde", "Limite du jeu ; 60 suffit en RP.", FPS_LIB, indexFps(o.framerateLimit().get()),
            i -> set(o, o.framerateLimit(), FPS[i]));
        p.bascule("Synchronisation verticale", "Limite les déchirures, plafonne aux Hz de l'écran.", o.enableVsync().get(),
            v -> set(o, o.enableVsync(), v));
        Minecraft mc = Minecraft.getInstance();
        p.bascule("Plein écran", "Aussi avec F11.", mc.options.fullscreen().get(), GraphismesTab::applyFullscreen);
    }

    private static void resetAffichage() {
        Options o = options();
        if (o == null) return;
        RebornPrefs.INSTANCE.menusPetits = false;
        RebornPrefs.INSTANCE.save();
        o.guiScale().set(0);
        o.renderDistance().set(12);
        o.fov().set(70);
        o.gamma().set(0.5);
        o.framerateLimit().set(260);
        o.enableVsync().set(false);
        o.save();
        SectionedTab.demanderRedimension();
    }

    // ─── Rendu ───────────────────────────────────────────
    /**
     * « Fabuleuse » n'est pas proposée : elle demande un contrôle de la carte graphique (écran d'avertissement de Minecraft)
     * et pèse trop pour la cible 4 Go ; elle reste dans les réglages avancés. Des réglages qui ne sont à aucune de nos
     * qualités s'affichent en quatrième valeur, que l'on ne peut pas choisir.
     */
    private static final QualiteGraphique[] QUALITES = QualiteGraphique.values();
    private static final String[] QUALITES_LIB = Stream.of(QUALITES).map(q -> q.libelle).toArray(String[]::new);

    private static String[] avecAutre(String autre) {
        String[] lib = Arrays.copyOf(QUALITES_LIB, QUALITES_LIB.length + 1);
        lib[QUALITES_LIB.length] = autre;
        return lib;
    }

    private static final CloudStatus[] NUAGES = {CloudStatus.OFF, CloudStatus.FAST, CloudStatus.FANCY};
    private static final String[] NUAGES_LIB = {"Aucun", "Rapides", "Détaillés"};
    private static final ParticleStatus[] PARTICULES = {ParticleStatus.ALL, ParticleStatus.DECREASED, ParticleStatus.MINIMAL};
    private static final String[] PARTICULES_LIB = {"Toutes", "Réduites", "Minimales"};

    private static void rendu(PageReglages p) {
        Options o = options();
        if (o == null) return;
        QualiteGraphique q = QualiteGraphique.actuelle(o);
        // « Personnalisée » s'affiche quand un réglage a quitté sa qualité ; un clic repart sur Petit PC
        p.liste("Qualité graphique", "Change d'un coup les réglages ci-dessous et la distance de rendu.",
            q != null ? QUALITES_LIB : avecAutre(o.graphicsPreset().get() == GraphicsPreset.FABULOUS ? "Fabuleuse" : "Personnalisée"),
            q != null ? q.ordinal() : QUALITES.length,
            i -> {
                if (i < QUALITES.length) QUALITES[i].poser(o);
                SectionedTab.demanderRafraichir();
            });
        p.liste("Nuages", null, NUAGES_LIB, Math.max(0, indexOf(NUAGES, o.cloudStatus().get())),
            i -> setPerso(o, o.cloudStatus(), NUAGES[i]));
        p.liste("Particules", "Fumées, étincelles, effets des techniques de Minecraft.", PARTICULES_LIB,
            Math.max(0, indexOf(PARTICULES, o.particles().get())), i -> setPerso(o, o.particles(), PARTICULES[i]));
        p.curseur("Distance de simulation", "Distance où le monde bouge encore autour de toi.",
            o.simulationDistance().get(), 5, 32, "", v -> setPerso(o, o.simulationDistance(), v));
        p.curseur("Distance des entités", "Joueurs, objets et animaux visibles de plus loin.",
            (int) Math.round(o.entityDistanceScaling().get() * 100), 50, 500, "%",
            v -> setPerso(o, o.entityDistanceScaling(), v / 100.0));
        p.bascule("Ombres des entités", null, o.entityShadows().get(), v -> setPerso(o, o.entityShadows(), v));
        p.bascule("Occlusion ambiante", "Ombres douces dans les coins et sous les blocs.", o.ambientOcclusion().get(),
            v -> setPerso(o, o.ambientOcclusion(), v));
        p.curseur("Mélange des biomes", "Transition des couleurs d'herbe et d'eau entre biomes.",
            o.biomeBlendRadius().get(), 0, 7, "", v -> setPerso(o, o.biomeBlendRadius(), v));
    }

    private static void resetRendu() {
        Options o = options();
        if (o == null) return;
        QualiteGraphique.DETAILLEE.poser(o);
    }

    // ─── Effets ──────────────────────────────────────────
    private static void effets(PageReglages p) {
        Options o = options();
        if (o == null) return;
        p.bascule("Balancement de la vue", "La caméra suit le pas.", o.bobView().get(), v -> set(o, o.bobView(), v));
        p.curseur("Distorsion de l'écran", "Nausée, portails.", pct(o.screenEffectScale()), 0, 100, "%",
            v -> set(o, o.screenEffectScale(), v / 100.0));
        p.curseur("Effet de champ de vision", "La vue s'élargit en courant.", pct(o.fovEffectScale()), 0, 100, "%",
            v -> set(o, o.fovEffectScale(), v / 100.0));
        p.curseur("Secousse aux dégâts", "La caméra penche quand tu es touché.", pct(o.damageTiltStrength()), 0, 100, "%",
            v -> set(o, o.damageTiltStrength(), v / 100.0));
        p.curseur("Effet d'obscurité", null, pct(o.darknessEffectScale()), 0, 100, "%",
            v -> set(o, o.darknessEffectScale(), v / 100.0));
        p.bascule("Vignette", "Bords de l'écran assombris.", o.vignette().get(), v -> set(o, o.vignette(), v));
        p.bascule("Éclairs", "Le ciel s'illumine pendant l'orage.", !o.hideLightningFlash().get(),
            v -> set(o, o.hideLightningFlash(), !v));
    }

    private static void resetEffets() {
        Options o = options();
        if (o == null) return;
        o.bobView().set(true);
        o.screenEffectScale().set(1.0);
        o.fovEffectScale().set(1.0);
        o.damageTiltStrength().set(1.0);
        o.darknessEffectScale().set(1.0);
        o.vignette().set(true);
        o.hideLightningFlash().set(false);
        o.save();
    }

    // ─── Lumière (Reborn Light, mod à part) ──────────────
    /** Rang de la page, quand le mod est là (bancs). */
    public static final int LUMIERE = 3;

    /** État du mod à la dernière mise en page : les lignes en dépendent, et il peut changer seul (pack de shaders, panne). */
    private record EtatLumiere(boolean disponible, String raison, int niveau, int max, List<String> reglages) {
        static EtatLumiere lire() {
            return new EtatLumiere(LumiereLien.disponible(), LumiereLien.raison(), LumiereLien.niveau(), LumiereLien.niveauMax(),
                Stream.of(LumiereLien.OMBRES, LumiereLien.LAMPES, LumiereLien.LUEUR, LumiereLien.NETTETE, LumiereLien.NUAGES,
                        LumiereLien.EAU, LumiereLien.VEGETATION, LumiereLien.FINESSE)
                    .filter(cle -> LumiereLien.reglage(cle) >= 0).toList());
        }
    }

    /** Un niveau par rang ({@link LumiereLien#NORMALE} à {@link LumiereLien#CINEMA}) : ce qu'on y gagne, et pour quel PC. */
    private static final String[] NIVEAUX_LIB = {"Normale", "Améliorée", "Complète", "Cinéma"};
    private static final List<String> NIVEAUX_AIDE = List.of(
        "Le jeu tel quel, fluide sur tous les PC.",
        "De vraies ombres et de belles lampes, pour un PC récent.",
        "Nuages en relief, vraie pluie, eau et sols mouillés : carte graphique conseillée.",
        "Tout au maximum, pour un gros PC ou des captures.");
    /** Dans l'ordre des valeurs du mod ({@link LumiereLien#FINESSE}). */
    private static final String[] FINESSE_LIB = {"Automatique", "Pleine", "Qualité", "Vitesse"};

    private static SegmentedControl choixLumiere;

    private static EtatLumiere etatLumiere;
    /** Page ouverte, le mod n'est relu que quatre fois par seconde : cette page est refaite à chaque image. */
    private static final long RELIRE_NANOS = 250_000_000L;
    private static long lumiereLue;

    /**
     * De « Normale » (le mod dort, rien n'est calculé) à « Cinéma ». La phrase sous la ligne dit ce que gagne le choix sous la
     * souris, sinon celui en place. Les autres réglages ne se montrent qu'aux niveaux où ils servent, et seulement ceux que le
     * mod connaît. Un niveau que la machine ne peut pas afficher est gris, et la phrase dit pourquoi.
     * Hors service, la ligne est grise et son aide dit pourquoi. Si un niveau était choisi, elle reste cliquable : le joueur
     * peut revenir sur Normale, au lieu de garder un choix qui échoue à chaque lancement.
     */
    private static void lumiere(PageReglages p) {
        long t = System.nanoTime();
        if (p.miseEnPage() || etatLumiere == null) {
            etatLumiere = EtatLumiere.lire();
            lumiereLue = t;
        } else if (t - lumiereLue >= RELIRE_NANOS) {
            lumiereLue = t;
            if (!EtatLumiere.lire().equals(etatLumiere)) SectionedTab.demanderRafraichir();
        }
        EtatLumiere e = etatLumiere;

        if (!e.disponible() && e.niveau() == LumiereLien.NORMALE) {
            p.grise = true;
            p.valueRow("Lumière", e.raison().isEmpty() ? "La lumière améliorée ne marche pas sur cet ordinateur." : e.raison(),
                "Normale", Colors.FOREGROUND_MUTED);
            return;
        }
        SegmentedControl.Option[] niveaux = new SegmentedControl.Option[NIVEAUX_LIB.length];
        for (int i = 0; i < niveaux.length; i++) {
            niveaux[i] = new SegmentedControl.Option(String.valueOf(i), NIVEAUX_LIB[i], i > e.max());
        }
        p.row("Lumière", null, (cx, cy, cw) -> choixLumiere = p.segments(cx, cy, cw, niveaux, String.valueOf(e.niveau()), v -> {
            LumiereLien.niveau(parseInt(v, LumiereLien.NORMALE));
            SectionedTab.demanderRafraichir();
        }));
        String refus = e.raison().isEmpty() ? "Ta carte graphique ne peut pas afficher ce niveau." : e.raison();
        p.note(aideLumiere(e, choixLumiere.survolee(), refus),
            Stream.concat(NIVEAUX_AIDE.stream(), Stream.of(refus)).toList());
        p.note("Changer de lumière refait le terrain autour de toi : une courte saccade est normale.");
        if (e.niveau() == LumiereLien.NORMALE || !e.disponible()) return;

        basculeLumiere(p, "Ombres du soleil", "Les arbres et les toits font de l'ombre au sol.", LumiereLien.OMBRES);
        curseurLumiere(p, "Force des lampes", "Torches et lanternes. 100 % par défaut.", LumiereLien.LAMPES, 150);
        curseurLumiere(p, "Lueur", "Éclat de ce qui brille. 100 % par défaut.", LumiereLien.LUEUR, 150);
        curseurLumiere(p, "Netteté", "Contours plus marqués. 0 % par défaut : rien d'ajouté.", LumiereLien.NETTETE, 100);
        if (e.niveau() < LumiereLien.COMPLETE) return;

        basculeLumiere(p, "Nuages en relief", "De vrais volumes, avec leur ombre au sol.", LumiereLien.NUAGES);
        basculeLumiere(p, "Eau", "Vagues et reflets.", LumiereLien.EAU);
        basculeLumiere(p, "Végétation au vent", "Les feuilles et l'herbe bougent.", LumiereLien.VEGETATION);
        if (e.reglages().contains(LumiereLien.FINESSE)) {
            p.liste("Finesse de l'image", "Vitesse : monde moins fin, jeu plus fluide.", FINESSE_LIB,
                Math.min(FINESSE_LIB.length - 1, Math.max(0, LumiereLien.reglage(LumiereLien.FINESSE))),
                v -> LumiereLien.reglage(LumiereLien.FINESSE, v));
        }
    }

    /** {@code survole} : rang du choix sous la souris, ou -1. Une raison (pack de shaders, arrêt après une erreur) passe devant. */
    private static String aideLumiere(EtatLumiere e, int survole, String refus) {
        if (survole > e.max()) return refus;
        if (survole >= 0) return NIVEAUX_AIDE.get(survole);
        if (!e.raison().isEmpty()) return e.raison();
        return NIVEAUX_AIDE.get(Math.min(NIVEAUX_AIDE.size() - 1, Math.max(0, e.niveau())));
    }

    private static void basculeLumiere(PageReglages p, String nom, String aide, String cle) {
        if (!etatLumiere.reglages().contains(cle)) return;
        p.bascule(nom, aide, LumiereLien.reglage(cle) > 0, v -> LumiereLien.reglage(cle, v ? 1 : 0));
    }

    private static void curseurLumiere(PageReglages p, String nom, String aide, String cle, int max) {
        if (!etatLumiere.reglages().contains(cle)) return;
        p.curseur(nom, aide, Math.max(0, LumiereLien.reglage(cle)), 0, max, "%", v -> LumiereLien.reglage(cle, v));
    }

    // ─── Outils ──────────────────────────────────────────
    /** Appliqué tout de suite ; {@code options.txt} écrit au relâché d'un curseur ({@link Enregistrement}). */
    private static <T> void set(Options o, OptionInstance<T> opt, T v) {
        opt.set(v);
        Enregistrement.options();
    }

    /**
     * Réglage de rendu : il peut sortir de la qualité affichée, ou y revenir ; la page n'est relue que si elle a changé
     * (et l'écran attend la fin d'un glissé pour la refaire).
     */
    private static <T> void setPerso(Options o, OptionInstance<T> opt, T v) {
        QualiteGraphique avant = QualiteGraphique.actuelle(o);
        GraphicsPreset preset = o.graphicsPreset().get();
        set(o, opt, v);
        if (QualiteGraphique.actuelle(o) != avant || o.graphicsPreset().get() != preset) SectionedTab.demanderRafraichir();
    }

    private static int pct(OptionInstance<Double> opt) {
        return (int) Math.round(opt.get() * 100);
    }

    private static <T> int indexOf(T[] tab, T v) {
        for (int i = 0; i < tab.length; i++) if (tab[i] == v) return i;
        return -1;
    }

    private static int indexFps(int fps) {
        int best = 0;
        for (int i = 1; i < FPS.length; i++) if (Math.abs(FPS[i] - fps) < Math.abs(FPS[best] - fps)) best = i;
        return best;
    }

    private static int parseInt(String v, int def) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** Échelle du HUD (et des écrans de Minecraft) ; re-mise en page immédiate. */
    private static void applyGuiScale(int scale) {
        Options o = options();
        if (o == null) return;
        o.guiScale().set(scale);
        o.save();
        SectionedTab.demanderRedimension();
    }

    /** Bascule le plein écran : l'option prévient la fenêtre, qui change de mode au début de l'image suivante. */
    private static void applyFullscreen(boolean fullscreen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;
        mc.options.fullscreen().set(fullscreen);
        mc.options.save();
    }
}
