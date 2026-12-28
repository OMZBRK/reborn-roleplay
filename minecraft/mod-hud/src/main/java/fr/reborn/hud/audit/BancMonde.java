package fr.reborn.hud.audit;

import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.lumiere.LumiereLien;
import net.minecraft.client.CameraType;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLVideo;

import java.util.Locale;

/**
 * Monde solo des bancs sans clavier ({@link PerfBanc}, {@link LumiereDebug}) : l'ouvre depuis le menu principal (ou le crée
 * au grain fixe), arrête l'heure, la météo et les bêtes du jeu, pose le joueur, et rend ses réglages à la fin.
 */
final class BancMonde {

    private static final long GRAINE = 20261226L;
    /** Terrain prêt : au plus 20 s d'attente. */
    private static final int TERRAIN_MAX = 400;
    private static final int LUMIERE_MAX = 1200;

    private final BancEtapes banc;
    private final String monde;
    /** Le monde a été créé par le banc : on peut y retirer toutes les bêtes. */
    private boolean anous;

    double x, y, z;
    float lacet, tangage;
    private volatile BlockPos sol;
    private boolean pose;
    private volatile boolean permises;

    private int limite, distance, simulation, fov;
    private boolean vsync, balancement, pauseHorsFenetre;
    private InactivityFpsLimit inactivite;
    private CameraType vue;
    private RebornCamera.Mode camera;
    private int lumiere, finesse;
    private boolean retenu;

    /** @param monde dossier du monde dans {@code saves/} ; {@code null} : {@code defaut}, créé au besoin */
    BancMonde(BancEtapes banc, String monde, String defaut) {
        this.banc = banc;
        this.anous = monde == null || monde.isBlank();
        this.monde = anous ? defaut : monde.trim();
    }

    String nom() { return anous ? monde + " (créé par le banc, grain " + GRAINE + ")" : monde; }

    static String env(String cle, String defaut) {
        String v = System.getenv(cle);
        return v == null || v.isBlank() ? defaut : v.trim();
    }

    static int env(String cle, int defaut) {
        try {
            return Integer.parseInt(env(cle, String.valueOf(defaut)));
        } catch (NumberFormatException e) {
            return defaut;
        }
    }

    static void cmd(Minecraft mc, String f, Object... a) {
        mc.player.connection.sendCommand(a.length == 0 ? f : String.format(Locale.ROOT, f, a));
    }

    /** En jeu, écran de chargement fini. */
    static boolean enJeu(Minecraft mc) {
        return mc.player != null && mc.level != null && !(mc.gui.screen() instanceof LevelLoadingScreen);
    }

    /**
     * La fenêtre du jeu est celle où l'on tape. Demandé à SDL : {@code Window.isFocused()} vaut vrai tant qu'aucun événement
     * n'est arrivé, même si la fenêtre n'est jamais passée devant.
     */
    static boolean premierPlan(Minecraft mc) { return SDLKeyboard.SDL_GetKeyboardFocus() == mc.getWindow().handle(); }

    /** Demande une fois à Windows de mettre la fenêtre devant (il peut refuser), puis attend au plus une minute. */
    void devant() {
        banc.pas(null, mc -> {
            if (premierPlan(mc)) return;
            SDLVideo.SDL_RaiseWindow(mc.getWindow().handle());
            banc.log.warn("Clique dans la fenêtre du jeu et n'utilise plus le PC : à l'arrière-plan, Windows bride les images");
        });
        banc.jusqua("fenêtre au premier plan", 1200, BancMonde::premierPlan);
    }

    /** Pourquoi le joueur n'est pas là où le banc l'a posé (commandes refusées par le monde) ; vide : tout va bien. */
    String malPlace(Minecraft mc) {
        if (!pose || mc.player == null) return "le joueur n'a pas été posé";
        if (!mc.player.getAbilities().instabuild) return "le joueur n'est pas en créatif, les commandes du banc ne passent pas";
        return mc.player.distanceToSqr(x, y, z) <= 1 ? ""
            : String.format(Locale.ROOT, "le joueur est en %s, pas à la place voulue (%.1f %.1f %.1f)", lieu(mc), x, y, z);
    }

