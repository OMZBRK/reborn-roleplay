package fr.reborn.hud.audit;

import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.ko.KoClient;
import fr.reborn.hud.ko.KoDebug;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meteo.MeteoClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;

/**
 * Banc de la lumière à la demande ({@code atelier} dans {@code REBORN_LUMIERE_SCENES}, client de dev) : le jeu reste ouvert et joue
 * les ordres déposés dans {@code run/lumiere-atelier.txt}, un par ligne, puis renomme le fichier en {@code .fait}. Pour régler une
 * image sans relancer Minecraft à chaque essai ; avec {@code REBORN_LUMIERE_DEV=1} et {@code -Drebornlight.shaders=<dossier>},
 * {@code cmd rlight reload} relit aussi les programmes graphiques de Reborn Light.
 *
 * <p>Ordres : {@code niveau 0..3}, {@code meteo <type 0..5> <force 0..1>}, {@code place dx dy dz lacet tangage} (depuis l'origine du
 * banc), {@code marche dx dz ticks} (blocs par tick), {@code attendre ticks}, {@code terrain}, {@code capture nom}, {@code cmd …},
 * {@code reglage clé valeur}, {@code eclair}, {@code ko}, {@code byakugan}, {@code debout}, {@code vue yeux|dos|face}, {@code fin}.
 */
final class LumiereAtelier {

    private static final ArrayDeque<String> ORDRES = new ArrayDeque<>();
    private static int reste, charges, stable;
    private static double dx, dz;
    private static boolean marche, lu;

    private LumiereAtelier() {}

    static void jouer(BancEtapes banc) {
        banc.etape("atelier : en attente de run/lumiere-atelier.txt", (mc, t) -> {
            if (marche) {
                BancMonde m = LumiereDebug.monde();
                m.x += dx;
                m.z += dz;
                mc.player.setPos(m.x, mc.player.getY(), m.z);
            }
            if (reste > 0) {
                reste--;
                return false;
            }
            marche = false;
            if (stable >= 0 && stable < 20) {   // terrain demandé : une seconde sans rien de neuf
                int n = mc.level.getChunkSource().getLoadedChunksCount();
                stable = n == charges && mc.levelRenderer.hasRenderedAllSections() ? stable + 1 : 0;
                charges = n;
                return false;
            }
            stable = -1;
            if (ORDRES.isEmpty()) {
                Path f = mc.gameDirectory.toPath().resolve("lumiere-atelier.txt"), fait = f.resolveSibling("lumiere-atelier.fait");
                try {
                    if (lu) {
                        Files.move(f, fait);
                        lu = false;
                        banc.log.info("atelier : fini");
                    } else if (t % 10 == 0 && Files.exists(f)) {
                        Files.deleteIfExists(fait);
                        ORDRES.addAll(Files.readAllLines(f).stream().map(String::trim).filter(l -> !l.isEmpty() && l.charAt(0) != '#').toList());
                        lu = true;
                    }
                } catch (IOException e) {
                    banc.log.warn("atelier : {}", e.toString());
                }
                return false;
            }
            String ordre = ORDRES.poll();
            if (ordre.equals("fin")) return true;
            try {
                faire(banc, mc, ordre.split(" ", 2)[0], ordre.contains(" ") ? ordre.split(" ", 2)[1] : "");
            } catch (RuntimeException e) {
                banc.log.warn("ÉCHEC : atelier, ordre « {} » : {}", ordre, e.toString());
            }
            return false;
        });
    }

    private static void faire(BancEtapes banc, Minecraft mc, String mot, String suite) {
        List<String> a = List.of(suite.split(" "));
        switch (mot) {
            case "niveau" -> {
                int n = Integer.parseInt(suite);
                LumiereLien.niveau(n);
                LumiereDebug.niveau(n);
                reste = 60;
                stable = 0;
            }
            case "meteo" -> MeteoClient.update(Byte.parseByte(a.get(0)), Float.parseFloat(a.get(1)));
            case "place" -> LumiereDebug.monde().placer(mc, LumiereDebug.x(0) + d(a, 0) + 0.5, Lot5ByakDebug.P + d(a, 1), LumiereDebug.z(0) + d(a, 2) + 0.5,
                (float) d(a, 3), (float) d(a, 4));
            case "marche" -> {
                dx = d(a, 0);
                dz = d(a, 1);
                reste = Integer.parseInt(a.get(2));
                marche = true;
            }
            case "attendre" -> reste = Integer.parseInt(suite);
            case "terrain" -> stable = 0;
            case "capture" -> {
                LumiereDebug.prendre(mc, suite);
                reste = 4;
            }
            case "cmd" -> mc.player.connection.sendCommand(suite);
            case "reglage" -> LumiereLien.reglage(a.get(0), Integer.parseInt(a.get(1)));
            case "eclair" -> MeteoClient.eclair();
            case "ko" -> {
                KoClient.event(KoClient.EV_KO);
                KoClient.update(KoDebug.ko(2, 0, 170, 300, true));
            }
            case "byakugan" -> ByakuganClient.basculer();
            case "debout" -> KoClient.clear();
            case "vue" -> mc.options.setCameraType(switch (suite) {
                case "dos" -> CameraType.THIRD_PERSON_BACK;
                case "face" -> CameraType.THIRD_PERSON_FRONT;
                default -> CameraType.FIRST_PERSON;
            });
            default -> banc.log.warn("ÉCHEC : atelier, ordre inconnu : {}", mot);
        }
    }

    private static double d(List<String> a, int i) { return Double.parseDouble(a.get(i)); }
}
