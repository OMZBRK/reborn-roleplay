package fr.reborn.hud.audit;

import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.byakugan.DojutsuCanal;
import fr.reborn.hud.ko.KoClient;
import fr.reborn.hud.ko.KoDebug;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.menu.character.perso.PersoDebug;
import fr.reborn.hud.menu.inventory.InventoryScreen;
import fr.reborn.hud.menu.screens.ConfigShellScreen;
import fr.reborn.hud.menu.settings.GraphismesTab;
import fr.reborn.hud.meteo.MeteoClient;
import fr.reborn.hud.runtime.RebornSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/**
 * Banc de captures de la lumière, <b>inactif en production</b> ({@code REBORN_LUMIERE_DEBUG=1}, client de dev). Il se joue
 * seul depuis le menu principal : les mêmes cadrages en lumière Normale, puis en Améliorée (rue et forêt à midi, intérieur
 * à lanternes, bord d'eau, nos cinq météos à 75 %, Byakugan, KO, création de personnage), et la page « Lumière » des
 * Paramètres. Captures {@code run/screenshots/lumiere/<rang>_<scène>_normale.png} et {@code _amelioree.png}, puis le jeu se
 * ferme. Sans Reborn Light, seulement la moitié Normale.
 *
 * <p>Décor : le plateau du banc du Byakugan ({@link Lot5ByakDebug#decor}), plus une maison et un bassin, dans un monde à
 * part ({@code reborn-banc-lumiere}, ou {@code REBORN_LUMIERE_MONDE} : dossier d'une <b>copie</b> dans {@code saves/}). Vues
 * d'un vrai lieu en plus : {@code REBORN_LUMIERE_VUES="nom:x,y,z,lacet,tangage;…"} (jamais écrites dans le dépôt).
 */
public final class LumiereDebug {

    private static final int P = Lot5ByakDebug.P;
    private static final float METEO = 0.75f;

    private static final BancEtapes BANC = new BancEtapes("lumiere-banc");
    private static BancMonde monde;
    private static int ox, oy, oz;
    private static int niveau, rang;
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
        BANC.pas("décor", mc -> {
            ox = mc.player.getBlockX();
            oy = mc.player.getBlockY();
            oz = mc.player.getBlockZ();
            RebornSession.debugForceRp = true;
            MeteoClient.heureFigee = 0;   // même rafale et même vent dans les deux lumières
            DojutsuCanal.debugServeur = o -> REPONSES.add(o.has("on") && o.get("on").getAsBoolean()
                ? "{\"v\":1,\"t\":\"byakugan\",\"on\":true,\"portee\":50.0}" : "{\"v\":1,\"t\":\"byakugan\",\"on\":false}");
            DojutsuCanal.recevoir("{\"v\":1,\"t\":\"regles\",\"byakugan\":true,\"portee\":50.0}");
            Lot5ByakDebug.decor(mc, ox, oy, oz);
        });
        BANC.pas("maison et bassin", mc -> { maison(mc); bassin(mc); });
        BANC.attendre(40);

        for (int n : new int[] {LumiereLien.NORMALE, LumiereLien.AMELIOREE}) {
            // sans le mod (ou hors service), la moitié Améliorée ne montrerait rien de plus : elle est sautée
            BANC.condition = n == LumiereLien.NORMALE ? null : LumiereLien::disponible;
            BANC.pas("lumière " + (n == 0 ? "Normale" : "Améliorée"), mc -> { niveau = n; rang = 0; });
            monde.lumiere(n, 40);
            BANC.pas(null, mc -> {
                if (n == LumiereLien.AMELIOREE && !LumiereLien.dessine()) {
                    BANC.log.warn("ÉCHEC : la lumière améliorée ne dessine pas ({})", LumiereLien.raison());
                }
            });
            scenes();
            BANC.condition = null;
        }
        BANC.pas("bilan", mc -> {
            if (!LumiereLien.disponible()) {
                BANC.log.warn("moitié Améliorée sautée : {}", LumiereLien.present() ? LumiereLien.raison() : "Reborn Light absent");
            }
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

    private static void scenes() {
        vue("rue_midi", -46, 0, 25, -90f, 2f);
        vue("foret_midi", -46, 0, 72, -90f, 2f);
        vue("interieur_lanternes", 18, 0, -38, -62f, 6f);
        vue("bord_eau", 4, 0, -15, -90f, 14f);
        vraisLieux();

        String[] noms = {"pluie", "blizzard", "brume", "sable", "tempete_sable"};
        byte[] types = {MeteoClient.PLUIE, MeteoClient.BLIZZARD, MeteoClient.BRUME, MeteoClient.SABLE, MeteoClient.TEMPETE};
        placer(-46, 0, 25, -90f, 2f);
        for (int i = 0; i < noms.length; i++) {
            byte type = types[i];
            BANC.pas("météo " + noms[i], mc -> MeteoClient.update(type, METEO));
            // fondu de sortie de la météo d'avant, puis d'entrée de celle-ci (3 s chacun)
            BANC.jusqua(null, 240, mc -> MeteoClient.type() == type);
            // la vie des plus longues volutes : la météo est à sa pleine densité sur l'image
            BANC.attendre(type == MeteoClient.BRUME || type == MeteoClient.BLIZZARD ? 320 : 150);
            capture("meteo_" + noms[i]);
            // la même, vue sur l'horizon et le ciel (terrain lointain et nuages)
            placer(4, 0, -15, -90f, -4f);
            BANC.attendre(20);
            capture("meteo_" + noms[i] + "_horizon");
            placer(-46, 0, 25, -90f, 2f);
        }
        BANC.pas("temps clair", mc -> MeteoClient.clear());
        BANC.jusqua(null, 240, mc -> !MeteoClient.actif());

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

        ecran("creation_personnage", 40, PersoDebug::ouvrirCreation);
        ecran("inventaire", 30, mc -> mc.setScreenAndShow(new InventoryScreen()));
        ecran("menu_echap", 40, mc -> mc.setScreenAndShow(new PauseScreen(true)));
        ecran("reglage_lumiere", 14, mc -> mc.setScreenAndShow(new ConfigShellScreen(null, ConfigShellScreen.Onglet.GRAPHISMES,
            LumiereLien.present() ? GraphismesTab.LUMIERE : 0)));
    }

    /** Vue posée sur le plateau (décalages depuis l'origine, connue seulement une fois en jeu), terrain prêt, capture. */
    private static void vue(String nom, int dx, int dy, int dz, float lacet, float tangage) {
        placer(dx, dy, dz, lacet, tangage);
        monde.terrain(60);
        capture(nom);
    }

    private static void placer(int dx, int dy, int dz, float lacet, float tangage) {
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

    private static void capture(String nom) {
        BANC.pas(null, mc -> BANC.capture(mc, "lumiere", String.format(java.util.Locale.ROOT, "%02d_%s_%s", ++rang, nom,
            niveau == LumiereLien.NORMALE ? "normale" : "amelioree")));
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
}