    /** Place réelle du joueur. */
    static String lieu(Minecraft mc) {
        if (mc.player == null) return "?";
        return String.format(Locale.ROOT, "%.1f %.1f %.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ());
    }

    /**
     * Étapes : menu prêt, monde ouvert, commandes permises, réglages du banc, joueur posé.
     *
     * @param distance distance de rendu du banc
     * @param position « x y z lacet tangage », ou null (point d'apparition, ou place enregistrée dans un monde donné)
     */
    void ouvrir(int largeur, int hauteur, int distance, String position, Runnable menuPret) {
        banc.etape("menu principal", (mc, t) -> {
            boolean pret = mc.gui.overlay() == null && (mc.gui.screen() != null || mc.player != null);
            if (pret) {
                menuPret.run();
                retenir(mc);
                mc.options.pauseOnLostFocus = false;   // un clic ailleurs n'ouvre pas l'écran de pause
            }
            return pret;
        });
        banc.attendre(20);
        banc.pas("ouverture du monde", mc -> {
            if (mc.player != null) {
                banc.log.info("monde déjà ouvert : gardé");
                return;
            }
            boolean existe = mc.getLevelSource().levelExists(monde);
            if (!existe && !anous) throw new IllegalStateException("monde introuvable dans saves/ : " + monde);
            // rangé dans la file du jeu : l'ouverture tourne en boucle sur place, jamais au milieu d'un tick
            mc.schedule(() -> {
                var ouvre = mc.createWorldOpenFlows();
                if (existe) ouvre.openWorld(monde, () -> banc.log.warn("ÉCHEC : ouverture refusée : {}", monde));
                else ouvre.createFreshLevel(monde,
                    new LevelSettings(monde, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(GRAINE, true, false), WorldPresets::createNormalWorldDimensions, mc.gui.screen());
            });
        });
        banc.etape("entrée dans le monde", (mc, t) -> {
            if (enJeu(mc)) return true;
            if (t < 3600) return false;
            banc.log.error("ÉCHEC : toujours pas en jeu après 3 minutes, fin du banc");
            banc.finir();
            return true;
        });
        banc.attendre(20);
        // la copie d'un monde de serveur interdit les commandes : sans elles, ni place, ni heure, ni cochons
        banc.pas("commandes permises", mc -> {
            var srv = mc.getSingleplayerServer();
            if (srv == null) return;
            srv.execute(() -> {
                srv.setWorldAllowCommands(true);
                permises = true;
            });
        });
        banc.jusqua(null, 200, mc -> permises || mc.getSingleplayerServer() == null);
        banc.pas("réglages du banc", mc -> {
            var o = mc.options;
            FenetreBanc.taille(mc, largeur, hauteur);
            o.framerateLimit().set(260);
            o.enableVsync().set(false);
            o.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            o.renderDistance().set(distance);
            o.simulationDistance().set(Math.clamp(distance, 5, 8));
            o.fov().set(70);
            o.bobView().set(false);
            o.setCameraType(CameraType.FIRST_PERSON);
            o.broadcastOptions();
            RebornCamera.INSTANCE.setMode(RebornCamera.Mode.VANILLA);
            mc.setScreenAndShow(null);
            cmd(mc, "gamemode creative");
            cmd(mc, "gamerule send_command_feedback false");
            cmd(mc, "gamerule advance_time false");
            cmd(mc, "gamerule advance_weather false");
            cmd(mc, "gamerule spawn_mobs false");
            cmd(mc, "gamerule random_tick_speed 0");
            cmd(mc, "gamerule mob_drops false");
            cmd(mc, "difficulty peaceful");
            cmd(mc, "time set 6000");
            cmd(mc, "weather clear 1000000");
            if (anous) cmd(mc, "kill @e[type=!minecraft:player]");
            chercherPlace(mc, position);
        });
        banc.jusqua("place du joueur", 1200, mc -> sol != null);
        banc.pas("joueur posé", mc -> {
            if (sol == null) {   // sol jamais trouvé : on reste où l'on est apparu
                x = mc.player.getX();
                y = mc.player.getY();
                z = mc.player.getZ();
            } else if (position == null && anous) {
                x = sol.getX() + 0.5;
                y = sol.getY();
                z = sol.getZ() + 0.5;
            }
            placer(mc, x, y, z, lacet, tangage);
        });
        terrain(40);
        banc.pas(null, mc -> {
            String e = malPlace(mc);
            if (!e.isEmpty()) banc.log.warn("ÉCHEC : {}", e);
        });
    }

    /** Point d'apparition posé sur le sol (calculé par le serveur intégré), place donnée, ou place enregistrée du joueur. */
    private void chercherPlace(Minecraft mc, String position) {
        BlockPos ici = mc.player.blockPosition();
        if (position != null) {
            String[] p = position.trim().split("[ ,]+");
            if (p.length < 5) throw new IllegalArgumentException("place attendue : « x y z lacet tangage »");
            x = Double.parseDouble(p[0]);
            y = Double.parseDouble(p[1]);
            z = Double.parseDouble(p[2]);
            lacet = Float.parseFloat(p[3]);
            tangage = Float.parseFloat(p[4]);
            sol = ici;
            return;
        }
        var srv = mc.getSingleplayerServer();
        if (!anous || srv == null) {
            x = mc.player.getX();
            y = mc.player.getY();
            z = mc.player.getZ();
            lacet = mc.player.getYRot();
            tangage = mc.player.getXRot();
            sol = ici;
            return;
        }
        lacet = -90f;
        tangage = 5f;
        srv.execute(() -> {
            var sl = srv.overworld();
            BlockPos p = sl.getRespawnData().globalPos().pos();
            sl.getChunk(p.getX() >> 4, p.getZ() >> 4);
            sol = new BlockPos(p.getX(), sl.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()), p.getZ());
        });
    }

    /** Téléporte et retient la place : le regard y est tenu à chaque tick ({@link #tenir}). */
    void placer(Minecraft mc, double x, double y, double z, float lacet, float tangage) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.lacet = lacet;
        this.tangage = tangage;
        pose = true;
        cmd(mc, "tp @s %.2f %.2f %.2f %.2f %.2f", x, y, z, lacet, tangage);
    }

