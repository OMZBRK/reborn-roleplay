package fr.reborn.hud.armes;

import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.animation.NarutoRun;
import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.combat.CooldownState;
import fr.reborn.hud.concentration.ModeConcentration;
import fr.reborn.hud.crosshair.CrosshairManager;
import fr.reborn.hud.douane.DouaneClient;
import fr.reborn.hud.immersion.PhotoMode;
import fr.reborn.hud.interaction.InteractionMode;
import fr.reborn.hud.keybind.HudKeybinds;
import fr.reborn.hud.keybind.TouchesArmes;
import fr.reborn.hud.ko.KoMasqueHud;
import fr.reborn.hud.meditation.MeditationClient;
import fr.reborn.hud.mudra.MudraClient;
import fr.reborn.hud.mur.MurCamera;
import fr.reborn.hud.mur.MurClient;
import fr.reborn.hud.recit.Recit;
import fr.reborn.hud.recit.RecitHud;
import fr.reborn.hud.runtime.RebornSession;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Qui commande, quand Reborn Combat est là : <b>un seul système à la fois</b> (décisions du 23/12,
 * docs/gameplay/COMBAT_ARMES.md). Tout est inerte sans le mod ou sans son moteur côté serveur
 * ({@link ArmesLien#present()}).
 *
 * <ul>
 *   <li><b>Style pris</b> ({@link ArmesLien#actif()}) : ses coups, sa garde (C), son esquive (G), sa recharge (X) et son
 *       double saut commandent ; dash, garde, course de chakra, double saut et M1 de Reborn se taisent.</li>
 *   <li><b>Gestes suspendus</b> ({@link #gestesBloques()}) : au mur, pendant un saut chargé, en concentration, barre des
 *       mudras ouverte, narration à l'écran, mode photo, à terre, douane. Le mod relâche alors sa garde et ses charges.</li>
 *   <li><b>Corps pris ailleurs</b> ({@link #corpsPris(LivingEntity)}) : émote, méditation, mur, monture : la pose et l'arme
 *       du style s'effacent, l'autre animation se voit. Un coup qui part reprend le corps. Les os et les chaînes, dessinés
 *       à part du joueur, suivent la même règle ({@link #osVisibles(int)}).</li>
 *   <li><b>Sans style</b>, notre M1 ne vit plus qu'au mur ({@link #m1Reborn()}) : ailleurs, un clic sur un joueur rappelle
 *       de prendre un style, sans rien envoyer.</li>
 * </ul>
 */
public final class ArmesRegles {

    private static final long RAPPEL_MS = 3000L;
    /** En dessous, en blocs, la caméra est au milieu des os du joueur. */
    private static final double CAMERA_LIBRE = 1.2;

    private static int stylePrec;
    private static long rappelA;
    /** Mode de caméra du joueur avant le combat (null : rien à rendre). */
    private static RebornCamera.Mode modeAvant;
    private static Entity ciblePrec;
    private static int hurtPrec;
    private static int assisDepuis;

    private ArmesRegles() {}

    public static void init() {
        if (!ArmesLien.installe()) return;
        // Au début du tick, après celui du mod (chargé avant nous) : les clics qu'il n'a pas pris ne s'accumulent pas.
        ClientTickEvents.START_CLIENT_TICK.register(ArmesRegles::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> c.execute(ArmesRegles::oublier));
        ArmesHud.init();
    }

    /* ================================================================ règles */

    /** Nos coups et notre garde (M1, touche Parer) : comme avant sans le mod ; avec lui, seulement accroché à un mur. */
    public static boolean m1Reborn() {
        return !ArmesLien.present() || MurClient.corpsPris || MurClient.enBond;
    }

    /** Gestes de mobilité de Reborn (dash, double saut, course de chakra) : muets tant qu'un style est pris. */
    public static boolean mobiliteReborn() {
        return !ArmesLien.actif();
    }

    /** En garde, celle du style ou celle du mur. */
    public static boolean enGarde() {
        return fr.reborn.hud.combat.CombatInput.INSTANCE.isBlocking() || ArmesLien.enGarde();
    }

    /** Un autre système tient le joueur : les touches du combat ne font rien (les écrans, le mod les gère lui-même). */
    public static boolean gestesBloques() {
        return MurClient.corpsPris || MurClient.enBond
            || ChakraJump.INSTANCE.phase() != ChakraJump.Phase.REPOS
            || ModeConcentration.actif() || InteractionMode.INSTANCE.isActive() || MudraClient.ouverte()
            || emoteLibre(Minecraft.getInstance().player)
            || vueBloquee();
    }

    /**
     * Ce qui cache le jeu ou le met en scène : ni coup, ni roue des styles, ni HUD de combat. Une narration tenue
     * ({@code +tenir}, jusqu'à 10 min) reste jouable dessous.
     */
    public static boolean vueBloquee() {
        return RecitHud.masqueVanilla() && !Recit.tenueALEcran() || PhotoMode.INSTANCE.isActive() || KoMasqueHud.masque() || DouaneClient.masqueHud();
    }

    /** Arbre ou techniques ouverts : leurs onglets et leur barre prennent la place de notre HUD, qui s'efface dessous. */
    public static boolean ecranPlein() {
        return ArmesLien.present() && ArmesLien.ecranPlein(Minecraft.getInstance().gui.screen());
    }

    /** La touche du style (et sa roue) attend : scène, concentration ou mudras en cours. */
    public static boolean styleBloque() {
        return vueBloquee() || ModeConcentration.actif() || MudraClient.ouverte();
    }

    /**
     * Le corps de ce joueur est animé par autre chose que son style. Un coup en cours garde la main sur une émote ; le mur
     * et la monture passent toujours devant.
     */
    public static boolean corpsPris(LivingEntity e) {
        if (!(e instanceof AbstractClientPlayer p)) return false;
        if (p.isPassenger() || p.isSleeping() || p.isFallFlying() || MurClient.auMur(p)) return true;
        if (MeditationClient.medite(p.getId())) return true;
        if (p == Minecraft.getInstance().player
            && (MurClient.enBond || ChakraJump.INSTANCE.phase() != ChakraJump.Phase.REPOS)) return true;
        return (p.isVisuallySwimming() || MovementAnimations.isEmotePlaying(p)) && !ArmesLien.enCoup(p);
    }

    /**
     * Os et chaînes dessinés autour d'un joueur : seulement s'il tient encore un style, si son corps est à lui, s'il se voit
     * (mode invisible du staff, spectateur) et s'il ne porte personne (les os traverseraient le corps porté). À la première
     * personne, ou caméra collée à la tête (dos à un mur), les siens passeraient devant l'œil.
     */
    public static boolean osVisibles(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(id) instanceof LivingEntity e) || ArmesLien.styleDe(e) == 0) return false;
        if (corpsPris(e) || e.isInvisible() || e.isSpectator() || !e.isAlive()) return false;
        if (e.getFirstPassenger() instanceof Player) return false;
        var cam = mc.gameRenderer.mainCamera();
        return e != mc.player || cam.isDetached() && cam.position().distanceToSqr(e.getEyePosition()) > CAMERA_LIBRE * CAMERA_LIBRE;
    }

    /** Le joueur joue une émote et aucun coup n'est parti. */
    private static boolean emoteLibre(LocalPlayer p) {
        return p != null && MovementAnimations.isEmotePlaying(p) && !ArmesLien.enCoup(p);
    }

    /** Caméra : le mod ne la force que si celle de Reborn est à l'épaule et qu'aucune scène ne la tient. */
    public static boolean cameraDuMod(boolean demande) {
        if (!RebornSession.rpFeaturesEnabled()) return demande;
        return ArmesLien.actif() && RebornCamera.INSTANCE.isEnabled() && !PhotoMode.INSTANCE.isActive()
            && !fr.reborn.hud.cosmetic.RepositionMode.INSTANCE.isActive()
            && !fr.reborn.hud.menu.tirage.CameraTirage.INSTANCE.active()
            && !fr.reborn.hud.boutique.CameraEssayage.INSTANCE.active();
    }

    /** La vue reste à l'épaule pendant le combat : la touche « Vue » attend qu'on range le style. */
    public static boolean tientLaVue() { return modeAvant != null || ArmesLien.actif(); }

    /**
     * Un clic d'attaque arrive à Minecraft. Vrai s'il doit s'arrêter là : style pris (le mod a déjà lu le clic, ou il est
     * suspendu), ou joueur visé sans style ({@link #m1Reborn()}). Les blocs, les bêtes et les mannequins restent libres
     * hors combat.
     */
    public static boolean avalerAttaque(Minecraft mc) {
        if (!ArmesLien.present()) return false;
        if (ArmesLien.actif()) {
            if (emoteLibre(mc.player)) arreterEmote(mc);   // le premier clic rend le corps, le suivant frappe
            return true;
        }
        if (m1Reborn()) return false;
        if (!(mc.hitResult instanceof EntityHitResult h) || !(h.getEntity() instanceof Player)) return false;
        rappelerStyle(mc);
        return true;
    }

    /** Clic maintenu : pas de bloc cassé ni de bras qui bat pendant le combat. */
    public static boolean avalerMaintien() { return ArmesLien.actif(); }

    /** « Prends d'abord un style de combat [L] », au plus toutes les 3 s. */
    public static void rappelerStyle(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - rappelA < RAPPEL_MS) return;
        rappelA = now;
        String touche = TouchesArmes.nom(TouchesArmes.COMBAT);
        mc.gui.hud.setOverlayMessage(Component.literal("Prends d'abord un style de combat"
            + (touche.isEmpty() ? "." : " [" + touche + "].")), false);
    }

    /* ================================================================ tick */

    private static void tick(Minecraft mc) {
        ArmesLien.tick(mc);
        int s = ArmesLien.style();
        // Le mod ne lit ses touches que style pris : partagées avec les nôtres (C, G, X), elles partiraient d'un coup
        // à la prise du style suivant.
        boolean ecran = mc.gui.screen() != null;
        if (s == 0 || ecran || gestesBloques()) TouchesArmes.vider();
        if (s != 0 && ecran) while (mc.options.keyAttack.consumeClick()) { }   // aucun coup ne part à la fermeture
        if (s != stylePrec) {
            if (stylePrec == 0) entrer(mc);
            else if (s == 0) sortir();
            stylePrec = s;
        }
        rendreVue(mc);
        if (s == 0) return;
        taireMonture(mc);
        marquerCoups(mc);
        recharges();
        ArmesHud.releve(s);
    }

    /** Un style vient d'être pris : émote, course de chakra et vue à la première personne s'arrêtent. */
    private static void entrer(Minecraft mc) {
        if (NarutoRun.INSTANCE.isActive()) NarutoRun.INSTANCE.arreter();
        if (mc.player != null && MovementAnimations.isEmotePlaying(mc.player)) arreterEmote(mc);
        RebornCamera cam = RebornCamera.INSTANCE;
        if (modeAvant == null && RebornSession.rpFeaturesEnabled() && cam.mode() != RebornCamera.Mode.SHOULDER) {
            modeAvant = cam.mode();
            cam.setMode(RebornCamera.Mode.SHOULDER);
        }
    }

    private static void sortir() {
        ciblePrec = null;
        ArmesHud.ranger();
    }

    /** Le style rangé, la vue d'avant revient ; au mur, la caméra de paroi finit d'abord. */
    private static void rendreVue(Minecraft mc) {
        if (modeAvant == null || ArmesLien.actif() || MurClient.corpsPris || MurClient.enBond || MurCamera.actif) return;
        RebornCamera cam = RebornCamera.INSTANCE;
        RebornCamera.Mode m = modeAvant;
        modeAvant = null;
        if (cam.mode() != RebornCamera.Mode.SHOULDER) return;   // le joueur a choisi entre-temps
        cam.setMode(m);
        cam.tickView(mc);
    }

    /** Méditer en rechargeant passe par une monture invisible : « Appuyez sur Maj pour descendre » n'a pas à s'afficher. */
    private static void taireMonture(Minecraft mc) {
        assisDepuis = mc.player != null && mc.player.isPassenger() && MeditationClient.jeMedite() ? assisDepuis + 1 : 0;
        if (assisDepuis > 0 && assisDepuis <= 5) mc.gui.hud.setOverlayMessage(Component.empty(), false);
    }

    /** Marque de coup du viseur Reborn : la cible visée vient de prendre un coup pendant l'un des nôtres. */
    private static void marquerCoups(Minecraft mc) {
        Entity cible = mc.crosshairPickEntity;
        int hurt = cible instanceof LivingEntity v ? v.hurtTime : 0;
        if (cible != null && cible == ciblePrec && hurt > hurtPrec && ArmesLien.enCoup(mc.player)) CrosshairManager.onHit();
        ciblePrec = cible;
        hurtPrec = hurt;
    }

    /** Recharges du mod dans notre rangée d'icônes, qui ne montre que ce qui recharge. */
    private static void recharges() {
        long now = System.currentTimeMillis();
        poser(CooldownState.Ability.COUP_LOURD, ArmesLien.rechargeLourd());
        poser(CooldownState.Ability.BLACK_FLASH, ArmesLien.rechargeFlash());
        long[] saut = ArmesLien.rechargeGeste(0);
        if (saut != null) CooldownState.INSTANCE.regler(CooldownState.Ability.DOUBLE_JUMP, saut[0] - now, saut[1]);
    }

    private static void poser(CooldownState.Ability a, long[] r) {
        if (r != null) CooldownState.INSTANCE.regler(a, r[0], r[1]);
    }

    private static void arreterEmote(Minecraft mc) {
        if (HudKeybinds.arretEmoteDisponible(mc)) mc.getConnection().sendCommand("stopemote");
    }

    private static void oublier() {
        ArmesLien.oublier();
        stylePrec = 0;
        ciblePrec = null;
        rappelA = 0L;
        ArmesHud.ranger();
        if (modeAvant != null) {
            if (RebornCamera.INSTANCE.mode() == RebornCamera.Mode.SHOULDER) RebornCamera.INSTANCE.setMode(modeAvant);
            modeAvant = null;
        }
    }
}
