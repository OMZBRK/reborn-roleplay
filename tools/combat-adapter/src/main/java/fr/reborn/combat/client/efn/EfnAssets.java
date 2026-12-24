package fr.reborn.combat.client.efn;

import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Les animations du mod, lues dans son propre jar et nulle part ailleurs : ni archive tierce, ni dossier du joueur, ni
 * téléchargement. Remplace la classe du même nom dans le jar « sans tiers » ; ses champs publics sont ceux que le reste du
 * mod lit.
 */
public final class EfnAssets {

    public static final Logger LOG = LoggerFactory.getLogger("Reborn Combat");
    public static final Map<String, BakedClip> CLIPS = new ConcurrentHashMap<>();
    /** Vrai d'emblée : les effets et les icônes sont dans le jar, il n'y a plus de pack à fabriquer. */
    public static volatile boolean packReady = true;
    public static volatile boolean clipsReady;
    public static volatile String error;
    /** Prise du fourreau du katana : sans objet ici, null est prévu par le mod. */
    public static volatile float[] sheathHold;

    private static final String DOSSIER = "/assets/reborn-combat/anims/";

    private EfnAssets() { }

    public static void init(Path jeu) {
        Thread t = new Thread(EfnAssets::charger, "RebornCombat-anims");
        t.setDaemon(true);
        t.start();
    }

    /** {@code liste.txt} : une ligne par animation, « nom fichier ». Une animation illisible n'empêche pas les autres. */
    static void charger() {
        long debut = System.currentTimeMillis();
        try (BufferedReader liste = ouvrir("liste.txt")) {
            for (String l; (l = liste.readLine()) != null; ) {
                String[] p = l.split(" ");
                if (p.length != 2) continue;
                try (BufferedReader r = ouvrir(p[1])) {
                    CLIPS.put(p[0], ClipDirect.lire(p[0], JsonParser.parseReader(r).getAsJsonObject()));
                } catch (IOException | RuntimeException e) {
                    LOG.error("Animation illisible : {}", p[0], e);
                }
            }
            clipsReady = true;
            LOG.info("{} animations chargées en {} ms", CLIPS.size(), System.currentTimeMillis() - debut);
        } catch (IOException e) {
            error = "animations : " + e.getMessage();
            LOG.error("Liste des animations illisible", e);
        }
    }

    private static BufferedReader ouvrir(String fichier) throws IOException {
        InputStream in = EfnAssets.class.getResourceAsStream(DOSSIER + fichier);
        if (in == null) throw new IOException("absent du jar : " + fichier);
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }
}
