package fr.reborn.hud.audit;

import com.mojang.blaze3d.platform.NativeImage;
import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.byakugan.DojutsuCanal;
import fr.reborn.hud.ko.KoClient;
import fr.reborn.hud.ko.KoDebug;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.menu.character.perso.PersoDebug;
import fr.reborn.hud.menu.character.scene.SceneCamera;
import fr.reborn.hud.menu.inventory.InventoryScreen;
import fr.reborn.hud.menu.screens.ConfigShellScreen;
import fr.reborn.hud.menu.settings.GraphismesTab;
import fr.reborn.hud.meteo.MeteoClient;
import fr.reborn.hud.runtime.RebornSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Banc de captures de la lumière, <b>inactif en production</b> ({@code REBORN_LUMIERE_DEBUG=1}, client de dev). Il se joue
 * seul depuis le menu principal : les mêmes cadrages en Normale, en Améliorée puis en Complète. Captures
 * {@code run/screenshots/lumiere/<rang>_<scène>_<lumière>.png}, même rang pour la même scène, puis le jeu se ferme. Sans
 * Reborn Light, seulement la partie Normale.
 *
 * <p>Réglages : {@code REBORN_LUMIERE_NIVEAUX} (0 Normale, 1 Améliorée, 2 Complète, 3 Cinéma ; « 0,1,2 » sinon),
 * {@code REBORN_LUMIERE_FINESSE} (0 à 3, Complète et Cinéma), {@code REBORN_LUMIERE_SCENES} (tout sinon ; des noms parmi
 * {@code lieux} rue, forêt, intérieur, bord d'eau ; {@code ciel} ; {@code meteo} pluie à 30, 75 et 100 %, éclair, abri, bord
 * d'eau, puis les quatre autres à 75 % ; {@code reperes} ; {@code effets} Byakugan, KO, vide noir ; {@code ecrans} création de
 * personnage, inventaire, menu Échap, page « Lumière »). D'autres noms, jamais joués sans être demandés : {@link LumiereEpreuves}.
 *
 * <p><b>Distance de vue</b> ({@code reperes}) : dans chaque météo à 75 %, des piliers noirs tous les 4 blocs
 * ({@link LumiereReperes}). Le journal dit à quelle distance ils disparaissent, et « ÉCHEC » si une lumière s'écarte de plus
 * de 15 % de la Normale : le brouillard de nos tempêtes doit cacher un joueur aussi bien dans toutes.
 *
 * <p>Décor : le plateau du banc du Byakugan ({@link Lot5ByakDebug#decor}), plus une maison, un bassin, un abri et les
 * piliers, dans un monde à part ({@code reborn-banc-lumiere}, ou {@code REBORN_LUMIERE_MONDE} : dossier d'une <b>copie</b>
 * dans {@code saves/}). Les arbres poussent au hasard : pour comparer deux versions au pixel près, {@code REBORN_LUMIERE_DECOR=garde}
 * reprend le décor d'un monde déjà joué (y remettre le dossier {@code players} d'origine). Vues d'un vrai lieu en plus : {@code REBORN_LUMIERE_VUES="nom:x,y,z,lacet,tangage;…"} (jamais écrites dans le dépôt).
 */
public final class LumiereDebug {

    private static final int P = Lot5ByakDebug.P;
    private static final float METEO = 0.75f;
    /** Fin des noms de capture, par niveau. */
    static final String[] SUFFIXES = {"normale", "amelioree", "complete", "cinema"};
    /** Images moyennées pour la distance de vue : gouttes et flocons passent devant les piliers. */
    private static final int IMAGES_REPERES = 5;

    record Meteo(String nom, byte type, float force) {}

    static final List<Meteo> METEOS = List.of(
        new Meteo("pluie_30", MeteoClient.PLUIE, 0.30f), new Meteo("pluie", MeteoClient.PLUIE, METEO),
        new Meteo("pluie_100", MeteoClient.PLUIE, 1f), new Meteo("blizzard", MeteoClient.BLIZZARD, METEO),
        new Meteo("brume", MeteoClient.BRUME, METEO), new Meteo("sable", MeteoClient.SABLE, METEO),
        new Meteo("tempete_sable", MeteoClient.TEMPETE, METEO));

    private static final BancEtapes BANC = new BancEtapes("lumiere-banc");
    private static BancMonde monde;
    private static int ox, oy, oz;
    private static int niveau, rang;
    /** Distance de vue en Normale, par météo : les autres lumières s'y comparent. */
    private static final Map<String, Double> VUE_NORMALE = new HashMap<>();
    /** Réponses du serveur simulé (Byakugan), rendues au tick suivant. */
    private static final ArrayDeque<String> REPONSES = new ArrayDeque<>();

    private LumiereDebug() {}

    public static void init() {
        if (!BancMixins.pose("REBORN_LUMIERE_DEBUG")) return;
        monde = new BancMonde(BANC, System.getenv("REBORN_LUMIERE_MONDE"), "reborn-banc-lumiere");
        BANC.chaqueTick = mc -> {
            monde.tenir(mc);
            String r = REPONSES.poll();
            if (r != null) DojutsuCanal.recevoir(r);
        };
        monde.ouvrir(1920, 1080, 12, null, () -> { });
        boolean decorLa = "garde".equals(BancMonde.env("REBORN_LUMIERE_DECOR", ""));
        BANC.pas("décor", mc -> {
            ox = mc.player.getBlockX();
            oy = mc.player.getBlockY();
            oz = mc.player.getBlockZ();
            RebornSession.debugForceRp = true;
            MeteoClient.heureFigee = 0;   // même rafale et même vent dans les deux lumières
            DojutsuCanal.debugServeur = o -> REPONSES.add(o.has("on") && o.get("on").getAsBoolean()
                ? "{\"v\":1,\"t\":\"byakugan\",\"on\":true,\"portee\":50.0}" : "{\"v\":1,\"t\":\"byakugan\",\"on\":false}");
            DojutsuCanal.recevoir("{\"v\":1,\"t\":\"regles\",\"byakugan\":true,\"portee\":50.0}");
            if (!decorLa) Lot5ByakDebug.decor(mc, ox, oy, oz);
        });
        if (!decorLa) BANC.pas("maison, bassin et abri", mc -> { maison(mc); bassin(mc); abri(mc); });
        BANC.attendre(40);

        for (String mot : BancMonde.env("REBORN_LUMIERE_NIVEAUX", "0,1,2").split(",")) {
            int n = Math.clamp(Integer.parseInt(mot.trim()), LumiereLien.NORMALE, LumiereLien.CINEMA);
            // sans le mod, ou niveau refusé par la machine : la partie ne montrerait rien de plus, elle est sautée
            BANC.condition = n == LumiereLien.NORMALE ? null : () -> LumiereLien.disponible() && LumiereLien.niveauMax() >= n;
            BANC.pas("lumière " + SUFFIXES[n], mc -> { niveau = n; rang = 0; });
            monde.lumiere(n, 40);
            BANC.pas(null, mc -> {
                if (n != LumiereLien.NORMALE && !BancMonde.lumiereLa(n)) {
                    BANC.log.warn("ÉCHEC : la lumière {} ne dessine pas ({})", SUFFIXES[n], LumiereLien.raison());
                }
            });
            scenes();
            LumiereEpreuves.parLumiere(BANC);
            BANC.condition = null;
        }
        LumiereEpreuves.uneFois(BANC);
        BANC.pas("bilan", mc -> {
            BANC.log.info("Reborn Light : {}", !LumiereLien.present() ? "absent, seule la Normale a été jouée"
                : "niveau le plus haut possible ici : " + SUFFIXES[Math.clamp(LumiereLien.niveauMax(), 0, 3)] + " " + LumiereLien.raison());
            MeteoClient.clear();
            KoClient.clear();
            ByakuganClient.clear();
            DojutsuCanal.debugServeur = null;
            RebornSession.debugForceRp = false;
            MeteoClient.heureFigee = Double.NaN;
        });
        BANC.attendre(40);   // les captures finissent de s'écrire
        BANC.pas("fin", mc -> { monde.rendre(mc); mc.stop(); });
        BANC.demarrer();
    }

    /* ================================================================ scènes, jouées une fois par lumière */

    /** Groupe de scènes demandé par {@code REBORN_LUMIERE_SCENES} (tous sans elle). */
    private static boolean voulu(String groupe) {
        String v = BancMonde.env("REBORN_LUMIERE_SCENES", "");
        return v.isEmpty() || Arrays.asList(v.toLowerCase(Locale.ROOT).split("[ ,]+")).contains(groupe);
    }

    /** Épreuve de {@link LumiereEpreuves} demandée par son nom, jamais par défaut. */
    static boolean demande(String groupe) {
        return !BancMonde.env("REBORN_LUMIERE_SCENES", "").isEmpty() && voulu(groupe);
    }

    static BancMonde monde() { return monde; }

    static int x(int dx) { return ox + dx; }

    static int z(int dz) { return oz + dz; }

    /** La lumière jouée en ce moment, telle qu'elle est écrite dans le nom des captures. */
    static String lumiere() { return SUFFIXES[niveau]; }

    /** Niveau écrit dans le nom des captures qui suivent. */
    static void niveau(int n) { niveau = n; }

    private static void scenes() {
        if (voulu("lieux")) {
            vue("rue_midi", -46, 0, 25, -90f, 2f);
            vue("foret_midi", -46, 0, 72, -90f, 2f);
            vue("interieur_lanternes", 18, 0, -38, -62f, 6f);
            vue("bord_eau", 4, 0, -15, -90f, 14f);
            vraisLieux();
        }
        if (voulu("ciel")) vue("ciel", -46, 0, 25, -90f, -35f);
        if (voulu("meteo") || voulu("reperes")) {
            for (Meteo m : METEOS) meteo(m);
            BANC.pas("temps clair", mc -> MeteoClient.clear());
            BANC.jusqua(null, 240, mc -> !MeteoClient.actif());
        }
        if (voulu("effets")) effets();
        if (voulu("ecrans")) {
            ecran("creation_personnage", 40, PersoDebug::ouvrirCreation);
            ecran("inventaire", 30, mc -> mc.setScreenAndShow(new InventoryScreen()));
            ecran("menu_echap", 40, mc -> mc.setScreenAndShow(new PauseScreen(true)));
            ecran("reglage_lumiere", 14, mc -> mc.setScreenAndShow(new ConfigShellScreen(null, ConfigShellScreen.Onglet.GRAPHISMES,
                LumiereLien.present() ? GraphismesTab.LUMIERE : 0)));
        }
    }

    private static void meteo(Meteo m) {
        boolean images = voulu("meteo"), reperes = voulu("reperes") && m.force() == METEO;
        if (!images && !reperes) return;
        placer(-46, 0, 25, -90f, 2f);
        BANC.pas("météo " + m.nom(), mc -> MeteoClient.update(m.type(), m.force()));
        // fondu de sortie de la météo d'avant, puis d'entrée de celle-ci (3 s chacun)
        BANC.jusqua(null, 240, mc -> MeteoClient.type() == m.type());
        // la vie des plus longues volutes : la météo est à sa pleine densité sur l'image
        BANC.attendre(m.type() == MeteoClient.BRUME || m.type() == MeteoClient.BLIZZARD ? 320 : 150);
        if (images) {
            capture("meteo_" + m.nom());
            if (m.force() == METEO) {   // la même, vue sur l'horizon et le ciel (terrain lointain et nuages)
                placer(4, 0, -15, -90f, -4f);
                BANC.attendre(20);
                capture("meteo_" + m.nom() + "_horizon");
            }
            if (m.type() == MeteoClient.PLUIE && m.force() == METEO) {
                placer(4, 0, -15, -90f, 14f);
                BANC.attendre(40);
                capture("pluie_bord_eau");
            }
            if (m.type() == MeteoClient.PLUIE && m.force() == 1f) {
                placer(42, 0, -40, 45f, 10f);   // sous le toit de l'abri, vers le dallage découvert
                BANC.attendre(60);
                capture("pluie_abri");
                placer(4, 0, -15, -90f, -12f);
                BANC.attendre(40);
                // une seule étape : le ciel ne s'illumine que 2 ticks, le changement d'étape attend plusieurs images
                BANC.etape("éclair", (mc, t) -> {
                    if (t == 0) MeteoClient.eclair();
                    else if (t == 1 || t == 3 || t == 6) prendre(mc, "eclair_" + t);
                    return t >= 6;
                });
            }
        }
        if (reperes) reperes(m.nom());
    }

    private static void effets() {
        placer(-46, 0, 25, -90f, 2f);
        BANC.pas("Byakugan", mc -> ByakuganClient.basculer());
        BANC.jusqua("vision établie", 60, mc -> ByakuganClient.niveau() >= 0.999f);
        monde.terrain(20);   // feuillage plein pendant la vision : sections refaites
        capture("byakugan");
        BANC.pas(null, mc -> { if (ByakuganClient.actif()) ByakuganClient.basculer(); });
        BANC.jusqua("vision finie", 60, mc -> !ByakuganClient.filtreVoulu() && !ByakuganClient.filtreAffiche());

        BANC.pas("à terre", mc -> KoClient.update(KoDebug.ko(1, 0, 38, 45, false)));
        BANC.attendre(30);
        capture("ko_a_terre");
        BANC.pas("KO", mc -> { KoClient.event(KoClient.EV_KO); KoClient.update(KoDebug.ko(2, 0, 170, 300, true)); });
        BANC.attendre(12);
        capture("ko");
        BANC.pas(null, mc -> KoClient.clear());
        BANC.jusqua("KO fini", 100, mc -> !KoClient.actif());

        // mise en scène des personnages : tout doit être noir autour du joueur, sans ciel ni nuages
        BANC.pas("vide noir", mc -> {
            Vec3 p = mc.player.position();
            SceneCamera.start(SceneCamera.Shot.look(p.add(4, 1.5, 0), p.add(0, 1, 0), 50));
        });
        BANC.attendre(30);
        capture("vide_noir");
        BANC.pas(null, mc -> SceneCamera.stop());
        BANC.attendre(5);
    }

    /* ================================================================ distance de vue */

    /** Rangée de piliers vue de face : capture, puis distance où ils se perdent, comparée à celle de la Normale. */
    private static void reperes(String nom) {
        placer(-46, 0, -41, -90f, 0f);
        BANC.pas(null, mc -> piliers(mc, "black_concrete"));
        BANC.attendre(100);   // particules et image du mod établies autour de la nouvelle place
        capture("reperes_" + nom);
        double[] somme = new double[LumiereReperes.TOUS.size()];
        int[] lues = new int[1];
        for (int i = 0; i < IMAGES_REPERES; i++) {
            BANC.pas(null, mc -> mesurer(mc, somme, lues));
            BANC.attendre(6);
        }
        BANC.jusqua("lecture des images", 100, mc -> lues[0] == IMAGES_REPERES);
        BANC.pas(null, mc -> {
            double[] c = Arrays.stream(somme).map(v -> v / lues[0]).toArray();
            double vue = LumiereReperes.vue(c);
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < c.length; i++) {
                detail.append(String.format(Locale.ROOT, " %d:%.2f", LumiereReperes.TOUS.get(i).distance(), c[i]));
            }
            if (niveau == LumiereLien.NORMALE) VUE_NORMALE.put(nom, vue);
            double ecart = (vue / VUE_NORMALE.getOrDefault(nom, Double.NaN) - 1) * 100;   // NaN : Normale pas jouée
            BANC.log.info(String.format(Locale.ROOT, "distance de vue, %s, %s : %.1f blocs (%+.0f %% face à la Normale) ; contrastes%s",
                nom, SUFFIXES[niveau], vue, ecart, detail));
            if (Double.isNaN(vue) || Math.abs(ecart) > LumiereReperes.ECART_MAX) {
                BANC.log.warn("ÉCHEC : distance de vue, {}, {} : {}", nom, SUFFIXES[niveau],
                    Double.isNaN(vue) ? "aucun pilier visible" : "trop loin de la Normale");
            }
            piliers(mc, "air");   // les mannequins de l'épreuve « equite » se tiennent au même endroit
        });
    }

    /** Ajoute à {@code somme} le contraste de chaque pilier face à ce qui l'entoure, sur l'image affichée. */
    private static void mesurer(Minecraft mc, double[] somme, int[] lues) {
        double[][] ou = new double[somme.length][];
        for (int i = 0; i < ou.length; i++) {
            LumiereReperes.Repere r = LumiereReperes.TOUS.get(i);
            // un peu au-dessus des yeux : derrière le pilier, le brouillard et non le sol proche
            Vec3 c = new Vec3(ox - 46 + r.dx() + 0.5, P + 2.3, oz - 41 + r.dz() + 0.5);
            Vec3 e = mc.gameRenderer.projectPointToScreen(c), d = mc.gameRenderer.projectPointToScreen(c.add(0, 0, 1));
            ou[i] = new double[] {e.x, Math.abs(e.y), d.x - e.x};
        }
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int w = image.getWidth(), h = image.getHeight();
                for (int i = 0; i < ou.length; i++) {
                    double x = (ou[i][0] + 1) / 2 * w, y = (1 - ou[i][1]) / 2 * h, bloc = ou[i][2] / 2 * w, demi = bloc * 0.25;
                    double gauche = clarte(image, x - bloc * 1.25, y, demi), droite = clarte(image, x + bloc * 1.25, y, demi);
                    // un voisin peut mordre d'un côté (il est noir) : le fond est le plus clair des deux
                    double fond = Double.isNaN(gauche) ? droite : Double.isNaN(droite) ? gauche : Math.max(gauche, droite);
                    double pilier = clarte(image, x, y, demi);
                    somme[i] += Double.isNaN(pilier) || Double.isNaN(fond) ? Double.NaN : LumiereReperes.contraste(pilier, fond);
                }
                lues[0]++;
            }
        });
    }

    /** Clarté moyenne (0 à 1) d'un carré de l'image ; NaN s'il en sort. */
    static double clarte(NativeImage image, double x, double y, double demi) {
        int x0 = (int) Math.round(x - demi), x1 = (int) Math.round(x + demi), y0 = (int) Math.round(y - demi), y1 = (int) Math.round(y + demi);
        if (x0 < 0 || y0 < 0 || x1 >= image.getWidth() || y1 >= image.getHeight()) return Double.NaN;
        double total = 0;
        for (int py = y0; py <= y1; py++) {
            for (int px = x0; px <= x1; px++) {
                int c = image.getPixel(px, py);
                total += 0.299 * ARGB.red(c) + 0.587 * ARGB.green(c) + 0.114 * ARGB.blue(c);
            }
        }
        return total / 255 / ((x1 - x0 + 1) * (y1 - y0 + 1));
    }

    /* ================================================================ outils */

    /** Vue posée sur le plateau (décalages depuis l'origine, connue seulement une fois en jeu), terrain prêt, capture. */
    private static void vue(String nom, int dx, int dy, int dz, float lacet, float tangage) {
        placer(dx, dy, dz, lacet, tangage);
        monde.terrain(60);
        capture(nom);
    }

    static void placer(int dx, int dy, int dz, float lacet, float tangage) {
        BANC.pas(null, mc -> monde.placer(mc, ox + dx + 0.5, P + dy, oz + dz + 0.5, lacet, tangage));
        BANC.attendre(5);
    }

    private static void vraisLieux() {
        for (String v : BancMonde.env("REBORN_LUMIERE_VUES", "").split(";")) {
            String[] nv = v.split(":", 2);
            if (nv.length < 2) continue;
            String[] p = nv[1].split(",");
            if (p.length < 5) continue;
            double[] d = new double[5];
            for (int i = 0; i < 5; i++) d[i] = Double.parseDouble(p[i].trim());
            BANC.pas(null, mc -> monde.placer(mc, d[0], d[1], d[2], (float) d[3], (float) d[4]));
            monde.terrain(120);
            capture("lieu_" + nv[0].trim());
        }
    }

    private static void ecran(String nom, int ticks, Consumer<Minecraft> ouvre) {
        BANC.pas(nom, ouvre);
        BANC.attendre(ticks);
        capture(nom);
        BANC.pas(null, mc -> mc.setScreenAndShow(null));
        BANC.attendre(5);
    }

    static void capture(String nom) {
        BANC.pas(null, mc -> prendre(mc, nom));
    }

    static void prendre(Minecraft mc, String nom) {
        BANC.capture(mc, "lumiere", String.format(Locale.ROOT, "%02d_%s_%s", ++rang, nom, SUFFIXES[niveau]));
    }

    /* ================================================================ décors en plus de ceux du Byakugan */

    /** Pièce de bois fermée, éclairée par des lanternes, avec deux fenêtres au sud (le soleil penché y entre). */
    private static void maison(Minecraft mc) {
        int x0 = ox + 16, x1 = ox + 28, z0 = oz - 40, z1 = oz - 30;
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:spruce_planks hollow", x0, P - 1, z0, x1, P + 4, z1);
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:stone_bricks", x0, P - 1, z0, x1, P - 1, z1);
        for (int x : new int[] {x0 + 3, x0 + 8}) {
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:glass_pane", x, P + 1, z1, x + 1, P + 2, z1);
        }
        for (int[] l : new int[][] {{3, 3}, {9, 3}, {3, 7}, {9, 7}}) {
            BancMonde.cmd(mc, "setblock %d %d %d minecraft:lantern[hanging=true]", x0 + l[0], P + 3, z0 + l[1]);
        }
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:bookshelf", x1 - 1, P, z0 + 2, x1 - 1, P + 1, z0 + 5);
        BancMonde.cmd(mc, "setblock %d %d %d minecraft:crafting_table", x0 + 6, P, z0 + 5);
        BancMonde.cmd(mc, "summon mannequin %d.5 %d %d.5 {Rotation:[118f,0f],Tags:[\"byak5\"]}", x0 + 8, P, z0 + 6);
    }

    /** Bassin de 17 × 15 blocs bordé de sable, trois arbres et une personne sur l'autre rive. */
    private static void bassin(Minecraft mc) {
        int x0 = ox + 7, x1 = ox + 25, z0 = oz - 23, z1 = oz - 7;
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:sand", x0, P - 4, z0, x1, P - 1, z1);
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:sandstone", x0, P - 5, z0, x1, P - 5, z1);
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:water", x0 + 1, P - 3, z0 + 1, x1 - 1, P - 1, z1 - 1);
        for (int dz : new int[] {-22, -15, -8}) {
            BancMonde.cmd(mc, "place feature minecraft:oak %d %d %d", ox + 31, P, oz + dz);
        }
        BancMonde.cmd(mc, "summon mannequin %d.5 %d %d.5 {Rotation:[90f,0f],Tags:[\"byak5\"]}", x1 + 2, P, oz - 13);
        BancMonde.cmd(mc, "kill @e[type=minecraft:item]");
    }

    /** Toit de planches sur quatre poteaux, au-dessus d'un dallage qui en déborde : on y compare le sec et le mouillé. */
    private static void abri(Minecraft mc) {
        int x0 = ox + 35, x1 = ox + 45, z0 = oz - 43, z1 = oz - 33;
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:polished_andesite", ox + 30, P - 1, oz - 45, ox + 46, P - 1, oz - 29);
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:spruce_planks", x0, P + 4, z0, x1, P + 4, z1);
        for (int[] c : new int[][] {{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}}) {
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:spruce_log", c[0], P, c[1], c[0], P + 3, c[1]);
        }
    }

    /** Piliers de 3 blocs, un tous les 4 blocs depuis la caméra ({@link LumiereReperes}). */
    private static void piliers(Minecraft mc, String bloc) {
        for (LumiereReperes.Repere r : LumiereReperes.TOUS) {
            int x = ox - 46 + r.dx(), z = oz - 41 + r.dz();
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:%s", x, P, z, x, P + 2, z, bloc);
        }
    }
}
