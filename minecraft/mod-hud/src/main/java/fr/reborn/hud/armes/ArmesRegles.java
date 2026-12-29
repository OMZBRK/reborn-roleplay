package fr.reborn.hud.armes;

import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.animation.NarutoRun;
import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.combat.CooldownState;
import fr.reborn.hud.combat.MobilityInput;
import fr.reborn.hud.concentration.ModeConcentration;
import fr.reborn.hud.crosshair.CrosshairManager;
import fr.reborn.hud.douane.DouaneClient;
import fr.reborn.hud.etat.EtatClient;
import fr.reborn.hud.immersion.PhotoMode;
import fr.reborn.hud.interaction.InteractionMode;
import fr.reborn.hud.keybind.HudKeybinds;
import fr.reborn.hud.keybind.TouchesArmes;
import fr.reborn.hud.ko.KoMasqueHud;
import fr.reborn.hud.menu.fiche.FicheScreen;
import fr.reborn.hud.meditation.MeditationClient;
import fr.reborn.hud.mudra.MudraClient;
import fr.reborn.hud.mur.MurCamera;
import fr.reborn.hud.mur.MurClient;
import fr.reborn.hud.recit.Recit;
import fr.reborn.hud.recit.RecitHud;
import fr.reborn.hud.runtime.RebornSession;
import fr.reborn.hud.technique.TechniquesClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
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
 *   <li><b>Style pris</b> ({@link ArmesLien#actif()}) : ses coups, sa garde (C), son esquive (G) et son double saut
 *       commandent ; dash, garde, double saut et M1 de Reborn se taisent.</li>
 *   <li><b>Style ou pas</b> (24/12) : X court ({@link #courseReborn()}), V recharge ({@link RechargeChakra}), Maj + Espace
 *       charge un saut. Un coup, la garde, une technique, la recharge ou la charge d'un saut arrêtent la course au moment
 *       où ils partent ({@link #avantEnvoi}) ; l'esquive et le double saut non.</li>
 *   <li><b>Gestes suspendus</b> ({@link #gestesBloques()}) : au mur, pendant un saut chargé, en concentration, barre des
 *       mudras ouverte, narration à l'écran, mode photo, à terre, douane. Le mod relâche alors sa garde et ses charges.</li>
 *   <li><b>Corps pris ailleurs</b> ({@link #corpsPris(LivingEntity)}) : émote, course, méditation, mur, monture : la pose et l'arme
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

    /** Dash et double saut de Reborn : muets tant qu'un style est pris, qui a les siens sur les mêmes gestes. */
    public static boolean mobiliteReborn() {
        return !ArmesLien.actif();
    }

    /**
     * Course de chakra : avec ou sans style, mais elle ne se lance ni en garde ni pendant un saut chargé du mode combat. Au mur,
     * la même touche lâche la paroi : toujours permise.
     */
    public static boolean courseReborn() {
        return !ArmesLien.actif() || MurClient.corpsPris || !enGarde() && ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS;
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

    /** Roue des styles ouverte : son aide s'écrit là où se dessinent la barre d'objets et celle des techniques. */
    public static boolean roueOuverte() {
        return ArmesLien.present() && ArmesLien.roue(Minecraft.getInstance().gui.screen());
    }

    /** La touche du style (et sa roue) attend : scène, concentration ou mudras en cours. */
    public static boolean styleBloque() {
        return vueBloquee() || ModeConcentration.actif() || MudraClient.ouverte();
    }

    /**
     * Le corps de ce joueur est animé par autre chose que son style. Un coup ou une esquive en cours garde la main sur une
     * émote et sur la course de chakra ; le mur et la monture passent toujours devant. Sans style, le seul geste du mod est la
     * réaction à un coup reçu : elle se voit debout, sans casser une émote ni un corps à terre.
     */
    public static boolean corpsPris(LivingEntity e) {
        if (!(e instanceof AbstractClientPlayer p)) return false;
        if (p.isPassenger() || p.isSleeping() || p.isFallFlying() || MurClient.auMur(p)) return true;
        if (MeditationClient.medite(p.getId())) return true;
        if (p == Minecraft.getInstance().player
            && (MurClient.enBond || ChakraJump.INSTANCE.phase() != ChakraJump.Phase.REPOS)) return true;
        return (p.isVisuallySwimming() || MovementAnimations.isEmotePlaying(p) || MovementAnimations.INSTANCE.enCourse(p))
            && !(ArmesLien.enCoup(p) && ArmesLien.styleDe(p) != 0);
    }

    /**
     * Os, chaînes et aura de chakra dessinés autour d'un joueur : seulement s'il tient encore un style, si son corps est à lui, s'il se voit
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

    /**
     * Le corps du joueur local est tenu par autre chose qu'une technique : à terre, porté ou en selle, accroché à un mur. Une
     * technique (prison, vague, prise, foudre) ne le déplace pas : ce serait l'arracher à qui le tient, ici seulement.
     */
    public static boolean deplacementRefuse(LivingEntity e) {
        if (e != Minecraft.getInstance().player) return false;
        EtatClient.Etat etat = EtatClient.etat();
        return e.isPassenger() || MurClient.corpsPris || MurClient.enBond || KoMasqueHud.masque() || EtatClient.voileImpose()
            || etat != null && etat.ctrl().equals("PORTE");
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

    /**
     * Clic maintenu, clic droit, molette : style pris, la main de Minecraft ne fait plus rien (bloc cassé, objet utilisé, case
     * changée sous l'arme qu'on voit), gestes suspendus compris.
     */
    public static boolean mainOccupee() { return ArmesLien.actif(); }

    /** « Prends d'abord un style de combat [L] », au plus toutes les 3 s. */
    public static void rappelerStyle(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - rappelA < RAPPEL_MS) return;
        rappelA = now;
        String touche = TouchesArmes.nom(TouchesArmes.COMBAT);
        mc.gui.hud.setOverlayMessage(Component.literal("Prends d'abord un style de combat"
            + (touche.isEmpty() ? "." : " [" + touche + "].")), false);
    }

    /* ================================================================ gestes du mod, au moment où ils partent */

    /**
     * Le mod va envoyer ce message. Un geste d'attaque ou de garde arrête d'abord la course de chakra, et part vers la
     * visée : en courant, le corps regarde la direction de la marche. Seul l'appui compte : relâcher la garde ou le coup lourd
     * n'arrête pas une course relancée entre-temps. Vrai si le message ne doit pas partir : la touche de recharge, que
     * {@link RechargeChakra} envoie lui-même.
     */
    public static boolean avantEnvoi(int message, Object ecriture) {
        if (message == ArmesLien.RECHARGER) return ArmesLien.complet();
        boolean course = NarutoRun.INSTANCE.isActive(), rattrape = RebornCamera.INSTANCE.alignFactor() < 1f;
        switch (message) {
            case 2, 3, 6, 7, 11, 14 -> {      // coup léger, lourd pressé, lame, coupe, garde, technique
                if ((message == 6 || message == 11) && !ArmesLien.appui(ecriture)) break;   // lame ou garde relâchée
                NarutoRun.INSTANCE.arreter();
                if (course || rattrape) viser(Minecraft.getInstance());
            }
            case 4, 9, 10 -> {                // lourd relâché, double saut et esquive suivent la course, sans l'arrêter
                if (!course && rattrape) viser(Minecraft.getInstance());
            }
            default -> { }
        }
        return false;
    }

    /** Tourne le joueur vers la visée et le dit au serveur avant le geste, qui part de son regard. */
    private static void viser(Minecraft mc) {
        RebornCamera cam = RebornCamera.INSTANCE;
        LocalPlayer p = mc.player;
        if (p == null || !cam.isEnabled() || cam.freeLook()) return;
        float yaw = Mth.rotLerp(1f, p.getYRot(), (float) cam.camYaw()), pitch = (float) cam.camPitch();
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, p.onGround(), p.horizontalCollision));
    }

    /* ================================================================ avant la lecture des touches par le mod */

    private static boolean gardeTenue, droitTenu;

    /**
     * Juste avant que le mod lise ses touches ({@code mixin/armes/GestesArmesMixin}). La garde se tient à la touche ou au
     * clic droit : l'une déjà tenue, un appui sur l'autre la baissait et la relevait, et le serveur refusait alors trois
     * secondes.
     */
    public static void avantTouches(Minecraft mc) {
        var garde = TouchesArmes.de(TouchesArmes.GARDE);
        var droit = mc.options.keyUse;
        boolean g = garde != null && garde.isDown(), d = droit.isDown();
        if (g && gardeTenue) while (droit.consumeClick()) { }
        if (d && droitTenu && garde != null) while (garde.consumeClick()) { }
        gardeTenue = g;
        droitTenu = d;
    }

    /**
     * L'appui sur Sauter ne lance pas le double saut du mod : Maj tenue (c'est un saut chargé qu'on prépare), le nôtre déjà
     * fait dans ce vol ou encore en recharge (le style vient d'être pris), ou un saut chargé interrompu dont on n'est pas
     * retombé. Le contrôle en l'air reste.
     */
    public static boolean doubleSautPris(Minecraft mc) {
        return mc.options.keyShift.isDown() || MobilityInput.INSTANCE.doubleSautPris() || ChakraJump.INSTANCE.pasRetombe();
    }

    /* ================================================================ tick */

    private static void tick(Minecraft mc) {
        ArmesLien.tick(mc);
        int s = ArmesLien.style();
        // Le mod ne lit ses touches que style pris : partagées avec les nôtres (C, G), elles partiraient d'un coup à la
        // prise du style suivant.
        boolean ecran = mc.gui.screen() != null;
        toucheTechniques(mc, ecran);
        if (s == 0 || ecran || gestesBloques()) TouchesArmes.vider();
        if (s != 0 && ecran) while (mc.options.keyAttack.consumeClick()) { }   // aucun coup ne part à la fermeture
        if (s != 0) {   // l'objet en main ne se voit plus : on ne le jette pas, on n'en change pas
            while (mc.options.keyDrop.consumeClick()) { }
            while (mc.options.keyPickItem.consumeClick()) { }
        }
        if (s != stylePrec) {
            if (stylePrec == 0) entrer(mc);
            else if (s == 0) sortir(mc);
            stylePrec = s;
        }
        rendreVue(mc);
        RechargeChakra.tick(mc);
        if (s == 0) return;
        marquerCoups(mc);
        recharges();
        ArmesHud.releve(s);
    }

    /**
     * Emplacements imposés : la touche Techniques ouvre la fiche, avec ou sans style. Lue ici, avant le mod (il lit la sienne
     * en fin de tick), qui ouvrirait son écran de barre libre ou dirait de prendre un style.
     */
    private static void toucheTechniques(Minecraft mc, boolean ecran) {
        KeyMapping km = TechniquesClient.actif() ? TouchesArmes.de(TouchesArmes.TECHNIQUES) : null;
        if (km == null) return;
        boolean appui = false;
        while (km.consumeClick()) appui = true;
        if (appui && !ecran && mc.player != null) FicheScreen.demander(mc, FicheScreen.TECHNIQUES);
    }

    /** Un style vient d'être pris : émote et vue à la première personne s'arrêtent, la course de chakra continue. */
    private static void entrer(Minecraft mc) {
        if (mc.player != null && MovementAnimations.isEmotePlaying(mc.player)) arreterEmote(mc);
        lacherBoutons(mc);
        RebornCamera cam = RebornCamera.INSTANCE;
        if (modeAvant == null && RebornSession.rpFeaturesEnabled() && cam.mode() != RebornCamera.Mode.SHOULDER) {
            modeAvant = cam.mode();
            cam.setMode(RebornCamera.Mode.SHOULDER);
        }
    }

    private static void sortir(Minecraft mc) {
        ciblePrec = null;
        lacherBoutons(mc);
        CooldownState.INSTANCE.regler(CooldownState.Ability.COUP_LOURD, 0L, 0L);   // plus tenues à jour sans style
        CooldownState.INSTANCE.regler(CooldownState.Ability.BLACK_FLASH, 0L, 0L);
        ArmesHud.ranger();
    }

    /** Un bouton tenu au changement de style ne continue pas dans l'autre mode : ni repas, ni bloc cassé, ni garde. */
    private static void lacherBoutons(Minecraft mc) {
        if (mc.player != null && mc.gameMode != null && mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
        for (var b : new net.minecraft.client.KeyMapping[] {mc.options.keyUse, mc.options.keyAttack}) {
            b.setDown(false);
            while (b.consumeClick()) { }
        }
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
        // une seule recharge par touche, celle du geste fait en dernier : la nôtre (double saut, dash) n'est pas effacée par la sienne
        poserPlusLongue(CooldownState.Ability.DOUBLE_JUMP, ArmesLien.rechargeGeste(0), now);
        poserPlusLongue(CooldownState.Ability.DASH, ArmesLien.rechargeGeste(2), now);   // l'esquive : même touche que notre dash
    }

    private static void poserPlusLongue(CooldownState.Ability a, long[] geste, long now) {
        if (geste != null && geste[0] - now > CooldownState.INSTANCE.remainingMs(a, now)) {
            CooldownState.INSTANCE.regler(a, geste[0] - now, geste[1]);
        }
    }

    private static void poser(CooldownState.Ability a, long[] r) {
        if (r != null) CooldownState.INSTANCE.regler(a, r[0], r[1]);
    }

    private static void arreterEmote(Minecraft mc) {
        if (HudKeybinds.arretEmoteDisponible(mc)) mc.getConnection().sendCommand("stopemote");
    }

    private static void oublier() {
        ArmesLien.oublier();
        RechargeChakra.oublier();
        stylePrec = 0;
        ciblePrec = null;
        rappelA = 0L;
        gardeTenue = droitTenu = false;
        ArmesHud.ranger();
        if (modeAvant != null) {
            if (RebornCamera.INSTANCE.mode() == RebornCamera.Mode.SHOULDER) RebornCamera.INSTANCE.setMode(modeAvant);
            modeAvant = null;
        }
    }
}
