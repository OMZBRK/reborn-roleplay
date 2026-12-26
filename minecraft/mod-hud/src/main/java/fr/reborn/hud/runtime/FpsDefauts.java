package fr.reborn.hud.runtime;

import fr.reborn.hud.menu.settings.RebornPrefs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Réglages d'images par seconde (banc du 24/10, {@code audit/FpsDebug}) : les défauts de Minecraft brident le jeu à
 * <b>120 images par seconde avec la VSync</b>, et à <b>30 après une minute sans toucher au clavier</b> (« AFK ») — ce
 * qui arrive tout le temps en RP vocal. Une seule fois (drapeau {@link RebornPrefs#fpsVersion}), on lève ces trois
 * défauts : sans limite, sans VSync, ralenti seulement quand la fenêtre est réduite. Un réglage déjà personnalisé par le
 * joueur (autre limite, VSync remise exprès) n'est jamais touché ; tout se rechange dans les options vidéo.
 *
 * <p>Version 2 (26/12) : au premier lancement, Minecraft 26.3 choisit « Détaillée », soit une distance de 16 et un filtre
 * de texture (RGSS) qui lit cinq fois chaque pixel du sol. Le filtre part toujours : aucun de nos écrans ne le montre, un
 * joueur qui baisserait seulement sa distance le garderait sans le savoir. La distance ne descend à 12 que si elle est
 * encore à 16.
 */
public final class FpsDefauts {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/fps");
    static final int VERSION = 2;
    private static final int ILLIMITE = 260, DEFAUT_VANILLA = 120;
    private static final int DISTANCE = 12, DISTANCE_VANILLA = 16;

    /** Images par seconde quand le jeu est derrière une autre fenêtre, et délai avant de ralentir. */
    private static final int DERRIERE = 30;
    private static final long DELAI_NS = 2_000_000_000L;
    private static long derriereDepuis;

    private FpsDefauts() {}

    public static void init() {
        ClientLifecycleEvents.CLIENT_STARTED.register(FpsDefauts::migrer);
    }

    private static void migrer(Minecraft mc) {
        RebornPrefs prefs = RebornPrefs.INSTANCE;
        prefs.ensureLoaded();
        if (prefs.fpsVersion >= VERSION || mc.options == null) return;
        var o = mc.options;
        boolean change = false;
        if (prefs.fpsVersion < 1) {
            if (o.framerateLimit().get() == DEFAUT_VANILLA) { o.framerateLimit().set(ILLIMITE); change = true; }
            if (o.enableVsync().get()) { o.enableVsync().set(false); change = true; }
            if (o.inactivityFpsLimit().get() == InactivityFpsLimit.AFK) { o.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED); change = true; }
            if (change) LOG.info("images par seconde : limite levée, VSync coupée, ralenti seulement fenêtre réduite");
        }
        change |= allegerDetaillee(o);
        if (change) o.save();
        prefs.fpsVersion = VERSION;
        prefs.save();
    }

    private static boolean allegerDetaillee(Options o) {
        if (o.textureFiltering().get() != TextureFilteringMethod.RGSS) return false;
        o.textureFiltering().set(TextureFilteringMethod.NONE);
        if (o.renderDistance().get() == DISTANCE_VANILLA) o.renderDistance().set(DISTANCE);
        LOG.info("filtre de texture RGSS retiré, distance de rendu {}", o.renderDistance().get());
        return true;
    }

    /**
     * Limite d'images du moment ({@code FramerateLimitTrackerMixin}). Devant, celle du joueur ; derrière une autre
     * fenêtre, 30 suffisent : sans cela, un joueur parti sur Discord garde sa carte graphique à fond. Celui qui a coupé la
     * pause hors focus (F3 + P) regarde le jeu tourner derrière, sur un second écran : il garde sa limite.
     */
    public static int limite(int voulue) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isWindowActive() || !mc.options.pauseOnLostFocus) {
            derriereDepuis = 0;
            return voulue;
        }
        long t = System.nanoTime();
        if (derriereDepuis == 0) derriereDepuis = t;
        return t - derriereDepuis < DELAI_NS ? voulue : Math.min(voulue, DERRIERE);
    }
}
