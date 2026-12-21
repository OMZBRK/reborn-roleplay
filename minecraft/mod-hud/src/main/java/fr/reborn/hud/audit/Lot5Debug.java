package fr.reborn.hud.audit;

import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.combat.CombatInputPayload;
import fr.reborn.hud.combat.CombatPayload;
import fr.reborn.hud.combat.CooldownState;
import fr.reborn.hud.combat.SautArc;
import fr.reborn.hud.combat.SautChargeLoi;
import fr.reborn.hud.combat.SautChargeLoi.Regles;
import fr.reborn.hud.combat.SautHud;
import fr.reborn.hud.etat.EtatClient;
import fr.reborn.hud.runtime.RebornSession;
import fr.reborn.hud.runtime.VitalsFeed;
import fr.reborn.hud.runtime.VitalsHud;
import fr.reborn.hud.runtime.VitalsMode;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Util;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Banc du <b>saut chargé</b> (lot 5, étape A), <b>inactif en production</b> : {@code REBORN_LOT5_DEBUG=saut} (monde solo de
 * dev, jamais de serveur). Serveur simulé côté client avec la même loi que le plugin ({@link SautChargeLoi}) et les mêmes
 * octets que {@code CombatChannel} (GO, NON, réglages) ; horloge de la charge figée, touches simulées ; le vol, lui, est
 * <b>réel</b> : le joueur part, vole et se pose dans le monde, tick par tick, par le vrai mixin.
 *
 * <p><b>Refait le 20/12</b> avec le saut (jauge seule, saut le long de la caméra, inflexion légère en vol). Le retour du
 * départ et de la réception (son, poussière du sol) vient du plugin ({@code SautCharge.effetDepart}, {@code effetReception}) :
 * absent ici, le banc le rejoue par des commandes {@code particle} et {@code playsound} de mêmes réglages, pour que les
 * captures le montrent.
 *
 * <p>Couloir de 11 × 118 blocs bâti sur un sol d'herbe à nous (dégagé sur 46 de haut), regard au sud. Séries :
 * <ul>
 *   <li><b>charge</b> : jauge vide, 25 %, 58 %, pleine (rien d'autre dans le monde), puis le départ, le vol et la
 *       réception ;</li>
 *   <li><b>caméra</b> (20/12, « qu'on se voie plus reculer ») : la caméra épaule recule pendant la charge et le vol, puis
 *       revient : captures {@code saut_cam_1_sol} à {@code saut_cam_6_retour} (au sol, charge pleine, départ, sommet,
 *       réception, 1 s après), distance caméra-yeux mesurée à chaque image (aucun à-coup), réglage du joueur inchangé ;
 *       un mur juste derrière le joueur ({@code saut_cam_7_mur}) : la caméra reste devant ; caméra vanilla et 1re
 *       personne non touchées ;</li>
 *   <li><b>justesse</b> : onze sauts (charges et visées différentes, un saut presque vertical, un mur, un toit) :
 *       l'arrivée réelle doit tomber à moins d'un bloc de l'arc calculé au {@code GO} ({@link SautArc}) ; à plat, la
 *       portée égale celle de la loi pure ;</li>
 *   <li><b>inflexion</b> : pleine charge, touche droite tenue tout le vol : le bond tourne de
 *       {@link Regles#virageMaxDeg()} au plus, dévie de quelques blocs, jamais plus loin que la loi ; touche arrière :
 *       rien ne tourne ;</li>
 *   <li><b>GO tardif</b> : non joué, aucune recharge, le serveur est prévenu (kind 11) ;</li>
 *   <li><b>jauge</b> ({@link SautHud}) : 1re personne à mi-charge, 3e personne (épaule) pleine charge, sous le Byakugan,
 *       de nuit, chakra court (jauge arrêtée à la part payable, crête vermillon) → {@code saut_jauge_<scène>.png} ;</li>
 *   <li><b>refus</b> : pas assez de chakra (réponse du serveur), étourdi (état du serveur), en 1920 × 1080 puis 1366 × 768.</li>
 * </ul>
 * {@code REBORN_LOT5_DEBUG=saut_styles} : les captures de la jauge seulement. Captures {@code run/screenshots/saut_*.png},
 * bilans « [lot5] OK / ECHEC », puis le jeu se ferme.
 */
public final class Lot5Debug {

    private record Etape(int delai, Predicate<Minecraft> action, String nom) { }

    private static final List<Etape> ETAPES = new ArrayList<>();
    private static int t = -1, etape, prochaine, echecs, attente;
    private static long h;
    private static boolean touches;
    private static long debutSrv = -1;
    private static String mode = "creative", difficulte = "normal";
    private static long heure = -1;
    private static boolean pluie;
    private static int ox, oy, oz;
    private static RebornCamera.Mode cameraAvant;
    /** Caméra voulue par la série en cours, reposée à chaque départ ({@link #placer}). */
    private static RebornCamera.Mode cameraVoulue = RebornCamera.Mode.SHOULDER;
    /** Portée de visée des blocs avant le banc (remise à la fin ; -1 = inconnue). */
    private static double porteeAvant = -1;
    private static final ArrayDeque<byte[]> FILE = new ArrayDeque<>();
    private static String refusServeur;   // null = le serveur accepte ; "chakra" = NON chakra
    /* GO tardif : le serveur simulé garde sa réponse, le banc la livre après la fenêtre du mod */
    private static boolean retarderGo, goIgnoreRecu;
    private static byte[] goRetarde;

    /* justesse : prédiction posée au GO (arc calculé ici, le mod n'en montre plus), comparée à la réception */
    private static final SautArc ARC = new SautArc();
    private static double predX, predY, predZ, predDist, purDist;
    private static boolean predMur;
    /** Touches tenues en vol ({@code {avant, gauche}}), null = aucune. */
    private static int[] direction;
    /** Départ du bond en cours (pieds au GO). */
    private static double depX, depY, depZ;
    private static boolean enVolAvant;
    private static final List<String> BILAN = new ArrayList<>();

    private Lot5Debug() {}

    public static void init() {
        String v = String.valueOf(System.getenv("REBORN_LOT5_DEBUG"));
        // « saut » : tout le banc ; « saut_styles » : les captures de la jauge seulement
        boolean complet = "saut".equalsIgnoreCase(v);
        if (!complet && !"saut_styles".equalsIgnoreCase(v)) return;

        pas(5, mc -> {
            var c = mc.player.connection;
            if (mc.gameMode != null) mode = mc.gameMode.getPlayerMode().getName();
            var srv = mc.getSingleplayerServer();
            if (srv != null) { heure = srv.overworld().getOverworldClockTime(); pluie = srv.overworld().isRaining(); }
            RebornSession.debugForceRp = true;
            c.sendCommand("gamemode creative");
            c.sendCommand("time set 6000");
            // horloge du monde arrêtée (26.2 : la règle s'appelle advance_time, doDaylightCycle est refusé)
            c.sendCommand("gamerule advance_time false");
            c.sendCommand("weather clear");
            difficulte = mc.level.getDifficulty().getSerializedName();
            c.sendCommand("difficulty peaceful");
            for (int i = 0; i < 9; i++) c.sendCommand("item replace entity @s hotbar." + i + " with minecraft:air");
            ox = mc.player.getBlockX();
            oy = mc.player.getBlockY();
            oz = mc.player.getBlockZ();
            // monde de dev rouvert là où un banc s'était arrêté, sur le plateau du banc Byakugan (y 164 à 189) : ce plateau
            // est retiré plus bas (« ciel dégagé »), sol du couloir compris (au 20/12, le joueur tombait de 86 blocs). Le
            // couloir passe alors sous la couche, dégagé sur ses 46 blocs de haut
            if (oy + 47 >= Lot5ByakDebug.P - 1) {
                oy = Lot5ByakDebug.P - 1 - 48;
                c.sendCommand(String.format("tp @s %d %d %d", ox, oy, oz));
            }
            var ab = mc.player.getAbilities();
            ab.flying = false;
            mc.player.onUpdateAbilities();
            cameraAvant = RebornCamera.INSTANCE.mode();
            camera(mc, RebornCamera.Mode.SHOULDER);
            System.out.println("[lot5] origine " + ox + " " + oy + " " + oz + ", distance de rendu "
                + mc.options.getEffectiveRenderDistance());
        }, "préparation");
        pas(4, Lot5Debug::batir, "couloir");
        // le plateau du banc Byakugan (y 164 à 189, autour de la même origine) ombrait tout le couloir : sol noir sous un
        // ciel de jour. On le retire (le banc Byakugan le rebâtit à chaque passage), puis on attend que la lumière du ciel
        // soit recalculée et arrivée au client
        pas(2, Lot5Debug::degagerCiel, "ciel dégagé");
        pas(40, mc -> { }, "moteur de lumière");
        attendre(Lot5Debug::lumiereCielPleine, 600, "lumière du ciel à 15 sur le couloir et ses abords");
        pas(1, mc -> {
            verifie(lumiereCielPleine(mc), "lumière du ciel à 15 sur le couloir et ses abords");
            System.out.println("[lot5] lumière du ciel : " + lumiereCiel(mc));
        }, "bilan lumière");
        pas(60, mc -> {
            figer(Util.getMillis());
            ChakraJump.debugTouches = () -> touches;
            ChakraJump.debugServeur = Lot5Debug::serveur;
            ChakraJump.debugDirection = () -> direction;
            SautHud.banc = true;
            // le contour vanilla du bloc visé (fil de fer noir) n'a rien à faire sur les captures : portée de visée nulle
            var portee = mc.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
            if (portee != null) { porteeAvant = portee.getBaseValue(); portee.setBaseValue(0.0); }
            // les réglages arrivent par les octets du plugin : on vérifie le décodage
            ChakraJump.INSTANCE.recevoir(CombatPayload.TYPE_SAUT_REGLES, regles(Regles.DEFAUT));
            verifie(ChakraJump.INSTANCE.serveurConnu(), "réglages reçus du serveur");
            Regles r = ChakraJump.INSTANCE.regles();
            verifie(r.chargeMs() == 1200 && Math.abs(r.seuil() - 0.1125) < 1e-6 && Math.abs(r.vyMax() - 3.0) < 1e-6
                && Math.abs(r.porteeMax() - 96) < 1e-6 && r.rechargeMaxMs() == 30000
                && Math.abs(r.virageDegTick() - 0.8) < 1e-6 && Math.abs(r.virageMaxDeg() - 10) < 1e-6, "réglages décodés (version 2) : " + r);
            double plat = SautChargeLoi.portee(SautChargeLoi.vitesseDepart(1, 0, 0, r), r);
            verifie(plat >= 58, String.format(Locale.ROOT, "pleine charge à plat : %.1f blocs", plat));
        }, "serveur simulé, horloge figée");

        if (complet) series();
        // ── 3. la jauge seule (20/12), vue imposée à chaque capture : 1re personne à mi-charge, 3e personne (épaule)
        //    pleine charge, sous le Byakugan, de nuit, chakra court → saut_jauge_<scène>.png
        Regles d = Regles.DEFAUT;
        long ms50 = d.chargeMs() / 2;
        jauge(ms50, 6f, "1p_050", RebornCamera.Mode.FIRST);
        jauge(d.chargeMs(), 4f, "3p_100", RebornCamera.Mode.SHOULDER);
        // chakra court : 8 sur 1000, la réserve paie 42 % de charge ; la jauge s'arrête là, crête vermillon
        pas(1, mc -> { VitalsFeed.update(20, 20, 8, 1000); VitalsHud.lire(mc.player); }, "chakra à 0,8 %");
        pas(1, mc -> verifie(Math.abs(VitalsMode.chakraPart() - 0.008f) < 1e-4, "part de chakra lue : " + VitalsMode.chakraPart()),
            "chakra lu");
        jauge(d.chargeMs(), 4f, "chakra_court", RebornCamera.Mode.SHOULDER);
        pas(1, mc -> { VitalsFeed.clear(); VitalsHud.lire(mc.player); }, "chakra rendu");
        pas(1, mc -> ByakuganClient.update(true, 50f), "Byakugan ouvert");
        // (le premier passage compile le filtre : il peut se poser après la seconde de fondu)
        attendre(mc -> ByakuganClient.filtreAffiche() && ByakuganClient.niveau() > 0.99f, 100, "fondu du Byakugan");
        pas(1, mc -> verifie(ByakuganClient.filtreAffiche() && ByakuganClient.niveau() > 0.99f, "Byakugan : filtre posé"),
            "Byakugan posé");
        jauge(ms50, 6f, "byakugan_050", RebornCamera.Mode.SHOULDER);
        pas(1, mc -> ByakuganClient.update(false, 0f), "Byakugan fermé");
        pas(20, mc -> { }, "fondu de sortie");
        pas(2, mc -> mc.player.connection.sendCommand("time set 18000"), "nuit");
        pas(30, mc -> { }, "nuit tombée");
        jauge(d.chargeMs(), 4f, "nuit_100", RebornCamera.Mode.SHOULDER);
        pas(2, mc -> mc.player.connection.sendCommand("time set 6000"), "jour");
        pas(30, mc -> { }, "jour revenu");

        if (complet) refusSeries();
        // ── remise en état ────────────────────────────────────────────────────────────────────────────────────────
        pas(5, mc -> {
            ChakraJump.debugTouches = null;
            ChakraJump.debugServeur = null;
            ChakraJump.debugDirection = null;
            ChakraJump.horloge = Util::getMillis;
            ChakraJump.INSTANCE.oublierServeur();
            SautHud.banc = false;
            EtatClient.clear();
            CooldownState.INSTANCE.clear();
            RebornCamera.INSTANCE.setMode(cameraAvant);
            var portee = mc.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
            if (portee != null && porteeAvant >= 0) portee.setBaseValue(porteeAvant);
            var c = mc.player.connection;
            c.sendCommand("gamerule advance_time true");
            if (heure >= 0) c.sendCommand("time set " + heure);
            c.sendCommand(pluie ? "weather rain" : "weather clear");
            c.sendCommand("difficulty " + difficulte);
            c.sendCommand(String.format("tp @s %d %d %d 0 8", ox, oy, oz));
            c.sendCommand("gamemode " + mode);
            RebornSession.debugForceRp = false;
        }, "remise en état");
        pas(10, mc -> {
            System.out.println("[lot5] ===== justesse (prédit / réel) =====");
            for (String l : BILAN) System.out.println("[lot5] " + l);
            System.out.println("[lot5] FIN (" + echecs + " échec(s))");
            mc.stop();
        }, "fin");
        ClientTickEvents.END_CLIENT_TICK.register(Lot5Debug::tick);
        // images comptées par une couche HUD du banc, dessinée en dernier : la collecte du monde (COLLECT_SUBMITS) peut
        // tourner sans que l'image arrive dans la cible lue par la capture (au 09/11, saut_charge_100 était la copie
        // exacte de saut_charge_058, filet à 58 % compris)
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "lot5-banc"), (g, dt) -> image(dt));
    }

    /* ================================================================ caméra, image par image */

    /** Distance caméra-yeux de la dernière image rendue (même instant d'interpolation que la caméra). */
    private static double dCam = -1;
    private static long camNanos;
    /** Série caméra : suivi des écarts d'une image à l'autre, et le pire dépassement de la vitesse permise (≤ 0 = fluide). */
    private static boolean suivreCam;
    private static double sautCamMax;
    private static String sautCamOu = "";
    /**
     * Vitesse de la distance au plus, en blocs par seconde : le lissage de {@code RebornCamera} va au plus à
     * {@code RECUL_VOL / 0,30 s} (16,7) ; au-delà, c'est un saut d'image.
     */
    private static final double VITESSE_CAM_MAX = 20.0;

    private static void image(net.minecraft.client.DeltaTracker dt) {
        images++;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameRenderer.mainCamera() == null) return;
        double d = mc.gameRenderer.mainCamera().position().distanceTo(mc.player.getEyePosition(dt.getGameTimeDeltaPartialTick(true)));
        long n = System.nanoTime();
        if (suivreCam && dCam >= 0) {
            double s = (n - camNanos) / 1.0e9;
            double exces = Math.abs(d - dCam) - (VITESSE_CAM_MAX * s + 0.08);
            if (exces > sautCamMax) {
                sautCamMax = exces;
                sautCamOu = String.format(Locale.ROOT, "%.3f → %.3f en %.0f ms, phase %s", dCam, d, s * 1000, ChakraJump.INSTANCE.phase());
            }
        }
        dCam = d;
        camNanos = n;
    }

    /** Recul de la caméra épaule au-delà du réglage, sur la dernière image (épaule et hauteur retirées de la distance). */
    private static double reculMesure() {
        RebornCamera c = RebornCamera.INSTANCE;
        double e = c.rightMagnitude(), u = c.upOffset() + c.landImpact();
        return Math.sqrt(Math.max(0, dCam * dCam - e * e - u * u)) - c.distance();
    }

    private static String recul() { return String.format(Locale.ROOT, "recul %.2f bloc(s), caméra à %.2f des yeux", reculMesure(), dCam); }

    /** Images rendues (couche HUD du banc), et leur nombre à la fin de l'étape d'avant. */
    private static int images, imagesEtape;
    /** Capture demandée par une étape : prise seulement après {@value #IMAGES_AVANT_CAPTURE} images de plus. */
    private static String capture;
    private static int imagesCapture;
    private static final int IMAGES_AVANT_CAPTURE = 3;

    /* ================================================================ séries */

    /** 1. La charge, jauge vide → pleine, puis le départ, le vol et la réception ; 2. justesse ; inflexion ; GO tardif. */
    private static void series() {
        // ── 1. la charge ─────────────────────────────────────────────────────────────────────────────────────────
        placer(0, 6f);
        pas(2, mc -> { touches = true; cumul = 0; }, "Maj + Espace");
        pas(8, mc -> {
            verifie(ChakraJump.INSTANCE.isCharging(), "la charge démarre au sol");
            verifie(debutSrv >= 0, "le serveur a reçu le début de charge (kind 8)");
            shot(mc, "saut_charge_000");
        }, "capture jauge vide");
        charge(300, "saut_charge_025");
        charge(400, "saut_charge_058");
        charge(500, "saut_charge_100");
        relacher("plein, à plat");
        // le départ : la poussière du sol (rejouée ici comme le plugin la pose). Le corps file à 3 blocs par tick : la
        // caméra d'épaule, encore au-dessus du point de départ, regarde le sol sous elle un tick après le GO
        pas(0, mc -> RebornCamera.INSTANCE.initOrientation(0f, 70f), "regard vers le départ");
        attendre(mc -> ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.volTicks() >= 1, 20, "décollage");
        pas(0, mc -> shot(mc, "saut_depart"), "capture départ");
        // en vol, la caméra d'épaule, regard à 6°, met l'arrivée droit derrière le corps : le joueur baisse les yeux vers
        // elle (la caméra est libre en vol), l'arrivée passe au-dessus de sa tête à l'écran
        attendre(mc -> ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.volTicks() >= 8, 60, "en vol");
        pas(0, mc -> RebornCamera.INSTANCE.initOrientation(0f, 24f), "regard vers l'arrivée");
        attendre(mc -> ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.volTicks() >= 12, 60, "mi-vol");
        pas(0, mc -> shot(mc, "saut_vol"), "capture en vol");
        atterrir("plein, à plat", true);
        pas(1, mc -> shot(mc, "saut_reception"), "capture réception");

        cameraSerie();

        // ── 2. justesse : arrivée prédite contre arrivée réelle ───────────────────────────────────────────────────
        int[][] series = {{135, 6}, {300, 6}, {600, 6}, {900, 6}, {600, -20}, {1200, -28}, {1200, -45}, {900, -60}, {400, -35},
            {1200, -85}};
        for (int[] s : series) sautMesure(s[0], s[1], s[0] + " ms, visée " + (-s[1]) + "°");
        // un mur à 10 blocs : on tombe à son pied
        pas(1, mc -> mur(mc, true), "mur à 10 blocs");
        sautMesure(600, 6, "600 ms dans le mur");
        pas(1, mc -> mur(mc, false), "mur retiré");
        // un toit : on se pose dessus
        pas(1, mc -> toit(mc, true), "toit");
        sautMesure(600, -20, "600 ms sur le toit");
        pas(1, mc -> toit(mc, false), "toit retiré");

        // ── 3. inflexion : touche droite tenue tout le vol (vers -x, regard au sud), puis touche arrière ──────────────
        inflexion(new int[] {0, -1}, "touche droite");
        inflexion(new int[] {-1, 0}, "touche arrière");

        // un GO arrivé après la fenêtre du mod (3 s) : non joué, aucune recharge, le serveur est prévenu (il rembourse)
        placer(0, 6f);
        pas(2, mc -> { touches = true; retarderGo = true; goIgnoreRecu = false; }, "Maj + Espace (GO retardé)");
        pas(2, mc -> avance(600), "charge 600 ms");
        pas(1, mc -> { touches = false; }, "relâche, GO retenu");
        pas(3, mc -> avance(3500), "3,5 s sans réponse");
        pas(3, mc -> {
            verifie(goRetarde != null && ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS, "attente close sans réponse");
            if (goRetarde != null) FILE.add(goRetarde);
            goRetarde = null;
            retarderGo = false;
        }, "GO livré en retard");
        pas(4, mc -> {
            verifie(goIgnoreRecu, "GO tardif : le serveur est prévenu (kind 11)");
            verifie(!ChakraJump.INSTANCE.enVol() && mc.player.onGround(), "GO tardif : pas de bond");
            verifie(CooldownState.INSTANCE.remainingMs(CooldownState.Ability.CHAKRA_JUMP, System.currentTimeMillis()) == 0,
                "GO tardif : aucune recharge");
        }, "bilan GO tardif");

    }

    /** 4. Refus, en 1920 × 1080 puis 1366 × 768. */
    private static void refusSeries() {
        refus("1920");
        pas(2, mc -> { mc.getWindow().setWindowed(1366, 768); mc.resizeGui(); }, "fenêtre 1366 × 768");
        pas(25, mc -> { }, "fenêtre posée");
        placer(0, 6f);
        pas(2, mc -> { CooldownState.INSTANCE.clear(); touches = true; cumul = 0; }, "Maj + Espace");
        charge(700, "saut_charge_058_1366");
        pas(1, mc -> { touches = false; }, "relâche");
        attendre(mc -> !ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS
            && ChakraJump.INSTANCE.finVolMs() >= 0, 200, "réception");
        refus("1366");

    }

    /** Le joueur au départ du couloir, regard au sud, caméra d'épaule inclinée de {@code tangage}. */
    private static void placer(double mx, float tangage) { placer(mx, 0, tangage); }

    /** Pareil, {@code dz} blocs plus loin dans le couloir. */
    private static void placer(double mx, int dz, float tangage) {
        pas(1, mc -> {
            touches = false;
            CooldownState.INSTANCE.clear();
            mc.player.setDeltaMovement(0, 0, 0);
            mc.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s %.2f %d %.2f 0 %.1f", ox + 0.5 - mx, oy, oz + dz + 0.5, tangage));
            camera(mc, cameraVoulue);
            RebornCamera.INSTANCE.initOrientation(0f, tangage);
        }, "au départ");
        attendre(mc -> mc.player.onGround() && Math.abs(mc.player.getZ() - (oz + dz + 0.5)) < 0.01, 40, "posé au départ");
        pas(6, mc -> RebornCamera.INSTANCE.initOrientation(0f, tangage), "caméra");
    }

    /** Réglage de distance du joueur avant la série caméra (remis à la fin) ; recul mesuré à la réception. */
    private static double distanceAvant, reculReception, dVanilla, dMur;

    /**
     * 1 bis. La caméra épaule pendant le saut chargé (demande du 20/12 : « qu'on se voie plus reculer pour avoir une plus
     * grande perspective, c'est très proche du joueur »). Réglage imposé à 3,4 blocs (le préréglage par défaut), pleine
     * charge visée à 6°, départ 10 blocs dans le couloir pour que rien ne soit derrière la caméra. La distance caméra-yeux
     * est relevée à chaque image ({@link #image}) : elle croît pendant la charge, encore au départ et jusqu'au sommet, reste
     * grande à la réception, revient en douceur, sans aucun saut d'une image à l'autre ; le réglage lu par les menus
     * ({@code RebornCamera.distance()}) ne bouge pas. Puis un mur juste derrière le joueur (la caméra reste devant), la
     * caméra vanilla (rien ne change).
     */
    private static void cameraSerie() {
        RebornCamera cam = RebornCamera.INSTANCE;
        pas(1, mc -> {
            distanceAvant = cam.distance();
            cam.setDistance(3.4);
            camera(mc, RebornCamera.Mode.SHOULDER);
        }, "caméra : réglage à 3,4 blocs");
        placer(0, 10, 6f);
        // le bond de la série 1 vient de se poser : son recul finit de revenir (constante de temps 0,5 s)
        attendre(mc -> dCam >= 0 && Math.abs(reculMesure()) < 0.01, 120, "caméra revenue au réglage après le bond d'avant");
        pas(1, mc -> { suivreCam = true; sautCamMax = 0; sautCamOu = ""; }, "caméra : suivi image par image");
        pas(10, mc -> {
            verifie(Math.abs(reculMesure()) < 0.05, "caméra au sol : au réglage, " + recul());
            shot(mc, "saut_cam_1_sol");
        }, "capture caméra au sol");
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(1, mc -> avance(1200), "charge pleine");
        // 12 ticks : le recul de charge (1,5 bloc à pleine charge) est presque atteint (constante de temps 0,3 s)
        pas(12, mc -> {
            double r = reculMesure();
            verifie(ChakraJump.INSTANCE.isCharging() && r > 0.9 && r <= RebornCamera.RECUL_CHARGE + 0.05,
                "caméra pendant la charge : elle recule, " + recul());
            verifie(cam.distance() == 3.4, "pendant la charge, le réglage lu par les menus reste 3,4 : " + cam.distance());
            shot(mc, "saut_cam_2_charge");
        }, "capture caméra charge pleine");
        relacher("caméra");
        attendre(mc -> ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.volTicks() >= 1, 20, "décollage");
        pas(0, mc -> {
            verifie(reculMesure() > 0.9, "caméra au départ : le recul continue, rien ne revient au réglage, " + recul());
            shot(mc, "saut_cam_3_depart");
        }, "capture caméra départ");
        attendre(mc -> ChakraJump.INSTANCE.enVol() && ChakraJump.INSTANCE.volTicks() >= 2 && mc.player.getDeltaMovement().y <= 0,
            60, "sommet du vol");
        pas(0, mc -> {
            verifie(reculMesure() > RebornCamera.RECUL_CHARGE + 1.0, String.format(Locale.ROOT, "caméra au sommet (tick %d, %.1f blocs au-dessus du départ) : loin, %s",
                ChakraJump.INSTANCE.volTicks(), mc.player.getY() - depY, recul()));
            verifie(cam.distance() == 3.4, "en vol, le réglage lu par les menus reste 3,4 : " + cam.distance());
            shot(mc, "saut_cam_4_sommet");
        }, "capture caméra sommet");
        attendre(mc -> ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && ChakraJump.INSTANCE.finVolMs() >= 0, 260, "réception");
        pas(0, mc -> {
            reculReception = reculMesure();
            double plein = RebornCamera.reculVol(ChakraJump.INSTANCE.chargeGo());
            verifie("réception".equals(ChakraJump.INSTANCE.finRaison()) && reculReception > plein - 1.0 && reculReception <= plein + 0.05,
                String.format(Locale.ROOT, "caméra à la réception (après %d ticks de vol) : encore loin (vol plein : %.1f), pas de retour sec, %s",
                    ChakraJump.INSTANCE.volTicks(), plein, recul()));
            shot(mc, "saut_cam_5_reception");
        }, "capture caméra réception");
        pas(20, mc -> {
            double r = reculMesure();
            verifie(r > 0.02 && r < 2.0 && r < reculReception, String.format(Locale.ROOT,
                "caméra 1 s après la réception : elle revient en douceur (%.2f à la réception), %s", reculReception, recul()));
            shot(mc, "saut_cam_6_retour");
        }, "capture caméra retour");
        pas(50, mc -> {
            verifie(Math.abs(reculMesure()) < 0.05, "caméra revenue au réglage, " + recul());
            verifie(sautCamMax <= 0, String.format(Locale.ROOT, "caméra fluide de la charge au retour, aucun à-coup d'une image à l'autre "
                + "(pire dépassement %.3f bloc%s)", Math.max(0, sautCamMax), sautCamOu.isEmpty() ? "" : " : " + sautCamOu));
            suivreCam = false;
        }, "bilan caméra");

        // un mur à 1,5 bloc derrière le joueur : la caméra reste devant, au sol comme pendant la charge
        pas(1, mc -> murDerriere(mc, true), "mur derrière le joueur");
        placer(0, 10, 6f);
        pas(6, mc -> {
            var p = mc.gameRenderer.mainCamera().position();
            dMur = dCam;
            verifie(p.z > oz + 9.05 && mc.level.getBlockState(net.minecraft.core.BlockPos.containing(p)).isAir() && reculMesure() < -0.5,
                String.format(Locale.ROOT, "mur derrière, au sol : caméra devant le mur (z %+.2f, face du mur à +9), %s", p.z - oz, recul()));
        }, "caméra contre le mur");
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(1, mc -> avance(1200), "charge pleine");
        pas(12, mc -> {
            var p = mc.gameRenderer.mainCamera().position();
            verifie(ChakraJump.INSTANCE.isCharging() && p.z > oz + 9.05 && mc.level.getBlockState(net.minecraft.core.BlockPos.containing(p)).isAir()
                    && Math.abs(dCam - dMur) < 0.3,
                String.format(Locale.ROOT, "mur derrière, charge pleine : la caméra ne passe pas le mur (z %+.2f, %.2f des yeux contre %.2f au sol)",
                    p.z - oz, dCam, dMur));
            shot(mc, "saut_cam_7_mur");
        }, "capture caméra contre le mur");
        annulerParEcran("mur");
        pas(1, mc -> murDerriere(mc, false), "mur retiré");

        // caméra vanilla : le mod n'y touche pas, la charge ne la recule pas
        pas(1, mc -> camera(mc, RebornCamera.Mode.VANILLA), "caméra vanilla");
        placer(0, 10, 6f);
        pas(6, mc -> dVanilla = dCam, "caméra vanilla au sol");
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(1, mc -> avance(1200), "charge pleine");
        pas(12, mc -> verifie(ChakraJump.INSTANCE.isCharging() && Math.abs(dCam - dVanilla) < 0.05,
                String.format(Locale.ROOT, "caméra vanilla : distance inchangée pendant la charge (%.2f contre %.2f au sol)", dCam, dVanilla)),
            "caméra vanilla pendant la charge");
        annulerParEcran("vanilla");
        pas(1, mc -> {
            camera(mc, RebornCamera.Mode.SHOULDER);
            cam.setDistance(distanceAvant);
        }, "caméra épaule, réglage du joueur remis");
    }

    /** Un écran ouvert fait tomber la charge (kind 10), puis on le referme. */
    private static void annulerParEcran(String nom) {
        pas(2, mc -> mc.setScreenAndShow(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)), "écran ouvert (" + nom + ")");
        pas(2, mc -> {
            verifie(ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && debutSrv < 0, nom + " : charge annulée par l'écran (kind 10)");
            mc.setScreenAndShow(null);
            touches = false;
        }, "écran fermé (" + nom + ")");
    }

    /** Mur de pierre en travers du couloir, 9 blocs derrière le départ de la série caméra (1,5 bloc derrière les pieds). */
    private static void murDerriere(Minecraft mc, boolean on) {
        mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:%s", ox - 5, oy, oz + 8, ox + 5, oy + 8, oz + 8,
            on ? "stone_bricks" : "air"));
        if (!on) regazonner(mc);
    }

    private static long cumul;

    private static void charge(long ms, String capture) {
        pas(1, mc -> { avance(ms); cumul += ms; }, "charge +" + ms + " ms");
        pas(8, mc -> {
            double attendu = Math.min(1.0, cumul / 1200.0);
            verifie(ChakraJump.INSTANCE.isCharging() && Math.abs(ChakraJump.INSTANCE.charge() - attendu) < 0.01,
                String.format(Locale.ROOT, "%s : charge %.3f (attendu %.3f), phase %s", capture, ChakraJump.INSTANCE.charge(), attendu,
                    ChakraJump.INSTANCE.phase()));
            shot(mc, capture);
        }, "capture " + capture);
    }

    /** Relâche ; la prédiction est posée au {@code GO} même, dans {@link #tick} ({@link #predire}). */
    private static void relacher(String nom) {
        pas(1, mc -> { touches = false; }, "relâche " + nom);
        attendre(mc -> ChakraJump.INSTANCE.enVol(), 20, "GO reçu");
    }

    /** Au {@code GO} (pieds encore au départ) : l'arc exact du vol sans touche, et la portée de la loi pure. */
    private static void predire(Minecraft mc) {
        var p = mc.player;
        double[] v = ChakraJump.INSTANCE.vitesseGo();
        ARC.calculer(mc.level, p, p.getX(), p.getY(), p.getZ(), v, ChakraJump.INSTANCE.regles());
        predX = ARC.x();
        predY = ARC.y();
        predZ = ARC.z();
        predDist = ARC.distance();
        predMur = ARC.mur();
        purDist = SautChargeLoi.portee(v, ChakraJump.INSTANCE.regles());
        depX = p.getX();
        depY = p.getY();
        depZ = p.getZ();
        effetDepart(mc, ChakraJump.INSTANCE.chargeGo());
    }

    private static void atterrir(String nom, boolean aPlat) {
        attendre(mc -> ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && ChakraJump.INSTANCE.finVolMs() >= 0, 260, "réception");
        pas(2, mc -> {
            var p = mc.player;
            double ecart = Math.hypot(p.getX() - predX, p.getZ() - predZ);
            double dy = Math.abs(p.getY() - predY);
            double reel = Math.hypot(p.getX() - (ox + 0.5), p.getZ() - (oz + 0.5));
            String l = String.format(Locale.ROOT, "%-24s prédit %6.2f blocs (y %+.2f%s), réel %6.2f (y %+.2f), écart %.2f, fin : %s%s",
                nom, predDist, predY - oy, predMur ? ", mur" : "", reel, p.getY() - oy, ecart, ChakraJump.INSTANCE.finRaison(),
                aPlat ? String.format(Locale.ROOT, ", loi pure %.2f", purDist) : "");
            BILAN.add(l);
            verifie(ecart <= 1.0 && dy <= 0.6 && "réception".equals(ChakraJump.INSTANCE.finRaison()), "arrivée sur la prédiction : " + l);
            if (aPlat) verifie(Math.abs(predDist - purDist) <= 1.0, String.format(Locale.ROOT, "à plat, prédit %.2f contre loi pure %.2f", predDist, purDist));
        }, "bilan " + nom);
    }

    private static void sautMesure(long ms, float tangage, String nom) {
        placer(0, tangage);
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(2, mc -> avance(ms), "charge " + ms + " ms");
        relacher(nom);
        atterrir(nom, tangage >= 0 && !nom.contains("mur") && !nom.contains("toit"));
    }

    /**
     * Pleine charge visée à 6°, touches {@code dir} tenues tout le vol. Touche de côté : le bond tourne de
     * {@link Regles#virageMaxDeg()} exactement, dévie de 2 à 10 blocs du côté voulu et ne va jamais plus loin que la loi
     * pure ; touche arrière : rien ne tourne, l'arrivée est celle de l'arc.
     */
    private static void inflexion(int[] dir, String nom) {
        placer(0, 6f);
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(2, mc -> avance(1200), "charge pleine");
        relacher(nom);
        pas(0, mc -> direction = dir, "touches tenues : " + nom);
        attendre(mc -> ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && ChakraJump.INSTANCE.finVolMs() >= 0, 260, "réception");
        pas(2, mc -> {
            direction = null;
            var p = mc.player;
            double cote = p.getX() - depX, avance = p.getZ() - depZ, reel = Math.hypot(cote, avance);
            double tourne = ChakraJump.INSTANCE.virageFait(), max = ChakraJump.INSTANCE.regles().virageMaxDeg();
            String l = String.format(Locale.ROOT, "%-24s arc %6.2f blocs, réel %6.2f (de côté %+.2f), loi pure %.2f, inflexion %.1f°",
                "inflexion, " + nom, predDist, reel, cote, purDist, tourne);
            BILAN.add(l);
            if (dir[1] != 0) {
                verifie(Math.abs(tourne - max) < 1e-6 && cote * dir[1] > 2 && Math.abs(cote) < 10 && reel <= purDist + 1.0,
                    "inflexion légère, jamais plus loin : " + l);
            } else {
                verifie(tourne == 0 && Math.hypot(p.getX() - predX, p.getZ() - predZ) <= 1.0, "touche arrière sans effet : " + l);
            }
        }, "bilan inflexion " + nom);
    }

    /**
     * La jauge seule pendant une charge de {@code ms}, vue {@code vue} imposée (rien ne part : la charge est annulée
     * ensuite par un écran ouvert).
     */
    private static void jauge(long ms, float tangage, String scene, RebornCamera.Mode vue) {
        String capture = "saut_jauge_" + scene;
        pas(1, mc -> camera(mc, vue), "vue " + vue);
        placer(0, tangage);
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(4, mc -> avance(ms), "charge " + ms + " ms");
        pas(8, mc -> {
            verifie(ChakraJump.INSTANCE.isCharging(), String.format(Locale.ROOT, "%s : charge %.2f", capture, ChakraJump.INSTANCE.charge()));
            verifie(mc.options.getCameraType().isFirstPerson() == (cameraVoulue == RebornCamera.Mode.FIRST),
                capture + " : vue " + mc.options.getCameraType() + " (voulue " + cameraVoulue + ")");
            // 1re personne : le recul du saut ne la touche pas, la caméra reste aux yeux pendant la charge
            if (vue == RebornCamera.Mode.FIRST) verifie(dCam >= 0 && dCam < 0.05,
                String.format(Locale.ROOT, "%s : 1re personne, caméra aux yeux pendant la charge (%.3f)", capture, dCam));
            shot(mc, capture);
        }, "capture " + capture);
        pas(2, mc -> { mc.setScreenAndShow(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); }, "écran ouvert : la charge tombe");
        pas(2, mc -> {
            verifie(ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && debutSrv < 0, "écran ouvert : charge annulée (kind 10)");
            mc.setScreenAndShow(null);
            touches = false;
        }, "écran fermé");
    }

    private static void refus(String fenetre) {
        // pas assez de chakra : le serveur refuse dès le début de la charge
        placer(0, 6f);
        pas(1, mc -> { refusServeur = "chakra"; CooldownState.INSTANCE.clear(); touches = true; }, "serveur sans chakra");
        pas(3, mc -> {
            verifie(ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && "Pas assez de chakra".equals(ChakraJump.INSTANCE.refusTexte()),
                "refus du serveur affiché : " + ChakraJump.INSTANCE.refusTexte());
            verifie(CooldownState.INSTANCE.remainingMs(CooldownState.Ability.CHAKRA_JUMP, System.currentTimeMillis()) == 0,
                "aucune recharge fantôme après un refus");
            shot(mc, "saut_refus_chakra_" + fenetre);
        }, "capture refus chakra");
        pas(2, mc -> { touches = false; refusServeur = null; avance(2000); }, "fin du refus");
        // étourdi : l'état du serveur refuse la mobilité, rien ne charge
        pas(1, mc -> EtatClient.recevoir("{\"seq\":9,\"p\":\"ETOURDI\",\"c\":{\"vital\":\"VALIDE\",\"ctrl\":\"ETOURDI\",\"cadre\":\"MONDE\"},"
            + "\"cap\":{\"mob\":0,\"sau\":0,\"bou\":0},\"raison\":{\"mob\":\"Étourdi\",\"sau\":\"Étourdi\"}}"), "état : étourdi");
        pas(2, mc -> { touches = true; }, "Maj + Espace");
        pas(3, mc -> {
            verifie(ChakraJump.INSTANCE.phase() == ChakraJump.Phase.REPOS && debutSrv < 0, "étourdi : rien ne charge, rien n'est envoyé");
            verifie("Étourdi".equals(ChakraJump.INSTANCE.refusTexte()), "raison de l'état : " + ChakraJump.INSTANCE.refusTexte());
            shot(mc, "saut_refus_etourdi_" + fenetre);
        }, "capture refus étourdi");
        pas(2, mc -> { touches = false; EtatClient.clear(); avance(2000); }, "fin de l'état");
    }

    /* ================================================================ décor */

    private static void batir(Minecraft mc) {
        var c = mc.player.connection;
        for (int z = oz - 6; z <= oz + 112; z += 24) {
            c.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:air", ox - 5, oy, z, ox + 5, oy + 46, Math.min(oz + 112, z + 23)));
        }
        c.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:grass_block", ox - 5, oy - 1, oz - 6, ox + 5, oy - 1, oz + 112));
        c.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:stone_bricks", ox - 6, oy - 1, oz - 6, ox - 6, oy, oz + 112));
        c.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:stone_bricks", ox + 6, oy - 1, oz - 6, ox + 6, oy, oz + 112));
        c.sendCommand("kill @e[type=minecraft:item,distance=..140]");
        c.sendCommand("kill @e[type=minecraft:bat,distance=..160]");
    }

    /**
     * Retire tout ce qui flotte dans la couche du plateau Byakugan au-dessus du couloir et de ses abords (129 × 241 blocs),
     * par carreaux de 16 × 16, seulement là où la carte des hauteurs du serveur y trouve un bloc.
     */
    private static void degagerCiel(Minecraft mc) {
        var srv = mc.getSingleplayerServer();
        if (srv == null) return;
        var lvl = srv.overworld();
        int bas = Lot5ByakDebug.P - 1, haut = Lot5ByakDebug.P + 24, n = 0;
        for (int x = ox - 64; x <= ox + 64; x += 16) {
            for (int z = oz - 64; z <= oz + 176; z += 16) {
                int x1 = Math.min(ox + 64, x + 15), z1 = Math.min(oz + 176, z + 15);
                boolean occupe = false;
                for (int xx = x; xx <= x1 && !occupe; xx += 2) {
                    for (int zz = z; zz <= z1 && !occupe; zz += 2) {
                        if (!lvl.hasChunk(xx >> 4, zz >> 4)) continue;
                        occupe = lvl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, xx, zz) > bas;
                    }
                }
                if (!occupe) continue;
                mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x, bas, z, x1, haut, z1));
                n++;
            }
        }
        // au-dessus du couloir même (dégagé jusqu'à oy + 46) : restes d'autres bancs (pistes dans le ciel au-dessus du
        // point d'apparition…) ou surplomb du relief ; une colonne ouverte sur le ciel suffit à donner 15 au sol
        int dessus = oy + 47;
        for (int z = oz - 6; z <= oz + 112; z += 24) {
            int z1 = Math.min(oz + 112, z + 23), hMax = 0;
            for (int x = ox - 5; x <= ox + 5; x++) {
                for (int zz = z; zz <= z1; zz++) {
                    int hh = lvl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, zz);
                    if (hh > dessus && hh > hMax) {
                        hMax = hh;
                        System.out.println("[lot5] au-dessus du couloir : " + lvl.getBlockState(new net.minecraft.core.BlockPos(x, hh - 1, zz))
                            + " en " + x + " " + (hh - 1) + " " + zz);
                    }
                }
            }
            for (int y = dessus; y < hMax; y += 100) {
                mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:air", ox - 5, y, z, ox + 5,
                    Math.min(hMax - 1, y + 99), z1));
            }
        }
        mc.player.connection.sendCommand(String.format("kill @e[type=!minecraft:player,x=%d,y=%d,z=%d,dx=129,dy=120,dz=241]",
            ox - 64, oy - 2, oz - 64));
        System.out.println("[lot5] ciel : " + n + " carreau(x) de 16 × 16 dégagé(s) entre y " + bas + " et " + haut);
    }

    /** Points témoins : le sol du couloir à 0, 30, 60, 100 blocs, et la surface des abords à 24 et 40 blocs de côté. */
    private static final int[][] TEMOINS = {{0, 0}, {0, 30}, {0, 60}, {0, 100}, {-24, 40}, {24, 40}, {-40, 80}, {40, 80}};

    private static int lumiereTemoin(Minecraft mc, int[] t) {
        int x = ox + t[0], z = oz + t[1];
        int y = t[0] == 0 ? oy : mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
        return mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, new net.minecraft.core.BlockPos(x, y, z));
    }

    private static boolean lumiereCielPleine(Minecraft mc) {
        for (int[] t : TEMOINS) if (lumiereTemoin(mc, t) < 15) return false;
        return true;
    }

    private static String lumiereCiel(Minecraft mc) {
        StringBuilder b = new StringBuilder();
        for (int[] t : TEMOINS) b.append(String.format("(%d, %d) = %d  ", t[0], t[1], lumiereTemoin(mc, t)));
        return b.toString();
    }

    private static void mur(Minecraft mc, boolean on) {
        mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:%s", ox - 5, oy, oz + 10, ox + 5, oy + 7, oz + 10,
            on ? "stone_bricks" : "air"));
        if (!on) regazonner(mc);
    }

    /**
     * L'herbe couverte par le mur ou le toit passe en terre : des traits bruns restaient dans le couloir sur toutes
     * les captures suivantes. On la remet après chaque retrait.
     */
    private static void regazonner(Minecraft mc) {
        mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:grass_block replace minecraft:dirt",
            ox - 5, oy - 1, oz - 6, ox + 5, oy - 1, oz + 112));
    }

    /** Un toit de 4 blocs de haut là où l'arc d'une charge de 600 ms visée à 20° redescend à 5 blocs. */
    private static int zToitPose = 30;

    private static void toit(Minecraft mc, boolean on) { toit(mc, on, -20f); }

    private static void toit(Minecraft mc, boolean on, float tangage) {
        Regles r = Regles.DEFAUT;
        double[] v = SautChargeLoi.vitesseDepart(SautChargeLoi.charge(600, r), 0, tangage, r);
        double[] pos = {0, 0, 0};
        int zToit = zToitPose;
        if (on) {
            for (int i = 0; i < 400; i++) {
                SautChargeLoi.pas(pos, v, r);
                if (v[1] < 0 && pos[1] <= 5.5) { zToit = (int) Math.floor(pos[2]); break; }
            }
            zToitPose = zToit;
        }
        mc.player.connection.sendCommand(String.format("fill %d %d %d %d %d %d minecraft:%s", ox - 4, oy, oz + zToit - 3, ox + 4, oy + 3, oz + zToit + 6,
            on ? "spruce_planks" : "air"));
        if (!on) regazonner(mc);
    }

    /* ================================================================ serveur simulé (ShinobiCombat SautCharge) */

    private static void serveur(CombatInputPayload in) {
        Regles r = ChakraJump.INSTANCE.regles();
        switch (in.kind()) {
            case CombatInputPayload.KIND_SAUT_DEBUT -> {
                if ("chakra".equals(refusServeur)) { FILE.add(non((byte) 3, 0)); debutSrv = -1; return; }
                debutSrv = h;
            }
            case CombatInputPayload.KIND_SAUT_ANNULE -> debutSrv = -1;
            case CombatInputPayload.KIND_SAUT_RELACHE -> {
                if (debutSrv < 0) { FILE.add(non((byte) 10, 0)); return; }
                double c = SautChargeLoi.charge(Math.max(r.seuilMs(), h - debutSrv), r);
                debutSrv = -1;
                double[] v = SautChargeLoi.vitesseDepart(c, in.a(), in.b(), r);
                var mc = Minecraft.getInstance();
                var pl = mc.player;
                double borne = SautChargeLoi.porteeVue(mc.options.getEffectiveRenderDistance(), r);
                byte dr = SautChargeLoi.bornerArrivee(v, borne, r, SautArc.relief(mc.level, pl.getX(), pl.getY(), pl.getZ()))
                    ? (byte) 1 : 0;
                byte[] rep = go(v, c, SautChargeLoi.rechargeMs(c, r), dr, borne);
                if (retarderGo) goRetarde = rep; else FILE.add(rep);
            }
            case CombatInputPayload.KIND_SAUT_GO_IGNORE -> goIgnoreRecu = true;
            default -> { }
        }
    }

    private static byte[] go(double[] v, double c, long recharge, byte dr, double borne) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(1);
            o.writeFloat((float) v[0]);
            o.writeFloat((float) v[1]);
            o.writeFloat((float) v[2]);
            o.writeFloat((float) c);
            o.writeInt((int) recharge);
            o.writeByte(dr);
            o.writeFloat((float) borne);
        } catch (IOException ignored) { }
        return b.toByteArray();
    }

    private static byte[] non(byte raison, int reste) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(0);
            o.writeByte(raison);
            o.writeInt(reste);
        } catch (IOException ignored) { }
        return b.toByteArray();
    }

    private static byte[] regles(Regles r) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(2);
            o.writeInt((int) r.chargeMs());
            for (double d : new double[] {r.seuil(), r.vitesseMin(), r.vitessePente(), r.elanMin(), r.elanPente(), r.vyMax(),
                r.trainee(), r.coutMinPct(), r.coutMaxPct()}) o.writeFloat((float) d);
            o.writeInt((int) r.rechargeMinMs());
            o.writeInt((int) r.rechargeMaxMs());
            o.writeFloat((float) r.porteeMax());
            o.writeFloat((float) r.viseeMaxDeg());
            o.writeFloat((float) r.virageDegTick());
            o.writeFloat((float) r.virageMaxDeg());
        } catch (IOException ignored) { }
        return b.toByteArray();
    }

    /* ================================================================ retour du plugin, rejoué */

    /** Bloc sous les pieds, en texte de commande (herbe du couloir par défaut). */
    private static String solSous(Minecraft mc, double x, double y, double z) {
        var pos = net.minecraft.core.BlockPos.containing(x, y - 0.2, z);
        var st = mc.level.getBlockState(pos);
        if (st.isAir()) st = mc.level.getBlockState(pos.below());
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
    }

    /** Comme {@code SautCharge.effetDepart} : son du bond, anneau de poussière posé autour des pieds, quelques volutes. */
    private static void effetDepart(Minecraft mc, double c) {
        var cn = mc.player.connection;
        String bloc = solSous(mc, depX, depY, depZ);
        cn.sendCommand(String.format(Locale.ROOT, "playsound minecraft:entity.breeze.jump player @s %.2f %.2f %.2f 0.55 %.2f",
            depX, depY, depZ, 0.75 + 0.25 * c));
        int n = 10 + (int) Math.round(8 * c);
        double r = 0.8 + 0.2 * c;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            cn.sendCommand(String.format(Locale.ROOT, "particle minecraft:block{block_state:{Name:\"%s\"}} %.3f %.3f %.3f 0.04 0 0.04 0 1 force",
                bloc, depX + Math.cos(a) * r, depY + 0.05, depZ + Math.sin(a) * r));
        }
        cn.sendCommand(String.format(Locale.ROOT, "particle minecraft:dust_plume %.3f %.3f %.3f 0.35 0.02 0.35 0.02 %d force",
            depX, depY + 0.1, depZ, 3 + (int) Math.round(3 * c)));
    }

    /** Comme {@code SautCharge.effetReception} : son de chute du bloc, petite bouffée de sa poussière. */
    private static void effetReception(Minecraft mc) {
        var p = mc.player;
        String bloc = solSous(mc, p.getX(), p.getY(), p.getZ());
        var cn = p.connection;
        var st = mc.level.getBlockState(net.minecraft.core.BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
        var son = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getKey(st.getSoundType().getFallSound());
        if (son != null) cn.sendCommand(String.format(Locale.ROOT, "playsound %s player @s %.2f %.2f %.2f 0.7 0.85", son, p.getX(), p.getY(), p.getZ()));
        cn.sendCommand(String.format(Locale.ROOT, "particle minecraft:block{block_state:{Name:\"%s\"}} %.3f %.3f %.3f 0.3 0.02 0.3 0.08 10 force",
            bloc, p.getX(), p.getY() + 0.05, p.getZ()));
    }

    /* ================================================================ outils */

    private static void figer(long now) {
        h = now;
        ChakraJump.horloge = () -> h;
    }

    private static void avance(long ms) { h += ms; }

    /**
     * Mode de caméra Reborn et perspective du jeu ensemble : la perspective n'est posée par {@code RebornCamera.tickView}
     * que depuis la boucle des touches, qui ne tourne pas toujours (au 10/11, un banc entier est resté en 1re personne).
     */
    private static void camera(Minecraft mc, RebornCamera.Mode m) {
        cameraVoulue = m;
        RebornCamera.INSTANCE.setMode(m);
        mc.options.setCameraType(m == RebornCamera.Mode.FIRST ? net.minecraft.client.CameraType.FIRST_PERSON
            : net.minecraft.client.CameraType.THIRD_PERSON_BACK);
    }

    private static void verifie(boolean ok, String quoi) {
        if (!ok) echecs++;
        System.out.println("[lot5] " + (ok ? "OK " : "ECHEC ") + quoi);
    }

    private static void pas(int delai, Consumer<Minecraft> action, String nom) {
        ETAPES.add(new Etape(delai, mc -> { action.accept(mc); return true; }, nom));
    }

    /** Étape qui attend une condition (au plus {@code max} ticks, puis échec et on continue). */
    private static void attendre(Predicate<Minecraft> cond, int max, String nom) {
        ETAPES.add(new Etape(1, mc -> {
            if (cond.test(mc)) { attente = 0; return true; }
            if (++attente > max) { attente = 0; verifie(false, "attente trop longue : " + nom); return true; }
            return false;
        }, "attente : " + nom));
    }

    /**
     * Demande une capture : elle part quand {@value #IMAGES_AVANT_CAPTURE} images de plus sont dessinées (la lecture d'une
     * capture fige le rendu un instant, l'image suivante pouvait encore être l'ancienne) ; aucune étape ne passe avant.
     */
    private static void shot(Minecraft mc, String name) {
        // retours des commandes du banc (son, particules) : hors des captures
        mc.gui.hud.getChat().clearMessages(false);
        capture = name;
        imagesCapture = images;
    }

    private static void prendre(Minecraft mc) {
        Screenshot.grab(mc.gameDirectory, capture + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { });
        System.out.println("[lot5] capture " + capture + " (" + mc.getFps() + " i/s, image " + images + ")");
        capture = null;
        imagesEtape = images;
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) { t = -1; return; }
        mc.getFramerateLimitTracker().onInputReceived();
        if (t > 22 && t % 4 == 0) mc.gui.hud.getChat().clearMessages(false);
        byte[] r = FILE.poll();
        if (r != null) ChakraJump.INSTANCE.recevoir(CombatPayload.TYPE_SAUT, r);
        // GO joué à l'instant (pieds encore au départ) : prédiction et départ ; fin du vol par réception : son et poussière
        boolean enVol = ChakraJump.INSTANCE.enVol();
        if (enVol && !enVolAvant && ChakraJump.INSTANCE.volTicks() == 0) predire(mc);
        if (!enVol && enVolAvant && "réception".equals(ChakraJump.INSTANCE.finRaison())) effetReception(mc);
        enVolAvant = enVol;
        t++;
        if (capture != null) {
            if (images - imagesCapture >= IMAGES_AVANT_CAPTURE) prendre(mc);
            return;
        }
        if (t == 0) prochaine = 60 + ETAPES.get(0).delai();
        if (etape >= ETAPES.size() || t < prochaine) return;
        // au moins deux images rendues depuis l'étape d'avant : fenêtre en arrière-plan, le jeu ralentit ses images et une
        // capture prise sur les ticks seuls montrait l'état précédent (filet de la pleine charge resté à 58 %)
        if (attente == 0 && images - imagesEtape < 2) return;
        Etape e = ETAPES.get(etape);
        if (attente == 0) System.out.println("[lot5] " + e.nom());
        if (!e.action().test(mc)) return;
        imagesEtape = images;
        etape++;
        if (etape < ETAPES.size()) prochaine = t + ETAPES.get(etape).delai();
    }
}
