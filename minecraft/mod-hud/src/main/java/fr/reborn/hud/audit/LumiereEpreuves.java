package fr.reborn.hud.audit;

import com.google.gson.JsonObject;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.menu.tablist.TabEntry;
import fr.reborn.hud.menu.tablist.TablistData;
import fr.reborn.hud.meteo.MeteoClient;
import fr.reborn.hud.nametag.Nametags;
import fr.reborn.hud.voice.MeBulles;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Épreuves en plus de {@link LumiereDebug}, demandées par leur nom dans {@code REBORN_LUMIERE_SCENES} (jamais jouées sans lui) :
 * <ul>
 *   <li>{@code textes} : noms, hologramme, bulle /me, verre teinté, particules de combat, joueur vu de dos ;</li>
 *   <li>{@code voiles} : les brouillards du jeu (cécité, obscurité, sous l'eau, lave, neige poudreuse) ;</li>
 *   <li>{@code heures} : lever, coucher, nuit claire, lumière invisible posée par le staff, nuit de pluie ;</li>
 *   <li>{@code fondu} : la pluie qui commence puis s'arrête, image par image ;</li>
 *   <li>{@code equite} : quatorze mannequins de 8 à 44 blocs dans chaque météo, leur contraste et la clarté du sol au journal ;</li>
 *   <li>{@code dimensions} : Nether et End, puis retour ;</li>
 *   <li>{@code options} : chaque réglage de Complète et Cinéma coupé à son tour, puis les trois finesses de l'image ;</li>
 *   <li>{@code bascule} : douze changements de lumière à la suite, puis sortie et retour dans le monde. Une fois, à la fin ;</li>
 *   <li>{@code atelier} : le jeu reste ouvert et joue les ordres d'un fichier, voir {@link LumiereAtelier}. Une fois, avant {@code bascule}.</li>
 * </ul>
 */
final class LumiereEpreuves {

    /** Changements de lumière de l'épreuve {@code bascule} : chaque niveau y suit et y précède les trois autres. */
    private static final int[] BASCULES = {2, 0, 3, 1, 2, 3, 0, 1, 3, 2, 1, 0};

    /** Clarté du sol en Normale, par météo, pour l'épreuve {@code equite}. */
    private static final Map<String, Double> SOL_NORMALE = new HashMap<>();

    private static UUID nomme;
    private static int me;

    private LumiereEpreuves() {}

    /* ================================================================ par lumière */

    static void parLumiere(BancEtapes banc) {
        if (LumiereDebug.demande("textes")) textes(banc);
        if (LumiereDebug.demande("voiles")) voiles(banc);
        if (LumiereDebug.demande("heures")) heures(banc);
        if (LumiereDebug.demande("fondu")) fondu(banc);
        if (LumiereDebug.demande("equite")) equite(banc);
        if (LumiereDebug.demande("dimensions")) dimensions(banc);
        if (LumiereDebug.demande("options")) options(banc);
    }

    /**
     * Ce que les piliers noirs ({@link LumiereReperes}) ne disent pas : jusqu'où l'on reconnaît une personne sous la pluie, et si le
     * sol proche garde sa clarté. Une seule image par mesure : les gouttes et les flocons cachent aussi. À lire au journal, d'une
     * lumière à l'autre ; seul un sol trop sombre ou trop clair est un échec.
     */
    private static void equite(BancEtapes banc) {
        LumiereDebug.placer(-44, 0, -23, -90f, 0f);
        banc.pas("mannequins", mc -> {
            BancMonde.cmd(mc, "kill @e[tag=epreuve]");
            for (int i = 0; i < LumiereReperes.MANNEQUINS.length; i++) {
                Vec3 p = mannequinA(i);
                BancMonde.cmd(mc, "summon mannequin %.2f %d %.2f {Rotation:[%.0ff,0f],Tags:[\"epreuve\"]}", p.x, Lot5ByakDebug.P, p.z,
                    90 + LumiereReperes.angleMannequin(i));
            }
        });
        for (LumiereDebug.Meteo m : LumiereDebug.METEOS) {
            banc.pas("équité, " + m.nom(), mc -> MeteoClient.update(m.type(), m.force()));
            banc.jusqua(null, 240, mc -> MeteoClient.type() == m.type());
            banc.attendre(320);
            LumiereDebug.capture("equite_" + m.nom());
            boolean[] lue = new boolean[1];
            banc.pas(null, mc -> { lue[0] = false; silhouettes(banc, mc, m.nom(), lue); });
            banc.jusqua("lecture de l'image", 100, mc -> lue[0]);
        }
        banc.pas(null, mc -> { BancMonde.cmd(mc, "kill @e[tag=epreuve]"); MeteoClient.clear(); });
        banc.jusqua(null, 240, mc -> !MeteoClient.actif());
    }

    private static Vec3 mannequinA(int i) {
        double a = Math.toRadians(LumiereReperes.angleMannequin(i)), d = LumiereReperes.MANNEQUINS[i];
        return new Vec3(LumiereDebug.x(-44) + 0.5 + d * Math.cos(a), Lot5ByakDebug.P, LumiereDebug.z(-23) + 0.5 + d * Math.sin(a));
    }

    private static void silhouettes(BancEtapes banc, Minecraft mc, String nom, boolean[] lue) {
        int n = LumiereReperes.MANNEQUINS.length;
        double[][] ou = new double[n][];
        for (int i = 0; i < n; i++) {
            // la poitrine, sous la ligne des yeux : la moitié basse de l'image
            Vec3 c = mannequinA(i).add(0, 1.1, 0), yeux = mc.gameRenderer.mainCamera().position(), vers = c.subtract(yeux);
            Vec3 e = mc.gameRenderer.projectPointToScreen(c), b = mc.gameRenderer.projectPointToScreen(yeux.add(vers.yRot((float) Math.toRadians(3))));
            ou[i] = new double[] {e.x, Math.abs(e.y), Math.abs(b.x - e.x), 0.15 / LumiereReperes.MANNEQUINS[i]};
        }
        String lumiere = LumiereDebug.lumiere();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int w = image.getWidth(), h = image.getHeight();
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    double x = (ou[i][0] + 1) / 2 * w, y = (1 + ou[i][1]) / 2 * h, demi = Math.max(1, ou[i][3] * h * 0.6), cote = ou[i][2] / 2 * w;
                    double fond = (LumiereDebug.clarte(image, x - cote, y, demi) + LumiereDebug.clarte(image, x + cote, y, demi)) / 2;
                    s.append(String.format(Locale.ROOT, " %d:%.2f", LumiereReperes.MANNEQUINS[i],
                        Math.abs(1 - LumiereDebug.clarte(image, x, y, demi) / Math.max(fond, 1e-3))));
                }
                double sol = LumiereDebug.clarte(image, w * 0.5, h * 0.84, h * 0.06);
                if (lumiere.equals("normale")) SOL_NORMALE.put(nom, sol);
                double ecart = (sol / SOL_NORMALE.getOrDefault(nom, Double.NaN) - 1) * 100;   // NaN : Normale pas jouée
                banc.log.info(String.format(Locale.ROOT, "équité, %s, %s : sol %.2f (%+.0f %% face à la Normale) ; mannequins%s", nom, lumiere, sol, ecart, s));
                if (Math.abs(ecart) > LumiereReperes.ECART_SOL) banc.log.warn("ÉCHEC : clarté du sol, {}, {}", nom, lumiere);
            } finally {
                lue[0] = true;
            }
        });
    }

    private static void textes(BancEtapes banc) {
        LumiereDebug.placer(-10, 0, 25, -90f, 2f);
        banc.pas("textes et effets", mc -> {
            int x = LumiereDebug.x(-4), y = Lot5ByakDebug.P, z = LumiereDebug.z(25);
            BancMonde.cmd(mc, "kill @e[tag=epreuve]");
            BancMonde.cmd(mc, "summon mannequin %d.5 %d %d.5 {Rotation:[90f,0f],Tags:[\"epreuve\"]}", x, y, z + 1);
            BancMonde.cmd(mc, "summon text_display %d.5 %d.6 %d.5 {Tags:[\"epreuve\"],billboard:\"center\",text:{text:\"Place du village\\nPetit texte d'hologramme, 0123456789\"}}",
                x + 1, y + 2, z - 2);
            BancMonde.cmd(mc, "summon item_display %d.5 %d.0 %d.5 {Tags:[\"epreuve\"],item:{id:\"minecraft:iron_sword\"}}", x, y + 1, z + 3);
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:light_blue_stained_glass", x + 2, y, z - 1, x + 2, y + 1, z);
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:glass", x + 2, y, z - 4, x + 2, y + 1, z - 3);
        });
        banc.jusqua("mannequin", 100, mc -> mannequin(mc) != null);
        banc.pas(null, mc -> {
            Entity m = mannequin(mc);
            if (m == null) return;
            nomme = m.getUUID();
            Nametags.DEBUG_NOMS.put(nomme, new TablistData.RpName("Ren Hyūga", TabEntry.Relation.CONNAISSANCE, 0, null, null));
            bulle(m, "pose son sac et regarde la pluie tomber sur la place");
        });
        banc.attendre(20);
        LumiereDebug.capture("textes");
        // pluie d'effets : ceux des sorts et du combat passent par les particules du jeu
        for (int i = 0; i < 6; i++) {
            banc.pas(null, mc -> {
                int x = LumiereDebug.x(-5), y = Lot5ByakDebug.P + 1, z = LumiereDebug.z(25);
                for (String p : new String[] {"flame 0.3 0.3 0.3 0.05 30", "soul_fire_flame 0.3 0.3 0.3 0.05 30", "sweep_attack 0.6 0.3 0.6 0 3",
                        "enchanted_hit 0.4 0.4 0.4 0.2 20", "electric_spark 0.5 0.5 0.5 0.3 20", "large_smoke 0.3 0.1 0.3 0.02 6",
                        "dust{color:[0.2,0.6,1.0],scale:1.5} 0.5 0.6 0.5 0 25"}) {
                    BancMonde.cmd(mc, "particle %s", String.format(Locale.ROOT, "%s %d.5 %d.3 %d.5 %s", p.split(" ", 2)[0], x, y, z - 1, p.split(" ", 2)[1]));
                }
            });
            banc.attendre(3);
        }
        LumiereDebug.capture("effets_combat");
        banc.pas(null, mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        banc.attendre(15);
        LumiereDebug.capture("joueur_de_dos");
        banc.pas(null, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            int x = LumiereDebug.x(-2), y = Lot5ByakDebug.P, z = LumiereDebug.z(25);
            BancMonde.cmd(mc, "kill @e[tag=epreuve]");
            BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:air", x, y, z - 4, x, y + 1, z);
            MeBulles.vider();
            if (nomme != null) Nametags.DEBUG_NOMS.remove(nomme);
        });
        banc.attendre(5);
    }

    private static void voiles(BancEtapes banc) {
        LumiereDebug.placer(-46, 0, 25, -90f, 2f);
        for (String effet : new String[] {"blindness", "darkness", "night_vision"}) {
            banc.pas("voile " + effet, mc -> BancMonde.cmd(mc, "effect give @s minecraft:%s 60 0 true", effet));
            banc.attendre(60);
            LumiereDebug.capture("voile_" + effet);
            banc.pas(null, mc -> BancMonde.cmd(mc, "effect clear @s"));
            banc.attendre(40);
        }
        LumiereDebug.placer(12, -3, -15, -90f, -8f);   // au fond du bassin, regard vers la rive
        banc.attendre(60);
        LumiereDebug.capture("voile_sous_eau");
        // dans un cube de verre posé en l'air : le bassin changerait la lave en obsidienne
        for (String bloc : new String[] {"lava", "powder_snow"}) {
            banc.pas(null, mc -> cube(mc, bloc));
            LumiereDebug.placer(12, 31, -15, -90f, 5f);
            banc.attendre(30);
            LumiereDebug.capture("voile_" + bloc);
        }
        banc.pas(null, mc -> cube(mc, "air"));
        banc.attendre(10);
    }

    private static void cube(Minecraft mc, String bloc) {
        int x = LumiereDebug.x(12), y = Lot5ByakDebug.P + 30, z = LumiereDebug.z(-15);
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:%s", x - 3, y, z - 3, x + 3, y + 5, z + 3, "air".equals(bloc) ? "air" : "glass");
        BancMonde.cmd(mc, "fill %d %d %d %d %d %d minecraft:%s", x - 2, y + 1, z - 2, x + 2, y + 4, z + 2, bloc);
    }

    private static void heures(BancEtapes banc) {
        String[][] h = {{"lever", "23300"}, {"coucher", "12500"}, {"nuit", "18000"}};
        for (String[] e : h) {
            LumiereDebug.placer(4, 0, -15, "lever".equals(e[0]) ? -90f : "coucher".equals(e[0]) ? 90f : -60f, -6f);
            banc.pas("heure " + e[0], mc -> BancMonde.cmd(mc, "time set %s", e[1]));
            banc.attendre(100);
            LumiereDebug.capture("heure_" + e[0]);
        }
        LumiereDebug.placer(-46, 0, 25, -90f, 2f);
        banc.attendre(60);
        LumiereDebug.capture("nuit_rue");
        // une lumière invisible, telle que le staff en pose (docs/technique/LUMIERES_POSEES.md) : le sol s'éclaire, aucun bloc ne se voit
        banc.pas(null, mc -> BancMonde.cmd(mc, "setblock %d %d %d minecraft:light[level=15]", LumiereDebug.x(-40), Lot5ByakDebug.P + 1, LumiereDebug.z(25)));
        banc.attendre(60);
        LumiereDebug.capture("nuit_lumiere_posee");
        banc.pas(null, mc -> BancMonde.cmd(mc, "setblock %d %d %d minecraft:air", LumiereDebug.x(-40), Lot5ByakDebug.P + 1, LumiereDebug.z(25)));
        banc.pas(null, mc -> MeteoClient.update(MeteoClient.PLUIE, 0.75f));
        banc.attendre(260);
        LumiereDebug.capture("nuit_pluie");
        banc.pas(null, mc -> { MeteoClient.clear(); BancMonde.cmd(mc, "time set 6000"); });
        banc.jusqua(null, 240, mc -> !MeteoClient.actif());
        banc.attendre(60);
    }

    /** En Normale et en Améliorée, le mod ignore ces réglages : les captures doivent toutes se ressembler. */
    private static void options(BancEtapes banc) {
        String[][] essais = {{LumiereLien.NUAGES, "0", "1"}, {LumiereLien.EAU, "0", "1"}, {LumiereLien.VEGETATION, "0", "1"},
            {LumiereLien.FINESSE, "1", "0"}, {LumiereLien.FINESSE, "2", "0"}, {LumiereLien.FINESSE, "3", "0"}};
        LumiereDebug.placer(4, 0, -15, -90f, -4f);
        for (String[] e : essais) {
            banc.pas("réglage " + e[0] + " " + e[1], mc -> LumiereLien.reglage(e[0], Integer.parseInt(e[1])));
            banc.attendre(80);
            LumiereDebug.capture("option_" + e[0] + "_" + e[1]);
            banc.pas(null, mc -> LumiereLien.reglage(e[0], Integer.parseInt(e[2])));
            banc.attendre(20);
        }
    }

    private static void fondu(BancEtapes banc) {
        LumiereDebug.placer(4, 0, -15, -90f, -4f);
        banc.attendre(40);
        banc.etape("la pluie commence", (mc, t) -> {
            if (t == 0) MeteoClient.update(MeteoClient.PLUIE, 0.75f);
            if (t % 20 == 0 && t <= 100) LumiereDebug.prendre(mc, "fondu_debut_" + t);
            return t >= 300;
        });
        banc.etape("la pluie s'arrête", (mc, t) -> {
            if (t == 0) MeteoClient.clear();
            if (t % 40 == 0 && (t <= 200 || t % 200 == 0)) LumiereDebug.prendre(mc, "fondu_fin_" + t);
            return t >= 600;
        });
    }

    private static void dimensions(BancEtapes banc) {
        for (String d : new String[] {"the_nether", "the_end"}) {
            banc.pas("dimension " + d, mc -> {
                BancMonde.cmd(mc, "execute in minecraft:%s run tp @s 0.5 100 0.5 0 5", d);
            });
            banc.jusqua(d, 600, mc -> BancMonde.enJeu(mc) && mc.level.dimension().identifier().getPath().equals(d));
            banc.pas(null, mc -> LumiereDebug.monde().tenirIci(0.5, 100, 0.5, 0f, 5f));
            LumiereDebug.monde().terrain(60);
            banc.pas(null, mc -> BancMonde.cmd(mc, "fill -8 99 -2 8 108 24 minecraft:air"));   // une salle dans la roche du Nether
            LumiereDebug.monde().terrain(200);
            LumiereDebug.capture("monde_" + d);
        }
        banc.pas("retour", mc -> BancMonde.cmd(mc, "execute in minecraft:overworld run tp @s %d %d %d", LumiereDebug.x(-46), Lot5ByakDebug.P, LumiereDebug.z(25)));
        banc.jusqua("monde normal", 600, mc -> BancMonde.enJeu(mc) && mc.level.dimension().identifier().getPath().equals("overworld"));
        LumiereDebug.placer(-46, 0, 25, -90f, 2f);
        LumiereDebug.monde().terrain(100);
        LumiereDebug.capture("monde_retour");
    }

    /* ================================================================ une fois, à la fin */

    static void uneFois(BancEtapes banc) {
        if (LumiereDebug.demande("atelier")) LumiereAtelier.jouer(banc);
        if (!LumiereDebug.demande("bascule")) return;
        LumiereDebug.placer(-46, 0, 25, -90f, 2f);
        banc.pas("pluie pendant les changements", mc -> MeteoClient.update(MeteoClient.PLUIE, 0.75f));
        for (int i = 0; i < BASCULES.length; i++) {
            int n = BASCULES[i], tour = i + 1;
            banc.pas("changement " + tour + " vers " + LumiereDebug.SUFFIXES[n], mc -> { });
            LumiereDebug.monde().lumiere(n, 40);
            banc.pas(null, mc -> {
                boolean bon = n == LumiereLien.NORMALE ? !LumiereLien.dessine() : BancMonde.lumiereLa(n);
                memoire(banc, "changement " + tour + ", " + LumiereDebug.SUFFIXES[n] + (bon ? "" : " (ÉCHEC : pas ce niveau, " + LumiereLien.raison() + ")"));
                LumiereDebug.niveau(n);
                LumiereDebug.prendre(mc, "bascule_" + tour);
            });
        }
        // très vite, sans attendre le terrain : deux clics de suite dans la page « Lumière »
        banc.etape("changements serrés", (mc, t) -> {
            if (t % 3 == 0) LumiereLien.niveau(t / 3 % 4);
            return t >= 36;
        });
        for (int n : new int[] {LumiereLien.COMPLETE, LumiereLien.NORMALE}) {
            LumiereDebug.monde().lumiere(n, 40);
            banc.pas(null, mc -> { LumiereDebug.niveau(n); LumiereDebug.prendre(mc, "sortie_avant"); });
            banc.attendre(5);
            banc.pas("sortie du monde", mc -> {
                mc.level.disconnect(Component.literal("banc"));
                mc.disconnect(new TitleScreen(), false);
            });
            banc.jusqua("menu principal", 600, mc -> mc.level == null && mc.gui.screen() instanceof TitleScreen);
            banc.attendre(60);
            banc.pas(null, mc -> { LumiereDebug.prendre(mc, "menu_principal"); memoire(banc, "au menu, " + LumiereDebug.SUFFIXES[n]); });
            banc.pas("retour dans le monde", mc -> LumiereDebug.monde().rouvrir(mc));
            banc.jusqua("retour en jeu", 2400, mc -> BancMonde.enJeu(mc) && mc.getSingleplayerServer() != null);
            banc.attendre(40);
            LumiereDebug.placer(-46, 0, 25, -90f, 2f);
            LumiereDebug.monde().lumiere(n, 60);
            banc.pas(null, mc -> { LumiereDebug.prendre(mc, "sortie_apres"); memoire(banc, "revenu, " + LumiereDebug.SUFFIXES[n]); });
            banc.attendre(5);
        }
    }

    /** Mémoire Java après ramassage ; celle du programme entier se lit dehors, à l'heure de cette ligne. */
    private static void memoire(BancEtapes banc, String quand) {
        System.gc();
        Runtime r = Runtime.getRuntime();
        banc.log.info(String.format(Locale.ROOT, "mémoire, %s : %d Mo dans Java", quand, (r.totalMemory() - r.freeMemory()) >> 20));
    }

    /* ================================================================ outils */

    private static Entity mannequin(Minecraft mc) {
        Entity m = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Mannequin && e.distanceTo(mc.player) < 9f && (m == null || e.distanceTo(mc.player) < m.distanceTo(mc.player))) m = e;
        }
        return m;
    }

    /** Un /me par le même chemin qu'un message du serveur (20 s, portée 16). */
    private static void bulle(Entity qui, String texte) {
        JsonObject o = new JsonObject();
        o.addProperty("v", 1);
        o.addProperty("t", "me");
        o.addProperty("id", qui.getId());
        o.addProperty("u", qui.getUUID().toString());
        o.addProperty("texte", texte);
        o.addProperty("ms", 12_000);
        o.addProperty("r", 16);
        o.addProperty("n", ++me);
        MeBulles.debugRecevoir(o.toString());
    }
}
