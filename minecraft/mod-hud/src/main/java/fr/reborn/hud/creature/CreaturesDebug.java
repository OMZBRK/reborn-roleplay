package fr.reborn.hud.creature;

import com.sun.management.ThreadMXBean;
import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.mixin.HudAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Bancs des créatures, <b>inactifs en production</b> (variables d'environnement, {@code ./gradlew runClient}, jamais de
 * serveur) : des cochons d'un monde local, sans intelligence, marqués créatures côté client comme le ferait le serveur.
 *
 * <ul>
 * <li>{@code REBORN_CREATURES_DEBUG=1} : captures dans {@code run/screenshots/creatures/}, puis le jeu se ferme ;</li>
 * <li>{@code REBORN_CREATURES=banc} : 30 cochons contre 30 créatures, deux fois ; temps par image, images par seconde et mémoire
 *     jetée par image au journal, face aux seuils du contrat, puis le jeu se ferme ;</li>
 * <li>{@link #poser} : même groupe, appelé par le banc de mesure général ({@code REBORN_PERF_CASES}, case « creatures30 »).</li>
 * </ul>
 *
 * <p><b>Le pack</b> : les modèles ne sont pas dans le dépôt. Copier le dossier converti (celui qui contient {@code pack.mcmeta})
 * dans {@code run/resourcepacks/reborn-creatures}. Le banc l'ajoute tout seul aux packs actifs, pour cette séance seulement.
 */
public final class CreaturesDebug {

    private static final Logger LOG = CreatureEspeces.LOG;
    private static final String PACK = "file/reborn-creatures", MONDE = "reborn-creatures", MARQUE = "reborn_creatures";
    /** Seuils du contrat (§8), créatures moins cochons. */
    private static final double MS_MAX = 2, PERTE_MAX = 15, KO_MAX = 100;

    private record Etape(String nom, int delai, Predicate<Minecraft> action) {}

    private static final List<Etape> ETAPES = new ArrayList<>();
    private static int etape, attente;
    private static boolean packDemande;
    private static double x, y, z;
    private static float lacet, tangage;
    /** Créature déplacée à chaque tick, pour la faire marcher ; blocs par tick vers l'est. */
    private static volatile Pig marcheur;
    private static volatile double pas;

    private CreaturesDebug() {}

    public static void init() {
        boolean captures = System.getenv("REBORN_CREATURES_DEBUG") != null, banc = "banc".equals(System.getenv("REBORN_CREATURES"));
        String cases = System.getenv("REBORN_PERF_CASES");
        if (!captures && !banc && (cases == null || !cases.contains("creatures"))) return;
        if (captures) captures();
        else if (banc) banc();
        if (!ETAPES.isEmpty()) attente = ETAPES.getFirst().delai;
        ClientTickEvents.END_CLIENT_TICK.register(CreaturesDebug::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.gui.overlay() != null) return;
        if (!packDemande) {
            packDemande = true;
            activerPack(mc);
            return;
        }
        if (etape >= ETAPES.size()) return;
        if (mc.player != null && x != 0) tenir(mc);
        if (attente > 0) {
            attente--;
            return;
        }
        Etape e = ETAPES.get(etape);
        try {
            if (!e.action.test(mc)) return;
        } catch (RuntimeException ex) {
            LOG.error("[creatures] ÉCHEC, étape « {} »", e.nom, ex);
            etape = ETAPES.size();
            mc.stop();
            return;
        }
        if (++etape < ETAPES.size()) attente = ETAPES.get(etape).delai;
    }

    private static void activerPack(Minecraft mc) {
        var depot = mc.getResourcePackRepository();
        depot.reload();
        if (!depot.isAvailable(PACK)) {
            LOG.error("[creatures] pack absent : copier le dossier converti dans {}", new File(mc.gameDirectory, "resourcepacks/reborn-creatures"));
        } else if (depot.addPack(PACK)) {
            mc.reloadResourcePacks();
        }
    }

    /* ================================================================ groupe */

    /**
     * Pose {@code n} créatures devant le joueur, en solo, à la place des précédentes ; 0 les retire. Les espèces du pack
     * alternent. Appelé aussi par son nom depuis le banc de mesure général.
     */
    public static void poser(int n) { groupe(n, true); }

    private static void groupe(int n, boolean creatures) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() == null) throw new IllegalStateException("monde solo seulement");
        List<CreatureEspece> especes = especes();
        if (n > 0 && creatures && especes.isEmpty()) {
            throw new IllegalStateException("aucun modèle chargé : le pack manque dans run/resourcepacks/reborn-creatures");
        }
        double angle = Math.toRadians(mc.player.getYRot()), avantX = -Math.sin(angle), avantZ = Math.cos(angle);
        double px = mc.player.getX(), pz = mc.player.getZ();
        serveur(mc, monde -> {
            retirer(monde);
            for (int i = 0; i < n; i++) {
                double cote = (i % 6 - 2.5) * 2.2, devant = 6 + i / 6 * 2.8;
                double ex = px + avantX * devant - avantZ * cote, ez = pz + avantZ * devant + avantX * cote;
                int sol = monde.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(ex), (int) Math.floor(ez));
                creer(mc, monde, creatures ? especes.get(i % especes.size()).id : null, ex, sol, ez, i * 47 % 360);
            }
        });
    }

    private static List<CreatureEspece> especes() {
        List<CreatureEspece> l = new ArrayList<>(CreatureEspeces.toutes());
        l.sort(Comparator.comparing(e -> e.id));
        return l;
    }

    private static void serveur(Minecraft mc, Consumer<ServerLevel> action) {
        var srv = mc.getSingleplayerServer();
        var dimension = mc.level.dimension();
        srv.execute(() -> action.accept(srv.getLevel(dimension)));
    }

    private static void retirer(ServerLevel monde) {
        marcheur = null;
        List<Entity> anciens = new ArrayList<>();
        for (Entity e : monde.getAllEntities()) {
            if (e.entityTags().contains(MARQUE)) anciens.add(e);
        }
        anciens.forEach(Entity::discard);
    }

    /** Un cochon immobile et muet ; avec une espèce, le client apprend qu'il est une créature. */
    private static Pig creer(Minecraft mc, ServerLevel monde, String espece, double x, double y, double z, float lacet) {
        Pig p = EntityTypes.PIG.create(monde, EntitySpawnReason.COMMAND);
        p.setNoAi(true);
        p.setSilent(true);
        p.setPersistenceRequired();
        p.addTag(MARQUE);
        p.snapTo(x, y, z, lacet, 0);
        p.setYBodyRot(lacet);
        p.setYHeadRot(lacet);
        monde.addFreshEntity(p);
        if (espece != null) dire(mc, p.getId(), espece, CreaturePayload.RIEN);
        return p;
    }

    private static void dire(Minecraft mc, int entite, String espece, int action) {
        mc.execute(() -> CreaturesClient.recevoir(new CreaturePayload(entite, action, 0, espece)));
    }

    /* ================================================================ étapes communes */

    private static void pas(String nom, int delai, Consumer<Minecraft> action) {
        ETAPES.add(new Etape(nom, delai, mc -> {
            action.accept(mc);
            return true;
        }));
    }

    private static void attendre(String nom, Predicate<Minecraft> fini) { ETAPES.add(new Etape(nom, 0, fini)); }

    /** Ouvre le monde plat du banc depuis le menu (un monde déjà ouvert est gardé), pose le joueur en l'air, règle le jeu. */
    private static void entrer() {
        pas("ouverture du monde", 40, mc -> {
            if (especes().isEmpty()) throw new IllegalStateException("aucun modèle chargé, le banc s'arrête");
            if (mc.level != null) return;
            boolean existe = mc.getLevelSource().levelExists(MONDE);
            mc.schedule(() -> {   // l'ouverture tourne en boucle sur place : jamais au milieu d'un tick
                var ouvre = mc.createWorldOpenFlows();
                if (existe) ouvre.openWorld(MONDE, () -> LOG.error("[creatures] ouverture refusée : {}", MONDE));
                else ouvre.createFreshLevel(MONDE,
                    new LevelSettings(MONDE, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1, false, false),
                    r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.gui.screen());
            });
        });
        attendre("entrée dans le monde", mc -> mc.player != null && mc.level != null && !(mc.gui.screen() instanceof LevelLoadingScreen));
        pas("réglages", 40, mc -> {
            mc.setScreenAndShow(null);
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            mc.options.bobView().set(false);
            mc.options.fov().set(70);
            RebornCamera.INSTANCE.setMode(RebornCamera.Mode.VANILLA);
            for (String c : new String[] {"gamemode creative", "gamerule send_command_feedback false", "gamerule advance_time false",
                "gamerule advance_weather false", "gamerule spawn_mobs false", "gamerule mob_drops false", "time set 6000", "weather clear 1000000"}) {
                mc.player.connection.sendCommand(c);
            }
            x = Math.floor(mc.player.getX()) + 0.5;
            z = Math.floor(mc.player.getZ()) + 0.5;
            y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
            regarder(mc, 0.4, 6);
            ((HudAccessor) (Object) mc.gui.hud).reborn$setHidden(true);
        });
    }

    /** Joueur face au sud (+Z), à cette hauteur au-dessus du sol. */
    private static void regarder(Minecraft mc, double hauteur, float versLeBas) {
        lacet = 0;
        tangage = versLeBas;
        mc.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f 0 %.1f", x, y + hauteur, z, versLeBas));
    }

    private static void tenir(Minecraft mc) {
        var a = mc.player.getAbilities();
        if (a.mayfly && !a.flying) {
            a.flying = true;
            mc.player.onUpdateAbilities();
        }
        mc.player.setDeltaMovement(0, 0, 0);
        mc.player.setYRot(lacet);
        mc.player.setXRot(tangage);
        mc.gui.hud.getChat().clearMessages(false);
        Pig p = marcheur;
        if (p != null) serveur(mc, m -> p.setPos(p.getX() + pas, p.getY(), p.getZ()));
    }

    /* ================================================================ captures */

    private static void captures() {
        entrer();
        // les espèces ne sont connues qu'ici : leurs étapes s'ajoutent au moment de jouer
        pas("liste des espèces", 20, mc -> {
            for (CreatureEspece e : especes()) uneEspece(e.id);
            ensemble();
        });
    }

    private static void uneEspece(String id) {
        pas(id + " : repos", 5, mc -> seule(mc, id, 0, 4.2, -125, 0));
        capture(id + "_repos", 30);
        pas(id + " : marche", 1, mc -> seule(mc, id, 1.8, 4.2, -90, 0.06));
        capture(id + "_marche", 30);
        pas(id + " : course", 1, mc -> seule(mc, id, 5, 5.5, -90, 0.25));
        capture(id + "_course", 20);
        pas(id + " : attaque", 1, mc -> seule(mc, id, 0, 4.2, -125, 0));
        pas(id + " : attaque", 20, mc -> agir(mc, id, CreaturePayload.ATTAQUE));
        capture(id + "_attaque", 7);
        pas(id + " : mort", 30, mc -> serveur(mc, m -> marcheur.kill(m)));
        capture(id + "_mort", 15);
    }

    private static void ensemble() {
        pas("loin", 20, mc -> {
            mc.options.fov().set(30);
            rangee(mc, 20, -125, null);
        });
        capture("loin_20_blocs", 30);
        pas("de nuit", 1, mc -> {
            mc.options.fov().set(70);
            mc.player.connection.sendCommand("time set 18000");
            rangee(mc, 5, 180, null);
        });
        capture("nuit", 40);
        pas("Byakugan", 1, mc -> {
            mc.player.connection.sendCommand("time set 6000");
            // une espèce devant, une autre derrière un mur
            serveur(mc, m -> {
                retirer(m);
                List<CreatureEspece> l = especes();
                creer(mc, m, l.getFirst().id, x + 1.6, y, z + 5, -125);
                creer(mc, m, l.getLast().id, x - 2, y, z + 9, -125);
            });
            mur(mc, "stone");
            ByakuganClient.update(true, 40);
        });
        capture("byakugan", 60);
        pas("Byakugan fermé", 1, mc -> {
            ByakuganClient.update(false, 40);
            mur(mc, "air");
        });
        pas("nom", 20, mc -> {
            ((HudAccessor) (Object) mc.gui.hud).reborn$setHidden(false);
            rangee(mc, 5, -125, "Vieux Solitaire");
        });
        capture("nom", 30);
        pas("groupe", 5, mc -> {
            ((HudAccessor) (Object) mc.gui.hud).reborn$setHidden(true);
            regarder(mc, 3, 18);
            poser(30);
        });
        capture("groupe_30", 40);
        pas("fin", 20, mc -> {
            serveur(mc, CreaturesDebug::retirer);
            LOG.info("[creatures] captures finies");
        });
        pas("fermeture", 20, Minecraft::stop);
    }

    /** Une seule créature, à {@code ouest} blocs à droite de l'image ; elle avance vers la gauche de {@code vitesse} par tick. */
    private static void seule(Minecraft mc, String id, double ouest, double devant, float lacet, double vitesse) {
        serveur(mc, m -> {
            retirer(m);
            Pig p = creer(mc, m, id, x - ouest, y, z + devant, lacet);
            pas = vitesse;
            marcheur = p;
        });
    }

    private static void agir(Minecraft mc, String id, int action) {
        Pig p = marcheur;
        if (p != null) dire(mc, p.getId(), id, action);
    }

    /** Toutes les espèces côte à côte, à {@code devant} blocs, avec ce nom au-dessus s'il y en a un. */
    private static void rangee(Minecraft mc, double devant, float lacet, String nom) {
        serveur(mc, m -> {
            retirer(m);
            List<CreatureEspece> l = especes();
            for (int i = 0; i < l.size(); i++) {
                Pig p = creer(mc, m, l.get(i).id, x + ((l.size() - 1) / 2.0 - i) * 2.5, y, z + devant, lacet);
                if (nom == null) continue;
                p.setCustomName(Component.literal(nom));
                p.setCustomNameVisible(true);
            }
        });
    }

    private static void mur(Minecraft mc, String bloc) {
        mc.player.connection.sendCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:%s",
            (int) Math.floor(x) - 4, (int) y, (int) Math.floor(z) + 7, (int) Math.floor(x), (int) y + 2, (int) Math.floor(z) + 7, bloc));
    }

    private static void capture(String nom, int delai) {
        pas("capture " + nom, delai, mc -> {
            new File(mc.gameDirectory, "screenshots/creatures").mkdirs();
            Screenshot.grab(mc.gameDirectory, "creatures/" + nom + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            LOG.info("[creatures] capture {}", nom);
        });
    }

    /* ================================================================ mesure */

    private static final class Mesure {
        long images, debut, fin, octetsDebut, octetsFin;

        double ms() { return (fin - debut) / 1e6 / Math.max(1, images); }
        double ko() { return (octetsFin - octetsDebut) / 1024.0 / Math.max(1, images); }
    }

    private static Mesure enCours;

    private static void banc() {
        int duree = 200, n = 30;
        List<Mesure> cochons = new ArrayList<>(), creatures = new ArrayList<>();
        var fil = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        LevelRenderEvents.END_MAIN.register(ctx -> {
            Mesure m = enCours;
            if (m == null) return;
            long octets = fil.getCurrentThreadAllocatedBytes(), t = System.nanoTime();
            if (m.debut == 0) {
                m.debut = t;
                m.octetsDebut = octets;
            } else m.images++;
            m.fin = t;
            m.octetsFin = octets;
        });
        entrer();
        int[] avant = new int[1];
        boolean[] vsync = new boolean[1];
        pas("sans limite d'images", 1, mc -> {
            avant[0] = mc.options.framerateLimit().get();
            vsync[0] = mc.options.enableVsync().get();
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            regarder(mc, 1, 10);
        });
        for (int tour = 0; tour < 2; tour++) {
            for (boolean c : new boolean[] {false, true}) {
                pas(c ? "créatures" : "cochons", 20, mc -> groupe(n, c));
                pas("mesure", 100, mc -> (c ? creatures : cochons).add(enCours = new Mesure()));
                pas("fin de mesure", duree, mc -> enCours = null);
            }
        }
        pas("bilan", 1, mc -> {
            mc.options.framerateLimit().set(avant[0]);
            mc.options.enableVsync().set(vsync[0]);
            serveur(mc, CreaturesDebug::retirer);
            bilan(n, cochons, creatures);
        });
        pas("fermeture", 20, Minecraft::stop);
    }

    private static void bilan(int n, List<Mesure> cochons, List<Mesure> creatures) {
        double msA = cochons.stream().mapToDouble(Mesure::ms).average().orElse(0), msB = creatures.stream().mapToDouble(Mesure::ms).average().orElse(0);
        double koA = cochons.stream().mapToDouble(Mesure::ko).average().orElse(0), koB = creatures.stream().mapToDouble(Mesure::ko).average().orElse(0);
        double perte = msB <= 0 ? 0 : 100 * (1 - msA / msB);
        LOG.info(String.format(Locale.FRENCH, "[creatures] %d cochons   : %.2f ms par image, %.0f images/s, %.1f Ko par image", n, msA, 1000 / msA, koA));
        LOG.info(String.format(Locale.FRENCH, "[creatures] %d créatures : %.2f ms par image, %.0f images/s, %.1f Ko par image", n, msB, 1000 / msB, koB));
        seuil("temps par image en plus, ms", msB - msA, MS_MAX);
        seuil("images par seconde perdues, %", perte, PERTE_MAX);
        seuil("mémoire jetée par image en plus, Ko", koB - koA, KO_MAX);
    }

    private static void seuil(String quoi, double v, double max) {
        LOG.info(String.format(Locale.FRENCH, "[creatures] %s : %s %.2f (au plus %.0f)", v <= max ? "OK" : "ÉCHEC", quoi, v, max));
    }
}
