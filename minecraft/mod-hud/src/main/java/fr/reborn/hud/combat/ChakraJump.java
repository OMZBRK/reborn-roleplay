package fr.reborn.hud.combat;

import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.combat.SautChargeLoi.Regles;
import fr.reborn.hud.etat.EtatClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * <b>Saut chargé</b> (lot 5, étape A, 09/11) : Maj + Espace tenues au sol chargent un bond, en 1,2 s. Le serveur décide
 * (ShinobiCombat {@code SautCharge}) : le mod annonce le début ({@code reborn:combatin} kind 8), la relâche avec la visée
 * (kind 9) ou l'annulation (kind 10) ; le serveur calcule la charge avec ses propres heures et répond {@code GO} (vitesse,
 * charge, recharge) ou {@code NON} (raison). <b>Rien ne part sans réponse</b> : plus de recharge fantôme.
 *
 * <p><b>Refait le 20/12</b> (« le trait en particule gêne, juste avoir le chargement c'est bien ; saut directionnel, peu de
 * possibilité de déplacement, regarde Zenkai ») : plus de trajectoire ni de cercle d'arrivée, seulement la jauge de charge
 * ({@link SautHud}) ; le bond part <b>le long de la caméra</b> au relâché (ciel = vertical, horizon = bond long) ; en
 * l'air, presque aucun contrôle.
 *
 * <p>À {@code GO}, le mod joue le vol (mixin {@code SautVolMixin} sur {@code LivingEntity.travel}) : frottement horizontal
 * × 0,98, gravité vanilla, et pour seul contrôle une <b>inflexion</b> vers les touches de déplacement, dans le repère de la
 * caméra ({@link SautChargeLoi#virer} : {@link Regles#virageDegTick()} par tick, {@link Regles#virageMaxDeg()} en tout,
 * norme gardée ; touche arrière sans effet). Un mur coupe la vitesse sur son axe (on glisse, on tombe à son pied). Une
 * autre force (coup, technique, double saut du serveur), l'eau ou une échelle rendent la main au jeu.
 *
 * <p>Gardes du mod (le serveur revérifie tout) : garde, état du serveur ({@code mob}, {@code sau}), eau, recharge ; quitter le
 * sol annule ; la charge ferme la concentration ({@code ModeConcentration.commun}). Pendant la charge, le corps suit la caméra
 * ({@code KeyboardInputMixin}) : le regard connu du serveur reste dans le cône de 25°.
 *
 * <p>Affichage : la jauge de charge près du réticule et la raison d'un refus ({@link SautHud}) ; le retour du départ et de
 * la réception (son, poussière du sol) vient du serveur, vu de tous. Serveur trop ancien (aucun réglage reçu après 5 s de
 * jeu) : l'ancien saut (kind 5, 35 s). Un {@code GO} arrivé hors de sa fenêtre n'est pas joué : le mod le dit au serveur
 * ({@code KIND_SAUT_GO_IGNORE}), qui rembourse, et ne pose aucune recharge.
 */
public final class ChakraJump {

    public static final ChakraJump INSTANCE = new ChakraJump();

    public enum Phase { REPOS, CHARGE, ATTENTE, VOL }

    /** Horloge de la charge et des retours (banc : figeable). */
    public static LongSupplier horloge = Util::getMillis;
    /** Banc : Maj + Espace tenues (null = vraies touches). */
    public static BooleanSupplier debugTouches;
    /** Banc : serveur simulé (null = réseau). */
    public static Consumer<CombatInputPayload> debugServeur;
    /** Banc : touches de déplacement en vol, {@code {avant, gauche}} de -1 à 1 (null = vraies touches). */
    public static Supplier<int[]> debugDirection;

    private static final long ATTENTE_MAX_MS = 1500L, GO_TARDIF_MS = 3000L, VOL_MAX_MS = 15_000L;
    private static final long ANCIEN_CD_MS = 35_000L;
    /** Sans réglages du serveur, l'ancien saut n'est tenté qu'après 5 s de jeu (un serveur du lot 5 a parlé avant). */
    private static final int ATTENTE_REGLES_TICKS = 100;
    /** Écart toléré entre la vitesse laissée au tick d'avant et celle trouvée (frottement des entités, arrondis). */
    private static final double ECART_EXTERNE = 0.05;

    private Phase phase = Phase.REPOS;
    private Regles regles = Regles.DEFAUT;
    private boolean serveurConnu;
    private long debutMs, relacheMs, goMs = -1, refusMs = -1, finVolMs = -1, volDebutMs;
    private double cRelache, cGo;
    private byte drapeauxGo;
    private String refusTexte = "";
    private boolean touchesAvant;
    /** Au sol au tick d'avant : refusé, le saut de Minecraft part dans le même tick, et le refus se lit après. */
    private boolean solAvant;
    /** Après un refus, une nouvelle charge attend que Maj + Espace soient relâchées (pas de relance à chaque tick). */
    private boolean attendreRelache;
    private LocalPlayer joueurVol;
    private int volTicks;
    /** {@code hurtTime} au tick d'avant : seul un nouveau coup coupe le vol, pas celui reçu avant le départ. */
    private int hurtVol;
    /** Parti par un saut chargé et pas encore retombé : le serveur refuse les autres sauts jusque-là. */
    private boolean pasRetombe;
    private double attX, attY, attZ;
    private boolean attenduPose;
    private String finRaison = "";
    /** Vitesse posée au dernier {@code GO} (lue par le banc). */
    private final double[] vGo = new double[3];
    /** Inflexion déjà prise pendant ce bond, en degrés. */
    private double virageFait;

    private ChakraJump() {}

    /* ================================================================ lecture (HUD, banc, autres modules) */

    public Phase phase() { return phase; }
    public boolean isCharging() { return phase == Phase.CHARGE; }
    public boolean enVol() { return phase == Phase.VOL; }
    public boolean pasRetombe() { return pasRetombe; }
    public Regles regles() { return regles; }
    public boolean serveurConnu() { return serveurConnu; }
    public double charge() { return phase == Phase.CHARGE ? SautChargeLoi.charge(horloge.getAsLong() - debutMs, regles) : cRelache; }
    public double chargeRelachee() { return cRelache; }
    public double chargeGo() { return cGo; }
    public long goMs() { return goMs; }
    public long refusMs() { return refusMs; }
    public String refusTexte() { return refusTexte; }
    public long finVolMs() { return finVolMs; }
    public String finRaison() { return finRaison; }
    public int volTicks() { return volTicks; }
    public boolean brideChakra() { return (drapeauxGo & 2) != 0; }
    /** Vitesse posée au dernier {@code GO}, {@code {vx, vy, vz}} (copie). */
    public double[] vitesseGo() { return vGo.clone(); }
    /** Inflexion prise pendant le bond en cours (ou le dernier), en degrés. */
    public double virageFait() { return virageFait; }

    /** Puissance affichée (0 à 1), pour l'ancien code. */
    public float power() { return phase == Phase.CHARGE ? (float) charge() : 0f; }

    /** Chakra dépensé il y a moins de 1,5 s par un saut (les vitals l'ouvrent comme un déplacement, pas un combat). */
    public boolean depenseRecente(long nowReel) {
        return phase == Phase.VOL || (goMs >= 0 && horloge.getAsLong() - goMs < 1500L);
    }

    /* ================================================================ touches et gardes */

    private static boolean touches(Minecraft mc) {
        if (debugTouches != null) return debugTouches.getAsBoolean();
        return mc.options != null && mc.options.keyShift.isDown() && mc.options.keyJump.isDown();
    }

    /**
     * Raison pour laquelle une charge ne peut pas commencer : null = possible ; chaîne vide = refus muet (en vol, monture,
     * spectateur) ; sinon le texte montré au-dessus de la barre d'action.
     */
    private String refusLocal(Minecraft mc, LocalPlayer p) {
        if (p.isSpectator() || p.getAbilities().flying || p.isPassenger() || p.isFallFlying()) return "";
        if (fr.reborn.hud.armes.ArmesRegles.enGarde()) return "En garde";
        var ko = fr.reborn.hud.ko.KoClient.state();
        if (ko != null && (ko.phase() == 1 || ko.phase() == 2)) return "À terre";
        if (EtatClient.enJeu() && (EtatClient.refuse("mob") || EtatClient.refuse("sau"))) {
            String r = EtatClient.raison(EtatClient.refuse("mob") ? "mob" : "sau");
            return r != null && !r.isBlank() ? r : "Mouvement impossible";
        }
        if (p.isInWater() || p.isInLava()
                || (mc.level != null && fr.reborn.hud.eau.MarcheEauClient.surEau(mc.level, p))) return "Pas sur l'eau";
        long reste = CooldownState.INSTANCE.remainingMs(CooldownState.Ability.CHAKRA_JUMP, System.currentTimeMillis());
        if (reste > 0) return "Saut chargé dans " + Math.max(1, (reste + 999) / 1000) + " s";
        return null;
    }

    /**
     * Un coup, une esquive ou une technique du style se finit d'abord ; les touches tenues, la charge part ensuite. La pose de
     * recharge compte comme un coup pour le mod, mais le saut l'arrête, avec ou sans style.
     */
    private static boolean coupEnCours(LocalPlayer p) {
        return fr.reborn.hud.armes.ArmesLien.actif() && fr.reborn.hud.armes.ArmesLien.enCoup(p)
            && !fr.reborn.hud.armes.RechargeChakra.tenue();
    }

    /** Vrai si le saut vanilla doit être neutralisé : charge, attente, vol, ou geste de charge qui va démarrer. */
    public boolean suppressesJump() {
        if (phase != Phase.REPOS) return true;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        return p != null && mc.options != null && mc.gui.screen() == null && touches(mc) && p.onGround()
            && (coupEnCours(p) || refusLocal(mc, p) == null);
    }

    /* ================================================================ tick */

    /** À chaque tick client (piloté par {@code HudKeybinds}). */
    public void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) { reset(); return; }
        long now = horloge.getAsLong();
        boolean t = touches(mc);
        if (!t) attendreRelache = false;
        if (p.onGround() && phase != Phase.VOL) pasRetombe = false;
        switch (phase) {
            case VOL -> {
                if (p != joueurVol || now - volDebutMs > VOL_MAX_MS) finVol("délai");
            }
            case ATTENTE -> {
                if (now - relacheMs > ATTENTE_MAX_MS) {
                    phase = Phase.REPOS;
                    refus("Pas de réponse du serveur", now);
                }
            }
            case CHARGE -> {
                String r = refusLocal(mc, p);
                if (!t) relacher(p, now);
                else if (mc.gui.screen() != null || !p.onGround()) annuler();
                else if (r != null) {
                    annuler();
                    attendreRelache = true;
                    if (!r.isEmpty()) refus(r, now);
                }
            }
            case REPOS -> {
                if (t && mc.gui.screen() == null && (p.onGround() || solAvant) && !attendreRelache) {
                    // le refus se dit même pendant un coup ou la recharge : leur pose compte comme un coup, il se taisait
                    String r = refusLocal(mc, p);
                    if (r != null) {
                        if (!touchesAvant && !r.isEmpty()) refus(r, now);
                    } else if (p.onGround() && !coupEnCours(p)) {
                        demarrer(now);
                    }
                }
            }
        }
        touchesAvant = t;
        solAvant = p.onGround();
    }

    private void demarrer(long now) {
        // style pris : charger un saut arrête la course de chakra, comme les autres gestes de combat (24/12)
        if (fr.reborn.hud.armes.ArmesLien.actif()) fr.reborn.hud.animation.NarutoRun.INSTANCE.arreter();
        phase = Phase.CHARGE;
        debutMs = now;
        refusMs = -1;
        goMs = -1;
        drapeauxGo = 0;
        if (serveurConnu) envoyer(CombatInputPayload.of(CombatInputPayload.KIND_SAUT_DEBUT));
    }

    private void annuler() {
        if (phase == Phase.CHARGE && serveurConnu) envoyer(CombatInputPayload.of(CombatInputPayload.KIND_SAUT_ANNULE));
        phase = Phase.REPOS;
    }

    private void relacher(LocalPlayer p, long now) {
        double c = SautChargeLoi.charge(now - debutMs, regles);
        if (!SautChargeLoi.suffisante(c, regles)) { annuler(); return; }
        cRelache = c;
        relacheMs = now;
        double[] a = angles(p);
        if (serveurConnu) {
            envoyer(CombatInputPayload.sautRelache((float) a[0], (float) a[1]));
            phase = Phase.ATTENTE;
            return;
        }
        // Réglages pas encore reçus (le serveur du lot 5 les envoie 2 s après la connexion) : on attend, sans recharge.
        // Le serveur du lot 5 refuse l'ancien saut à ce mod (canal reborn:dojutsu écouté) : rien ne doit partir.
        if (p.tickCount < ATTENTE_REGLES_TICKS) {
            phase = Phase.REPOS;
            attendreRelache = true;
            refus("Un instant…", now);
            return;
        }
        // serveur d'avant le lot 5 : l'ancien saut (vitesse calculée ici, bornée là-bas), 35 s de recharge locale
        Vec3 aim = MobilityInput.aimDir(p);
        double ancienne = 2.4 + Math.min(1.0, (now - debutMs) / 900.0) * 2.2;
        envoyer(CombatInputPayload.chakraJump((float) (aim.x * ancienne), (float) (aim.y * ancienne + 0.5), (float) (aim.z * ancienne)));
        CooldownState.INSTANCE.trigger(CooldownState.Ability.CHAKRA_JUMP, ANCIEN_CD_MS);
        goMs = now;
        phase = Phase.REPOS;
    }

    private static void envoyer(CombatInputPayload pl) {
        if (debugServeur != null) { debugServeur.accept(pl); return; }
        if (ClientPlayNetworking.canSend(CombatInputPayload.ID)) ClientPlayNetworking.send(pl);
    }

    private void refus(String texte, long now) {
        refusTexte = texte;
        refusMs = now;
    }

    /** Lacet et tangage de la visée (caméra Reborn en épaule, sinon regard du joueur). */
    static double[] angles(LocalPlayer p) {
        Vec3 d = MobilityInput.aimDir(p);
        double tangage = Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))));
        double lacet = Math.toDegrees(Math.atan2(-d.x, d.z));
        return new double[] {lacet, tangage};
    }

    /* ================================================================ réponses du serveur */

    /** {@code reborn:combat} type 7 (GO / NON) ou 8 (réglages). Corps brut, octets du {@code DataOutputStream} du plugin. */
    public void recevoir(byte type, byte[] corps) {
        if (corps == null) return;
        ByteBuffer b = ByteBuffer.wrap(corps);
        try {
            if (type == CombatPayload.TYPE_SAUT_REGLES) lireRegles(b);
            else if (type == CombatPayload.TYPE_SAUT) lireReponse(b);
        } catch (RuntimeException e) {
            // corps tronqué : ignoré
        }
    }

    /** Version 1 : quatorze champs ; version 2 (20/12) : plus l'inflexion en vol (sans elle : aucun contrôle en l'air). */
    private void lireRegles(ByteBuffer b) {
        int version = b.get();
        if (version < 1) return;
        long chargeMs = b.getInt();
        double seuil = b.getFloat(), vMin = b.getFloat(), vPente = b.getFloat(), eMin = b.getFloat(), ePente = b.getFloat(),
            vyMax = b.getFloat(), trainee = b.getFloat(), cMin = b.getFloat(), cMax = b.getFloat();
        long rMin = b.getInt(), rMax = b.getInt();
        double portee = b.getFloat(), visee = b.getFloat();
        double virageTick = 0, virageMax = 0;
        if (version >= 2 && b.remaining() >= 8) {
            virageTick = b.getFloat();
            virageMax = b.getFloat();
        }
        regles = new Regles(chargeMs, seuil, vMin, vPente, eMin, ePente, vyMax, trainee, cMin, cMax, rMin, rMax, portee, visee,
            virageTick, virageMax);
        serveurConnu = true;
    }

    private void lireReponse(ByteBuffer b) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        long now = horloge.getAsLong();
        byte statut = b.get();
        if (statut == 1) {
            double vx = b.getFloat(), vy = b.getFloat(), vz = b.getFloat();
            double c = b.getFloat();
            int recharge = b.getInt();
            byte dr = b.get();
            // puis float porteeBorne : plus montrée depuis le 20/12 (plus de cercle d'arrivée)
            boolean attendu = phase == Phase.ATTENTE || (phase == Phase.REPOS && now - relacheMs < GO_TARDIF_MS);
            if (p == null || !attendu) {
                // GO trop tardif (ou pendant une nouvelle charge) : non joué, le serveur rembourse et lève la recharge
                envoyer(CombatInputPayload.of(CombatInputPayload.KIND_SAUT_GO_IGNORE));
                return;
            }
            CooldownState.INSTANCE.trigger(CooldownState.Ability.CHAKRA_JUMP, recharge);
            cGo = c;
            drapeauxGo = dr;
            goMs = now;
            refusMs = -1;
            vGo[0] = vx;
            vGo[1] = vy;
            vGo[2] = vz;
            virageFait = 0;
            p.setDeltaMovement(vx, vy, vz);
            attX = vx;
            attY = vy;
            attZ = vz;
            attenduPose = true;
            joueurVol = p;
            volTicks = 0;
            hurtVol = p.hurtTime;
            pasRetombe = true;
            volDebutMs = now;
            finRaison = "";
            phase = Phase.VOL;
        } else {
            byte raison = b.get();
            int reste = b.remaining() >= 4 ? b.getInt() : 0;
            if (raison == 2 && reste > 0) CooldownState.INSTANCE.trigger(CooldownState.Ability.CHAKRA_JUMP, reste);
            if (phase == Phase.CHARGE || phase == Phase.ATTENTE) phase = Phase.REPOS;
            attendreRelache = true;
            refus(texteRaison(raison, reste), now);
        }
    }

    /** Raisons du serveur ({@code CombatChannel.SAUT_R_*}). */
    public static String texteRaison(byte raison, int resteMs) {
        return switch (raison) {
            case 1 -> "Mouvement impossible";
            case 2 -> "Saut chargé dans " + Math.max(1, (resteMs + 999) / 1000) + " s";
            case 3 -> "Pas assez de chakra";
            case 4 -> "Il faut être au sol";
            case 5 -> "Charge trop courte";
            case 6 -> "Pas sur l'eau";
            case 7 -> "Trop chargé";
            case 8 -> "À terre";
            case 9 -> "Aucun personnage";
            case 11 -> "En garde";
            default -> "Saut refusé";
        };
    }

    /* ================================================================ vol */

    /**
     * Un tick de vol, appelé par {@code SautVolMixin} à la place de {@code LivingEntity.travel} pour le joueur local.
     *
     * @return vrai si le tick a été joué ici (le jeu ne fait rien de plus)
     */
    public boolean volEtape(LocalPlayer p) {
        if (phase != Phase.VOL || p != joueurVol) return false;
        if (p.isInWater() || p.isInLava() || p.isFallFlying() || p.getAbilities().flying || p.isPassenger() || p.onClimbable()) {
            finVol("eau ou échelle");
            return false;
        }
        boolean coup = p.hurtTime > hurtVol;
        hurtVol = p.hurtTime;
        if (coup) { finVol("coup reçu"); return false; }
        Vec3 v = p.getDeltaMovement();
        if (attenduPose && volTicks > 0) {
            double dx = v.x - attX, dy = v.y - attY, dz = v.z - attZ;
            if (dx * dx + dy * dy + dz * dz > ECART_EXTERNE * ECART_EXTERNE) { finVol("autre force"); return false; }
            v = new Vec3(attX, attY, attZ);   // les arrondis du jeu (vitesse < 0,003 mise à zéro) n'entrent pas dans le vol
        }
        p.move(MoverType.SELF, v);
        Vec3 apres = p.getDeltaMovement();   // composantes heurtées déjà mises à zéro par le jeu
        volTicks++;
        if (p.onGround() && v.y <= 0) {
            p.setDeltaMovement(0, apres.y, 0);   // réception nette : on ne glisse pas hors de l'arrivée prévue
            finVol("réception");
            return true;
        }
        double[] w = {apres.x, apres.y, apres.z};
        SautChargeLoi.avancerVitesse(w, regles);
        // seul contrôle en l'air : une inflexion vers les touches, dans le repère de la caméra
        double reste = regles.virageMaxDeg() - virageFait;
        if (reste > 1e-9) {
            double[] cible = cibleVirage(p);
            if (cible != null) virageFait += SautChargeLoi.virer(w, cible[0], cible[1], reste, regles);
        }
        p.setDeltaMovement(w[0], w[1], w[2]);
        attX = w[0];
        attY = w[1];
        attZ = w[2];
        return true;
    }

    /**
     * Direction voulue par les touches de déplacement, dans le monde, {@code {x, z}} (null = aucune touche). Repère de la
     * caméra Reborn en vue épaule, sinon du regard : avant {@code (-sin l, cos l)}, gauche {@code (cos l, sin l)}.
     */
    private static double[] cibleVirage(LocalPlayer p) {
        int avant, gauche;
        if (debugDirection != null) {
            int[] d = debugDirection.get();
            if (d == null) return null;
            avant = d[0];
            gauche = d[1];
        } else {
            var o = Minecraft.getInstance().options;
            if (o == null) return null;
            avant = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
            gauche = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
        }
        if (avant == 0 && gauche == 0) return null;
        RebornCamera cam = RebornCamera.INSTANCE;
        double l = Math.toRadians(cam.isEnabled() ? cam.camYaw() : p.getYRot());
        double fx = -Math.sin(l), fz = Math.cos(l);
        return new double[] {avant * fx + gauche * fz, avant * fz - gauche * fx};
    }

    private void finVol(String raison) {
        phase = Phase.REPOS;
        attenduPose = false;
        joueurVol = null;
        finVolMs = horloge.getAsLong();
        finRaison = raison;
    }

    /** Déconnexion, mort : tout tombe (aucun envoi). */
    public void reset() {
        phase = Phase.REPOS;
        solAvant = false;
        attenduPose = false;
        pasRetombe = false;
        joueurVol = null;
        refusMs = -1;
        goMs = -1;
    }

    /** Déconnexion : les réglages du serveur seront renvoyés à la prochaine connexion. */
    public void oublierServeur() {
        reset();
        serveurConnu = false;
        regles = Regles.DEFAUT;
    }

    /** Banc : réglages imposés et serveur connu (serveur simulé). */
    public void debugServeurConnu(Regles r) {
        regles = r;
        serveurConnu = true;
    }
}