    /** Retient une place où le joueur est déjà (autre dimension), sans l'y téléporter. */
    void tenirIci(double x, double y, double z, float lacet, float tangage) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.lacet = lacet;
        this.tangage = tangage;
    }

    /** Rouvre le monde du banc depuis le menu principal, après en être sorti. */
    void rouvrir(Minecraft mc) {
        mc.schedule(() -> mc.createWorldOpenFlows().openWorld(monde, () -> banc.log.warn("ÉCHEC : ouverture refusée : {}", monde)));
    }

    /** À chaque tick : joueur immobile en l'air, regard fixe, tchat vide, ni pluie ni bruit du jeu. */
    void tenir(Minecraft mc) {
        if (!pose || mc.player == null) return;
        var ab = mc.player.getAbilities();
        if (ab.mayfly && !ab.flying) {
            ab.flying = true;
            mc.player.onUpdateAbilities();
        }
        mc.player.setDeltaMovement(0, 0, 0);
        mc.player.setYRot(lacet);
        mc.player.setXRot(tangage);
        mc.gui.hud.getChat().clearMessages(false);
    }

    private int charges, stable;

    /** Attend le terrain : plus de chunk qui arrive ni de section à refaire pendant 1 s, {@value #TERRAIN_MAX} ticks au plus. */
    void terrain(int minimum) {
        banc.etape("terrain", (mc, t) -> {
            if (t == 0) { charges = -1; stable = 0; }
            if (mc.level == null) return true;
            int n = mc.level.getChunkSource().getLoadedChunksCount();
            boolean calme = n == charges && mc.levelRenderer.hasRenderedAllSections();
            charges = n;
            stable = calme ? stable + 1 : 0;
            if (t >= minimum && stable >= 20) return true;
            if (t < Math.max(TERRAIN_MAX, minimum)) return false;
            banc.log.warn("terrain pas encore prêt après {} s : on continue", t / 20);
            return true;
        });
    }

    /**
     * Le mod dessine ce niveau : pas un autre (il peut redescendre seul), et avec le ciel et la météo à partir de Complète.
     */
    static boolean lumiereLa(int niveau) {
        return LumiereLien.dessine() && LumiereLien.niveau() == niveau
            && (niveau < LumiereLien.COMPLETE || LumiereLien.prendMeteo());
    }

    /**
     * Choisit la lumière (avec {@code REBORN_LUMIERE_FINESSE}, 0 à 3, à partir de Complète) et attend qu'elle soit à l'écran,
     * puis le terrain refait. Au premier réveil, le mod prépare ses programmes graphiques et sa table des blocs par petites
     * parts : {@value #LUMIERE_MAX} ticks au plus, moins s'il dit qu'il ne peut pas.
     */
    void lumiere(int niveau, int minimum) {
        banc.pas(null, mc -> {
            LumiereLien.niveau(niveau);
            int f = env("REBORN_LUMIERE_FINESSE", -1);
            if (niveau >= LumiereLien.COMPLETE && f >= 0) LumiereLien.reglage(LumiereLien.FINESSE, f);
        });
        banc.etape(null, (mc, t) -> {
            if (t < 5) return false;
            if (niveau == LumiereLien.NORMALE) return !LumiereLien.dessine() || t >= LUMIERE_MAX;
            return lumiereLa(niveau) || !LumiereLien.raison().isEmpty() || t >= LUMIERE_MAX;
        });
        terrain(minimum);
    }

    private void retenir(Minecraft mc) {
        var o = mc.options;
        limite = o.framerateLimit().get();
        vsync = o.enableVsync().get();
        inactivite = o.inactivityFpsLimit().get();
        distance = o.renderDistance().get();
        simulation = o.simulationDistance().get();
        fov = o.fov().get();
        balancement = o.bobView().get();
        pauseHorsFenetre = o.pauseOnLostFocus;
        vue = o.getCameraType();
        camera = RebornCamera.INSTANCE.mode();
        lumiere = LumiereLien.niveau();
        finesse = LumiereLien.reglage(LumiereLien.FINESSE);
        retenu = true;
    }

    /** Rend les réglages du joueur et les écrit. */
    void rendre(Minecraft mc) {
        if (!retenu) return;
        var o = mc.options;
        o.framerateLimit().set(limite);
        o.enableVsync().set(vsync);
        o.inactivityFpsLimit().set(inactivite);
        o.renderDistance().set(distance);
        o.simulationDistance().set(simulation);
        o.fov().set(fov);
        o.bobView().set(balancement);
        o.pauseOnLostFocus = pauseHorsFenetre;
        o.setCameraType(vue);
        RebornCamera.INSTANCE.setMode(camera);
        if (LumiereLien.present()) {
            if (LumiereLien.niveau() != lumiere) LumiereLien.niveau(lumiere);
            if (LumiereLien.reglage(LumiereLien.FINESSE) != finesse) LumiereLien.reglage(LumiereLien.FINESSE, finesse);
        }
        o.save();
    }
}
