package fr.reborn.hud.mur;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.reborn.hud.animation.NarutoRun;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.combat.CombatInput;
import fr.reborn.hud.etat.EtatClient;
import fr.reborn.hud.mixin.LivingEntityMurAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * <b>Marche sur les murs</b> (lot 5, Game Plan n° 17 ; essai C0 du 23/11, étape C1a), côté client. Approche « B+ » de
 * l'étude : pieds sur la paroi, corps à 90°, et sur tous les clients une boîte de collision couchée qui suit ce corps,
 * alors que le serveur ne tient qu'un cube de 0,6 (pose de nage fixée, gravité nulle). <b>Inerte</b> tant que le serveur
 * n'a pas envoyé de permis (étape C1b : personnage qui a débloqué {@code MARCHE_MUR}, ou {@code /murtest on} d'un membre
 * du staff, ShinobiAbilities {@code MarcheMur} et {@code MurTest}) : sans permis, rien n'est lu au clavier, rien n'est
 * envoyé, et les mixins ne font qu'une lecture de booléen.
 *
 * <p><b>Permis</b> (étape C1b) : s'il porte {@code ce} = 1, l'accroche n'est tentée qu'en course de chakra
 * ({@link NarutoRun}, la Voie du Flux comprise : son état y est rendu par le serveur) ; ensuite on s'arrête, marche ou
 * court au mur librement. Ses vitesses {@code vm} et {@code vc} remplacent 3,2 et 5,6 blocs/s ; {@code vb} (20/12) ouvre
 * le <b>bond depuis le mur</b> à cette vitesse (sans lui, Espace quitte le mur comme avant). Au mur : la concentration
 * se ferme, le chakra dépensé compte comme un déplacement (vitals), un cercle et un son de pas sur la paroi à chaque pas
 * ({@link MurPas}), le rappel de touche du mur, une pose d'attente quand on ne bouge pas. La ligne de fin de marche au
 * tchat n'est montrée que sous le permis forcé du staff ({@code d} = 1).
 *
 * <p><b>Fluidité</b> (20/12). La vitesse sur la paroi suit une rampe : environ 0,25 s pour partir, 0,15 s pour
 * s'arrêter, comme les allures du sol ; un bord ou un obstacle l'arrêtent net. L'élan de la course de chakra est gardé
 * de l'accroche jusqu'au premier arrêt (la marche part en course). Le corps se tourne vers le sens de marche, vers le
 * bas compris (descendre tête la première) ; à l'arrêt, il suit le regard dès qu'il s'en écarte de plus de
 * {@value #CAP_ARRET_DEG}°, comme le corps du jeu, si bien que regarder derrière soi ne fait jamais claquer la tête. La
 * sortie par le sommet rend au jeu l'élan de son dernier pas.
 *
 * <p><b>Bond depuis le mur</b> (20/12, permis avec {@code vb}). En marche, Espace lance le corps vers la visée réelle
 * (au moins {@value #BOND_AIR} de sa direction vers l'air, la hauteur bornée), à {@code vb} blocs/s, puis gravité et
 * frottement du saut chargé, sans aucune poussée des touches ({@link Phase#BOND}, joué par {@link #voyage}). Le mod
 * envoie {@code bond} (direction, corrections) et quitte le mur sans attendre : le serveur rend pose et gravité. Si le
 * corps heurte un mur plein pendant le vol (une ruelle), il s'y raccroche aussitôt, sans poussée ni course exigée
 * ({@code accroche} avec {@code b} = 1). Le vol finit au sol, dans l'eau, au coup reçu, sous une autre force, ou après
 * {@value #BOND_TICKS_MAX} ticks : la physique du jeu reprend. La touche de course de chakra quitte le mur sans bond.
 *
 * <p><b>Mur à mur et saut</b> (22/12, permis avec {@code sa} = 1). Espace bref : un petit saut sur la paroi
 * ({@value #SAUT_TICKS} ticks, {@value #SAUT_HAUT} bloc), la marche continue dessous. Espace tenue {@value #MAINTIEN}
 * ticks : le bond, réglé pour finir collé au mur d'en face ({@link MurParcours}), décalé dans le sens des touches ; sans
 * mur à portée, le bond libre d'avant. À la raccroche ({@value #TICKS_RACCROCHE} ticks au lieu de six) l'élan est gardé
 * et le bond suivant n'attend que {@code bc} ticks : un simple appui suffit (même pressé un peu trop tôt, en vol), et
 * garder Espace tenue enchaîne seul. Chaque maillon va un peu plus vite. La vue reste droite le temps de la série
 * ({@link MurCamera#parcours}), puis se recouche sur la paroi. En garde au mur, le corps ne bouge plus mais tient.
 *
 * <p><b>Géométrie.</b> {@code P} est la position de l'entité (bas-centre du cube du serveur), tenue à
 * {@value #DISTANCE} bloc de la paroi ; {@code n} la normale de la paroi ({@link MurFace}). Boîte du corps : de
 * {@code P − 0,85 n} à {@code P + 0,9 n}, ± 0,3 sur l'horizontale de la paroi, de {@code P.y} à {@code P.y + 0,6} : elle
 * contient toujours le cube du serveur. Un « mur plein » est un bloc dont la face tournée vers le joueur est pleine
 * (règle du serveur, {@link MurTransitions#facePleine}).
 *
 * <p><b>Ordre</b> (canal {@code reborn:mur}, {@link MurCanal}). Permis en main, le joueur pousse contre un mur plein
 * ({@value #TICKS_POUSSEE} ticks, un seul en course de chakra) : le mod envoie {@code accroche} et joue la bascule
 * <b>tout de suite</b> ({@value #TICKS_ACCROCHE} ticks, {@code P} passe de 0,3 à 0,9 de la paroi et monte de 0,6), puis
 * marche (20/12 : avant, il attendait la réponse, et la course mourait contre le mur). Le serveur confirme par son
 * {@code etat} ; un {@code refus}, ou aucune confirmation en une seconde, fait lâcher. Espace (sans bond) ou la touche
 * de course de chakra : sortie en {@value #TICKS_SORTIE} ticks vers une place où un corps debout tient, puis
 * {@code lache} avec le nombre de corrections de position reçues. Le serveur peut lâcher de lui-même ({@code etat}
 * « - », {@code permis} retiré). Chaque demande porte un numéro {@code n} croissant ; un {@code etat} de soi qui porte
 * un autre numéro que la dernière demande (ou que l'accroche en cours) est un accusé en retard, ignoré.
 *
 * <p><b>Passages</b> (étape C1a, cahier §2 et §3). On passe d'une surface à l'autre en poussant contre une limite, dans la
 * direction voulue ({@link MurEntrees}) ; le type de limite choisit le passage. Les contrôles ne tournent que pendant
 * cette poussée, jamais à chaque tick de marche.
 * <ul>
 *   <li><b>coin rentrant</b> : l'avance le long de la paroi est arrêtée par la face pleine d'un mur perpendiculaire ;</li>
 *   <li><b>coin sortant</b> : le mur s'arrête sous le bord meneur et la face voisine du bloc d'angle est pleine
 *       ({@link MurTransitions#coinSortant}, la règle du serveur) ;</li>
 *   <li><b>sommet</b> : la montée est rognée par la fin du mur {@value #TICKS_LIMITE} ticks et un corps debout tient sur
 *       le toit (sinon, auvent : on reste au bord) ;</li>
 *   <li><b>pied</b> : le sol à moins d'un bloc sous la boîte en descendant.</li>
 * </ul>
 * Coins : au premier tick de poussée le mod envoie {@code face} (la face d'arrivée) et continue de pousser ; le virage
 * ({@link Phase#VIRAGE}) part quand la poussée a tenu {@value #TICKS_LIMITE} ticks <b>et</b> que l'accord est arrivé.
 * Sans accord après une seconde, ou touche relâchée avant le virage, le mod renvoie {@code face} avec l'ancienne face et
 * reste au bord ; un {@code refus} de face le laisse au bord, toujours au mur. Pendant le virage la boîte est le cube du
 * serveur, posé sur des points lus libres ; le cap est conservé et la caméra change de face au départ
 * ({@link MurCamera#changerFace}). Sommet et pied sont des sorties animées : le corps se redresse, {@code lache} part au
 * début de la sortie par le sommet (le serveur rend pose et gravité, son écho « - » est ignoré), à la fin au pied.
 *
 * <p><b>Ce que la classe tient.</b> L'état {@link Etat} de chaque entité au mur, par identifiant (il peut arriver avant
 * l'entité), lu par les mixins : boîte ({@code EntityMurMixin}), pose de nage tenue et déplacement du joueur local
 * ({@code PlayerMurMixin}), rendu ({@link MurRendu}), corrections ({@code ClientPacketListenerMurMixin}). Chez les autres
 * joueurs, un changement de face est joué comme un virage : le lacet rendu de la paroi rejoint la nouvelle face à
 * {@value #LACET_PAS}° par tick au plus. La direction voulue vient de {@link MurEntrees}, la caméra de paroi de
 * {@link MurCamera}, la géométrie des passages de {@link MurTransitions}. Tout est remis à zéro à la déconnexion.
 */
public final class MurClient {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/mur");

    /* ---- géométrie (cahier commun, §1) */
    /** Distance de {@code P} à la paroi, au mur. */
    public static final double DISTANCE = 0.9;
    /** Étendue de la boîte derrière {@code P} (vers la paroi) et devant (vers l'air). */
    public static final double ARRIERE = 0.85, AVANT = 0.9;
    /** Demi-largeur de la boîte dans le plan de la paroi, et sa hauteur. */
    public static final double DEMI = 0.3, HAUTEUR = 0.6;
    /** Distance de {@code P} à la paroi quand on pousse debout contre elle. */
    private static final double CONTACT = 0.3;
    /** La bascule monte {@code P} d'autant : le centre du corps reste à la même hauteur. */
    static final double ELAN = 0.6;

    static final int TICKS_POUSSEE = 3, TICKS_ACCROCHE = 6, TICKS_SORTIE = 3;
    /** Bascule d'une raccroche en plein bond (22/12). */
    static final int TICKS_RACCROCHE = 3;
    /** Petit saut sur la paroi : durée et hauteur. */
    static final int SAUT_TICKS = 12;
    static final double SAUT_HAUT = 1.1;
    /** Espace tenue ce nombre de ticks : le saut devient un bond ; un appui en avance reste valable {@value #TAMPON} ticks. */
    static final int MAINTIEN = 4, TAMPON = 8;
    /** Après une raccroche : ticks où un simple appui bondit, puis où la vue droite se recouche sur la paroi. */
    static final int ENCHAINE = 14, FIN_PARCOURS = 30;
    /** Décalage d'un bond dans le sens des touches (blocs), en marche et en course ; sans touche, un peu plus haut. */
    private static final double DECALAGE_MARCHE = 3.0, DECALAGE_COURSE = 5.0, DECALAGE_REPOS = 0.5;
    /** Élan de la série : vitesse en plus par maillon, et maillons comptés. */
    private static final double ELAN_SERIE = 0.05;
    private static final int ELAN_SERIE_MAX = 4;
    /** Poussée contre une limite (coin, sommet) avant le passage. */
    static final int TICKS_LIMITE = 2;
    /** Attente de la réponse du serveur (1 s), contrôle de la paroi à l'arrêt, oubli d'un état sans entité (10 s). */
    private static final int TICKS_REPONSE = 20, TICKS_CONTROLE = 5, TICKS_ABSENCE = 200;
    /**
     * Rampe de la vitesse sur la paroi : ticks pour atteindre l'allure voulue depuis l'arrêt, et pour s'arrêter (ou
     * tourner franchement) depuis l'allure.
     */
    private static final double RAMPE_DEPART = 5.0, RAMPE_ARRET = 3.0;
    /** À l'arrêt, le corps suit le regard dès qu'il s'en écarte de plus de tant de degrés. */
    static final int CAP_ARRET_DEG = 50;
    private static final float CAP_ARRET = (float) Math.toRadians(CAP_ARRET_DEG);
    /** Bond : part de la direction vers l'air au moins, bornes de la hauteur, et vitesses permises du permis (blocs/s). */
    static final double BOND_AIR = 0.35;
    private static final double BOND_Y_MIN = -0.6, BOND_Y_MAX = 0.8, BOND_VITESSE_MIN = 4.0, BOND_VITESSE_MAX = 40.0;
    /** Bond : durée au plus du vol joué par le mod, et écart de vitesse qui trahit une autre force (blocs par tick). */
    static final int BOND_TICKS_MAX = 40;
    private static final double BOND_ECART = 0.05;
    /** Loi de vol du bond, celle du saut chargé : gravité du joueur, frottements vertical et horizontal par tick. */
    static final double GRAVITE = 0.08, TRAINEE_V = 0.98, TRAINEE_H = 0.98;
    /** Bond : un corps debout est cherché à la hauteur de {@code P}, puis un peu plus bas (sous un surplomb). */
    private static final double[] DESCENTES_BOND = {0.0, -0.3, -0.6};
    /** 3,2 blocs/s en marche, 5,6 avec la touche de sprint : les vitesses d'un permis qui ne les donne pas. */
    private static final double PAS_MARCHE = 3.2 / 20.0, PAS_COURSE = 5.6 / 20.0;
    /** Vitesses reçues d'un permis ({@code vm}, {@code vc}, blocs/s) : hors de ces bornes, celles par défaut. */
    private static final double VITESSE_MIN = 0.5, VITESSE_MAX = 20.0;
    /** Écart à la paroi rattrapé sans rien dire ; au-delà (correction du serveur ailleurs), on lâche. */
    private static final double TOLERANCE = 0.05;
    /** Une direction pousse contre une limite si sa part vers cette limite atteint cela (60° au plus d'écart). */
    private static final double POUSSEE_MIN = 0.5;
    /** Écart de {@code P} au point de départ prévu d'un coin, au-delà duquel le virage n'est pas tenté. */
    private static final double DEPART_ECART = 0.05;
    /** Pied du mur : le sol est cherché jusqu'à cette profondeur sous {@code P}. */
    private static final double PIED_PROFONDEUR = 1.2;
    /** Rotation rendue du corps pendant un virage : au plus tant de degrés par tick. */
    static final float LACET_PAS = 20f;
    private static final double EPS = 1.0e-7;
    private static final float DEMI_TOUR = (float) Math.PI, TOUR = (float) (Math.PI * 2);

    /**
     * {@code BOND} : le vol d'un bond depuis le mur, hors du mur ({@link #corpsPris} faux, {@link #enBond} vrai). Il
     * n'y a plus d'attente de la réponse du serveur : la bascule part avec la demande.
     */
    public enum Phase { REPOS, BASCULE, MARCHE, VIRAGE, SORTIE, BOND }

    /** Genre de la sortie en cours : voulue (Espace, touche de course, mur disparu), par le sommet, par le pied. */
    private enum Sortie { VOULUE, SOMMET, PIED }

    /** Limite contre laquelle on pousse : fin du mur le long de la paroi, mur perpendiculaire, fin du mur en haut. */
    private enum Limite { BORD, OBSTACLE, HAUT }

    /** État d'une entité au mur, vu de ce client. */
    public static final class Etat {
        final int id;
        MurFace face;
        /** La boîte couchée est posée (faux pendant le redressement qui suit un lâcher). */
        boolean couche;
        /** La boîte est le cube du serveur (virage de coin, sortie animée), pas la boîte couchée. */
        boolean cube;
        /** Vrai tant que le corps se couche ou reste couché, faux quand il se redresse. */
        boolean monte;
        /** Joueur local : {@code k} et le cap sont pilotés par sa propre marche. */
        boolean local;
        /** Joueur local : coordonnée de la paroi sur l'axe de la normale. */
        double plan;
        /** Avancement de la bascule (0 debout, 1 couché) et cap du corps sur la paroi (radians, 0 = vers le haut). */
        float k, kAvant, cap, capAvant;
        /**
         * Lacet rendu de la paroi (degrés du jeu, non ramenés), au tick d'avant, et celui qu'il rejoint au plus de
         * {@value #LACET_PAS}° par tick : celui de la face, ou l'avancée d'un virage.
         */
        float lacet, lacetAvant, lacetCible;
        /**
         * Joueur local, sortie animée (sommet, pied) : lacet du corps debout visé (degrés), que le rendu rejoint à la
         * place du {@code yBodyRot} du jeu ; NaN sinon.
         */
        float debout = Float.NaN;
        Entity entite;
        int absent;
        double x, y, z;
        /** Pas sur la paroi ({@link MurPas}) : chemin fait depuis le dernier pas, vitesse lissée (blocs/s), pied du prochain. */
        double chemin, vitesse;
        boolean pied;

        Etat(int id) { this.id = id; }

        /** Cap du corps sur la paroi (radians, 0 = tête vers le haut, π = tête vers le bas). */
        public float cap() { return cap; }
    }

    private static final Int2ObjectOpenHashMap<Etat> ETATS = new Int2ObjectOpenHashMap<>();
    private static final MurFace[] FACES = MurFace.values();
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final double[] DESCENTES = {-ELAN, -0.45, -0.3, -0.15, 0.0};
    /** Boîtes d'un bloc plein, pour la règle de la face pleine (le cas courant ne crée rien). */
    private static final List<double[]> BLOC_PLEIN = List.of(new double[] {0, 0, 0, 1, 1, 1});
    /** Lecteur de blocs de {@link MurTransitions} sur le monde du joueur local. */
    private static final MurTransitions.LecteurBlocs LECTEUR = (x, y, z) -> boites(MurClient.monde, x, y, z);

    /** Au moins une entité a un état : lu par les chemins chauds (boîte, rendu) avant toute autre chose. */
    public static volatile boolean actif;
    /** Le corps du joueur local est au mur (bascule, marche, virage ou sortie) : pose tenue, déplacement remplacé, entrées coupées. */
    public static volatile boolean corpsPris;
    /** Le joueur local vole d'un bond depuis le mur ({@link Phase#BOND}) : son déplacement est joué par {@link #voyage}. */
    public static volatile boolean enBond;

    /* ---- joueur local */
    private static boolean permis;
    /**
     * Réglages du dernier permis accordé (étape C1b) : la course de chakra exigée pour s'accrocher ({@code ce} = 1), les
     * pas au mur en marche et avec la touche de sprint ({@code vm}, {@code vc}), le permis forcé du staff ({@code d} = 1,
     * {@code /murtest on} : seul lui affiche la ligne de fin de marche au tchat).
     */
    private static boolean courseExigee, diagnostic;
    private static double pasMarche = PAS_MARCHE, pasCourse = PAS_COURSE;
    /** Vitesse du bond (blocs par tick, {@code vb} du permis) ; 0 : le permis ne l'ouvre pas, Espace quitte le mur. */
    private static double pasBond;
    /** Recharge du bond en ticks ({@code br} du permis, 20 par défaut), horloge locale et tick du dernier bond envoyé. */
    private static int rechargeBond = 20, horloge, dernierBond = Integer.MIN_VALUE / 2;
    /** Ligne de fin de marche montrée au tchat à la dernière fin (null : aucune). */
    private static String derniereLigne;
    private static Phase phase = Phase.REPOS;
    private static Sortie sortie = Sortie.VOULUE;
    private static LocalPlayer joueur;
    private static Etat moi;
    private static ClientLevel monde;
    /** Face demandée (attente) ou tenue. */
    private static MurFace face;
    /** Paroi sur l'axe de la normale, et indice de la couche de blocs du mur. */
    private static double plan;
    private static int couche;
    private static int poussee, attente, pas, depuisControle, duree, nbCorrections;
    /** Après un abandon, un refus ou une sortie : il faut cesser de pousser avant une nouvelle demande. */
    private static boolean relacheExigee;
    private static boolean espaceAvant, toucheLache;
    /** Pas de la bascule ou de la sortie voulue, et leur arrivée. */
    private static double dx, dy, dz, cx, cy, cz;

    /* ---- numéros des demandes et passages */
    /** Numéro de la dernière demande envoyée ; numéro de la dernière demande suivie d'un {@code lache}. */
    private static int numero, numeroLache;
    /** Limite contre laquelle on pousse (null : aucune), son sens sur l'axe horizontal de la paroi, et depuis combien de ticks. */
    private static Limite limite;
    private static int limiteSens, pousseeLimite;
    /** Le passage de cette limite a été jugé impossible (ou refusé) : on reste au bord tant qu'on la pousse. */
    private static boolean limiteEchec;
    /** Changement de face demandé et pas encore joué (null : aucun), son numéro, l'accord reçu, l'attente. */
    private static MurFace faceDemandee;
    private static int numeroFace, attenteFace;
    private static boolean accord;
    /** Le {@code lache} de la marche en cours est déjà parti (sortie par le sommet). */
    private static boolean lacheEnvoye;
    /** Chemin du virage ou de la sortie animée : un point par tick, et leur nombre. */
    private static final double[][] CHEMIN = new double[MurTransitions.SORTANT_MAX][3];
    private static int nbPas;
    /** Virage préparé : face d'arrivée, sa paroi, sa couche de blocs ; lacet du départ et quart de tour signé. */
    private static MurFace faceVirage;
    private static double planVirage;
    private static int coucheVirage;
    private static float lacetDepart, lacetTour;
    /** Sortie animée : lacet du corps debout à l'arrivée (face au toit, ou dos au mur). */
    private static float corpsVise;

    /* ---- accroche confirmée, rampe, bond (20/12) */
    /** Numéro de la demande d'accroche de la marche en cours, et sa confirmation par le serveur. */
    private static int numeroAccroche;
    private static boolean confirme;
    /** Vitesse courante sur la paroi (blocs par tick) : part le long de la tangente, part vers le haut. */
    private static double vu, vv;
    /** L'élan de la course de chakra gardé depuis l'accroche : la marche part en course jusqu'au premier arrêt. */
    private static boolean elan;
    /** « Avant » de la caméra sur la paroi (tangente, haut), lu pour le cap à l'arrêt. */
    private static final double[] REGARD = new double[2];
    /** Bond en vol : son joueur, ses ticks, la vitesse laissée au tick d'avant (pour reconnaître une autre force), son numéro. */
    private static LocalPlayer joueurBond;
    private static int bondTicks, numeroBond;
    private static double bondX, bondY, bondZ;

    /* ---- mur à mur et petit saut (22/12) */
    /** Le permis porte {@code sa} = 1 : le serveur connaît le petit saut et l'enchaînement. Recharge courte {@code bc}. */
    private static boolean gestes;
    private static int rechargeEnchaine = 20;
    /** Vol réglé du bond en cours (null : bond libre), maillons de la série, tick de la dernière raccroche. */
    private static MurParcours.Vol vol;
    private static int serie, repriseMur = Integer.MIN_VALUE / 2;
    /** Espace : ticks tenus, appui en attente et son tick, le maintien a déjà servi. */
    private static int espaceTenue, tickAppui;
    private static boolean appuiAttente, maintienServi;
    /** Petit saut : tick en cours (−1 : aucun) et écart réel à la distance de marche. */
    private static int sautTick = -1;
    private static double sautEcart;
    /** Durée de la bascule en cours, élan rendu à sa fin, dernier tick de garde. */
    private static int ticksBascule = TICKS_ACCROCHE;
    private static double repriseU, repriseV;
    private static int derniereGarde = Integer.MIN_VALUE / 2;
    private static final double[] VOULU = new double[2];

    private MurClient() {}

    public static void init() {
        MurCanal.init();
        MurPas.init();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> oublier());
        ClientTickEvents.END_CLIENT_TICK.register(MurClient::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
            dispatcher.register(ClientCommands.literal("murdiag").executes(ctx -> {
                diagLocal = !diagLocal;
                diagDerniere = null;
                ctx.getSource().sendFeedback(Component.literal(diagLocal
                    ? "§7[mur] §fDiagnostic allumé. " + etatDiag() + " Pousse contre un mur : la raison qui bloque s'affiche ici."
                    : "§7[mur] §fDiagnostic éteint."));
                return 1;
            })));
    }

    /* ================================================================ diagnostic (/murdiag, client seul) */

    /**
     * Diagnostic local, sans le serveur ({@code /murdiag}, 22/12) : la condition qui empêche l'accroche s'écrit au tchat
     * et au journal à chaque changement. Né d'un test où aucune demande ne partait, sans un mot.
     */
    private static boolean diagLocal;
    private static String diagDerniere;
    /** Pourquoi la dernière {@link #accrochePossible} a échoué. */
    private static String pasDePlace = "";

    private static String etatDiag() {
        return "Autorisation : " + (permis ? (diagnostic ? "forcée (staff)" : "reçue") : "§cnon reçue§f")
            + (permis ? ", course de chakra " + (courseExigee ? "exigée" : "non exigée") : "")
            + ", canal reborn:mur " + (MurCanal.disponible() ? "ouvert" : "§cfermé§f") + ".";
    }

    private static void diag(String raison) {
        if (!diagLocal || raison == null || raison.equals(diagDerniere)) return;
        diagDerniere = raison;
        LOG.info("[murdiag] {}", raison);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.gui.hud.getChat().addClientSystemMessage(Component.literal("§7[mur] §f" + raison));
    }

    /* ================================================================ lecture (mixins, autres modules, banc) */

    public static boolean permis() { return permis; }
    /** Le permis exige la course de chakra pour s'accrocher. */
    public static boolean courseExigee() { return courseExigee; }
    /** Le permis est celui, forcé, du staff ({@code /murtest on}). */
    public static boolean diagnostic() { return diagnostic; }
    /** Vitesses au mur du permis en cours, en blocs par seconde : marche, touche de sprint. */
    public static double vitesseMarche() { return pasMarche * 20.0; }
    public static double vitesseCourse() { return pasCourse * 20.0; }
    /** Vitesse du bond du permis en cours (blocs/s) ; 0 : pas de bond, Espace quitte le mur. */
    public static double vitesseBond() { return pasBond * 20.0; }
    /** Le permis ouvre le petit saut et le mur à mur. */
    public static boolean gestes() { return gestes; }
    /** Le joueur local est en plein petit saut sur la paroi. */
    public static boolean enSaut() { return sautTick >= 0; }
    /** Maillons de la série de bonds en cours, écart du petit saut (banc). */
    public static int serie() { return serie; }
    public static double sautEcart() { return sautEcart; }
    /** Le bond en vol est réglé sur un mur (banc). */
    public static boolean bondGuide() { return vol != null; }
    /** L'accroche en cours a été confirmée par le serveur. */
    public static boolean confirme() { return confirme; }
    /** Vitesse courante sur la paroi, en blocs par seconde (rampe comprise). */
    public static double vitesseParoi() { return Math.sqrt(vu * vu + vv * vv) * 20.0; }
    public static Phase phase() { return phase; }
    public static int corrections() { return nbCorrections; }

    /** La face que tient le joueur local (celle d'arrivée pendant un virage) ; {@code null} hors du mur. */
    public static MurFace faceTenue() { return corpsPris && moi != null ? moi.face : null; }

    /** Numéro de la dernière demande envoyée au serveur. */
    public static int numero() { return numero; }

    /** Banc : la ligne de fin de marche montrée au tchat à la dernière fin (null : aucune, permis ordinaire). */
    public static String derniereLigne() { return derniereLigne; }

    /** Lacet rendu de la paroi d'une entité (degrés), {@code NaN} si elle n'est pas au mur. */
    public static float lacetRendu(int id) {
        Etat s = ETATS.get(id);
        return s == null ? Float.NaN : s.lacet;
    }

    /** État d'une entité ; {@code null} si elle n'est pas au mur. */
    public static Etat etat(int id) { return ETATS.get(id); }

    /** Cette entité a-t-elle le corps couché sur un mur (boîte posée) ? */
    public static boolean auMur(Entity e) {
        if (!actif) return false;
        Etat s = ETATS.get(e.getId());
        return s != null && s.couche;
    }

    /** {@code ClientPacketListenerMurMixin} : une correction de position du serveur pendant la marche. */
    public static void correction() { nbCorrections++; }

    /** La touche de course de chakra a été pressée au mur ({@code allure/Allure}, qui lit ses appuis d'abord) : on lâche. */
    public static void toucheLache() { toucheLache = true; }

    /**
     * Appuis de la touche de course de chakra restés sans lecteur ({@code Allure} ne les lit que si le serveur a activé
     * les allures) : vidés, vrai s'il y en avait.
     */
    private static boolean toucheCourse() {
        net.minecraft.client.KeyMapping k = fr.reborn.hud.keybind.HudKeybinds.COURSE_CHAKRA;
        boolean appui = false;
        if (k != null) while (k.consumeClick()) appui = true;
        return appui;
    }

    /* ================================================================ boîte */

    /**
     * Boîte d'une entité ({@code EntityMurMixin}, à chaque {@code setPos}) : couchée pour un avatar de ce client dont
     * l'état est connu, sinon celle du jeu (le cube de la pose de nage pendant un virage ou une sortie animée). Le serveur
     * intégré du solo garde ses boîtes (filtre {@code isClientSide}). Chez le joueur local, pendant la bascule, la boîte
     * ne dépasse pas la paroi.
     */
    public static AABB boite(Entity e, Vec3 p, AABB origine) {
        if (!(e instanceof Avatar) || !e.level().isClientSide()) return origine;
        // un joueur en cours de création (setPos dans son constructeur) n'a pas encore d'identifiant : getId() lèverait
        // une exception, et tout client qui voyait un marcheur plantait à l'arrivée d'un autre joueur (corrigé le 22/12)
        Etat s = ETATS.get(((fr.reborn.hud.mixin.EntityIdByakuganAccessor) e).reborn$idBrut());
        if (s == null || !s.couche || s.cube) return origine;
        MurFace f = s.face;
        double arriere = ARRIERE;
        if (s.local) arriere = Mth.clamp(Math.abs(f.surNormale(p.x, p.z) - s.plan), CONTACT, ARRIERE);
        return couchee(f, p.x, p.y, p.z, arriere);
    }

    static AABB couchee(MurFace f, double x, double y, double z, double arriere) {
        double a = -f.sens() * arriere, b = f.sens() * AVANT;
        double min = Math.min(a, b), max = Math.max(a, b);
        return f.nx != 0
            ? new AABB(x + min, y, z - DEMI, x + max, y + HAUTEUR, z + DEMI)
            : new AABB(x - DEMI, y, z + min, x + DEMI, y + HAUTEUR, z + max);
    }

    /* ================================================================ messages du serveur */

    static void recevoir(JsonObject o) {
        String t = o.has("t") ? o.get("t").getAsString() : "";
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        Integer n = entier(o, "n");
        switch (t) {
            case "permis" -> {
                permis = o.has("on") && o.get("on").getAsBoolean();
                if (permis) {
                    reglages(o);
                    diag("Autorisation reçue du serveur" + (diagnostic ? " (forcée)" : "")
                        + (courseExigee ? ", course de chakra exigée." : ", sans course exigée."));
                    return;
                }
                // la raison courte du serveur (« Plus de chakra. ») : le serveur l'annonce lui-même, le mod la note
                JsonElement r = o.get("r");
                String raison = r != null && r.isJsonPrimitive() && r.getAsJsonPrimitive().isString() ? r.getAsString() : null;
                diag("Autorisation retirée par le serveur" + (raison != null ? " : " + raison : "."));
                if (corpsPris) liberer(p, raison != null ? "permis retiré : " + raison : "permis retiré");
                else renoncer();
            }
            case "etat" -> {
                int id = o.get("e").getAsInt();
                MurFace f = MurFace.de(o.get("f").getAsString());
                if (p == null || mc.level == null) return;
                suivreMonde(mc, p);
                if (id == p.getId()) etatLocal(mc, p, f, n);
                else etatVoisin(mc.level, id, f);
            }
            case "refus" -> {
                String a = o.has("a") && o.get("a").isJsonPrimitive() ? o.get("a").getAsString() : null;
                if ("face".equals(a)) {
                    refusFace(n);
                    return;
                }
                if ("bond".equals(a)) {
                    refusBond(p, n);
                    return;
                }
                // refus d'une demande plus ancienne que la dernière (et que l'accroche en cours)
                if (n != null && n != numero && n != numeroAccroche) return;
                // un refus d'accroche au mur dit que le serveur ne l'y tient pas
                if (corpsPris) liberer(p, "refusé par le serveur");
                else renoncer();
            }
            default -> { }
        }
    }

    private static Integer entier(JsonObject o, String champ) {
        JsonElement e = o.get(champ);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return null;
        return e.getAsInt();
    }

    /**
     * Réglages d'un permis accordé : {@code ce} (1 = course de chakra exigée pour s'accrocher), {@code vm} et {@code vc}
     * (vitesses au mur en marche et avec la touche de sprint, blocs/s), {@code d} (1 = permis forcé du staff). Un champ
     * absent ou hors bornes reprend sa valeur par défaut : pas de course exigée, 3,2 et 5,6 blocs/s, permis ordinaire.
     * {@code br} : la recharge du bond en ticks (0 à 200, 20 par défaut), attendue avant de renvoyer un bond.
     */
    private static void reglages(JsonObject o) {
        Integer ce = entier(o, "ce"), d = entier(o, "d");
        courseExigee = ce != null && ce == 1;
        diagnostic = d != null && d == 1;
        pasMarche = vitesse(o, "vm", PAS_MARCHE, VITESSE_MIN, VITESSE_MAX);
        pasCourse = vitesse(o, "vc", PAS_COURSE, VITESSE_MIN, VITESSE_MAX);
        pasBond = vitesse(o, "vb", 0.0, BOND_VITESSE_MIN, BOND_VITESSE_MAX);
        Integer br = entier(o, "br");
        rechargeBond = br != null && br >= 0 && br <= 200 ? br : 20;
        Integer sa = entier(o, "sa"), bc = entier(o, "bc");
        gestes = pasBond > 0 && sa != null && sa == 1;
        rechargeEnchaine = bc != null && bc >= 0 ? Math.min(bc, rechargeBond) : rechargeBond;
    }

    /** Un pas par tick tiré d'une vitesse en blocs/s du permis ; {@code defaut} si elle manque ou sort des bornes. */
    private static double vitesse(JsonObject o, String champ, double defaut, double min, double max) {
        JsonElement e = o.get(champ);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return defaut;
        double v = e.getAsDouble();
        return Double.isFinite(v) && v >= min && v <= max ? v / 20.0 : defaut;
    }

    /** Hors du mur, une demande restée sans suite (permis retiré, refus tardif) : on attend que le joueur cesse de pousser. */
    private static void renoncer() {
        if (phase != Phase.REPOS) return;
        relacheExigee = true;
    }

    /** Le serveur refuse le changement de face : le joueur reste sur sa face, arrêté au bord, toujours au mur. */
    private static void refusFace(Integer n) {
        if (faceDemandee == null || (n != null && n != numeroFace)) return;
        faceDemandee = null;
        accord = false;
        limiteEchec = true;
    }

    /** Le serveur refuse le bond : le vol s'arrête là, le corps retombe (le serveur l'a déjà rendu à la gravité). */
    private static void refusBond(LocalPlayer p, Integer n) {
        if (phase != Phase.BOND || (n != null && n != numeroBond)) return;
        if (p != null) {
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(0.0, Math.min(0.0, v.y), 0.0);
        }
        finirBond();
    }

    /**
     * L'état du joueur lui-même : la confirmation de son accroche (la bascule est déjà partie), l'accord d'un virage, ou
     * le serveur qui le lâche.
     */
    private static void etatLocal(Minecraft mc, LocalPlayer p, MurFace f, Integer n) {
        // accusé d'une demande plus ancienne que la dernière (virage annulé, deux coins enchaînés) : en retard ; la
        // confirmation de l'accroche peut arriver après une demande de face partie pendant qu'elle voyageait
        if (n != null && n != numero && !(corpsPris && n == numeroAccroche)) return;
        // sortie par le sommet : le lache est déjà parti, l'écho du serveur ne doit pas couper l'animation
        if (corpsPris && lacheEnvoye) return;
        if (!corpsPris) {
            // hors du mur, « - » n'est que l'écho d'un lache (ou d'un bond) déjà envoyé
            if (f == null) return;
            // réponse à une demande suivie depuis d'un lache : le serveur a lâché le joueur après l'avoir écrite
            if (n != null && n <= numeroLache) return;
            // état que le mod n'attend pas : le serveur n'en envoie jamais de lui-même au joueur, donc il le tient au
            // mur ; le mod le rend, le serveur retire pose et gravité
            MurCanal.lache(0);
            numeroLache = numero;
            renoncer();
            return;
        }
        if (f == null) {
            // pas encore confirmé : un « - » sans numéro est l'écho d'un lache précédent (un refus arrive par « refus »)
            if (!confirme && n == null) return;
            liberer(p, "lâché par le serveur");
            return;
        }
        if (!confirme && n != null && n == numeroAccroche) {
            if (f == face) confirme = true;
            else liberer(p, "face imprévue");
            return;
        }
        if (n != null && n == numeroFace) {
            // l'accord d'un virage : il partira quand la poussée aura tenu ; une demande déjà oubliée (sortie
            // commencée entre-temps, son lache suit) ne change plus rien
            if (faceDemandee != null && f == faceDemandee) accord = true;
            return;
        }
        if (moi.face == f) {
            confirme = true;   // rappel du serveur, ou accusé d'une annulation
            return;
        }
        liberer(p, "face imprévue");
    }

    /**
     * L'état d'un autre joueur, diffusé par le serveur à ceux qui le voient : sa boîte et son corps en dépendent. Une
     * nouvelle face alors qu'il est déjà couché est un virage de coin : le corps tourne vers elle au plus de
     * {@value #LACET_PAS}° par tick, avec le cube pour boîte le temps du virage.
     */
    private static void etatVoisin(ClientLevel level, int id, MurFace f) {
        Etat s = ETATS.get(id);
        if (f == null) {
            if (s == null) return;
            s.couche = false;
            s.monte = false;
            if (s.k <= 0f) ETATS.remove(id);
        } else {
            boolean nouveau = s == null || !s.couche || s.face == null;
            if (s == null) {
                s = new Etat(id);
                ETATS.put(id, s);
            }
            if (nouveau) {
                s.lacet = s.lacetAvant = s.lacetCible = f.lacet;
                s.cube = false;
            } else if (s.face != f) {
                s.lacetCible = s.lacet + court(f.lacet - s.lacet);
                s.cube = true;
            }
            s.face = f;
            s.couche = true;
            s.monte = true;
            if (nouveau) {
                s.chemin = 0.0;
                s.vitesse = 0.0;
            }
        }
        actif = !ETATS.isEmpty();
        // la boîte n'est refaite que par setPos : un joueur immobile garderait l'ancienne
        Entity e = level.getEntity(id);
        if (e == null) return;
        if (s != null) {
            s.entite = e;
            s.x = e.getX();
            s.y = e.getY();
            s.z = e.getZ();
            // l'accroche d'un autre joueur s'entend (son pas sur le bloc du mur, un peu plus fort)
            if (f != null && s.k <= 0f) MurPas.accroche(level, s, e.getX(), e.getY(), e.getZ());
        }
        e.refreshDimensions();
    }

    /* ================================================================ tick */

    private static void tick(Minecraft mc) {
        horloge++;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            if (actif || phase != Phase.REPOS) oublier();
            return;
        }
        suivreMonde(mc, p);
        local(mc, p);
        if (MurCamera.actif) MurCamera.tick(mc);
        if (actif) entites(mc.level);
    }

    /** Changement de monde : les identifiants d'entité de l'ancien ne valent plus rien. */
    private static void suivreMonde(Minecraft mc, LocalPlayer p) {
        if (mc.level == monde) return;
        monde = mc.level;
        if (corpsPris) liberer(p, "changement de monde");
        finirBond();
        ETATS.clear();
        actif = false;
    }

    private static void local(Minecraft mc, LocalPlayer p) {
        switch (phase) {
            case REPOS -> pousser(mc, p);
            case BOND -> {
                // le vol est joué par voyage ; la touche de course de chakra n'y fait rien
                toucheCourse();
                lireEspace(mc);   // un appui un peu en avance, ou la touche gardée, compte à l'arrivée
                if (p != joueurBond) finirBond();
            }
            case BASCULE, MARCHE, VIRAGE, SORTIE -> {
                duree++;
                // Espace (un nouvel appui) bondit, ou lâche sans permis de bond ; la touche de course de chakra lâche ;
                // le clavier n'est lu qu'au mur
                boolean appui = lireEspace(mc);
                if (toucheCourse()) toucheLache = true;
                String rupture = rupture(p);
                // l'accroche part sans attendre le serveur : sans sa confirmation en une seconde, on lâche
                if (rupture == null && !confirme && ++attente > TICKS_REPONSE) rupture = "sans réponse du serveur";
                if (rupture != null) liberer(p, rupture);
                else {
                    MurCamera.tenir(mc);
                    if (phase == Phase.MARCHE) {
                        if (MurCamera.parcours() && horloge - repriseMur > FIN_PARCOURS && sautTick < 0) {
                            serie = 0;
                            MurCamera.finParcours();
                        }
                        if (toucheLache) sortir(p);
                        else if (gestes && espace(mc, p)) {
                            // saut ou bond parti
                        } else if (!gestes && appui) {
                            // pendant la recharge du bond, l'appui ne fait rien : on reste au mur, sans message
                            if (pasBond <= 0) sortir(p);
                            else if (horloge - dernierBond >= rechargeBond) bondir(mc, p, true);
                        } else if (++depuisControle >= TICKS_CONTROLE) {
                            depuisControle = 0;
                            // le mur a disparu sous le corps (bloc cassé, porte ouverte) : on se relève
                            if (!paroiPleine(p.level(), moi.face, couche, moi.face.surParoi(p.getX(), p.getZ()), p.getY())) sortir(p);
                        }
                    }
                }
            }
        }
        toucheLache = false;
    }

    /** Lit Espace (au mur ou en vol) : vrai à un nouvel appui, gardé en attente pour {@link #espace}. */
    private static boolean lireEspace(Minecraft mc) {
        boolean tenue = mc.options.keyJump.isDown() && mc.gui.screen() == null;
        boolean appui = tenue && !espaceAvant;
        espaceAvant = tenue;
        espaceTenue = tenue ? espaceTenue + 1 : 0;
        if (appui) {
            appuiAttente = true;
            maintienServi = false;
            tickAppui = horloge;
        }
        return appui;
    }

    /**
     * Espace au mur, permis avec les gestes : un appui bref fait un petit saut, la touche tenue bondit. Juste après une
     * raccroche, un simple appui bondit déjà, et la touche restée tenue enchaîne seule (vers un mur seulement).
     *
     * @return vrai si le corps a quitté la marche ordinaire à ce tick
     */
    private static boolean espace(Minecraft mc, LocalPlayer p) {
        if (CombatInput.INSTANCE.isBlocking()) {
            appuiAttente = false;
            return false;
        }
        int depuis = horloge - repriseMur;
        boolean suite = serie > 0 && depuis <= ENCHAINE;
        boolean pret = suite ? depuis >= rechargeEnchaine : horloge - dernierBond >= rechargeBond;
        if (appuiAttente && horloge - tickAppui > TAMPON) appuiAttente = false;
        if (appuiAttente && suite) {
            if (!pret) return false;
            appuiAttente = false;
            maintienServi = true;
            if (bondir(mc, p, false)) return true;
            maintienServi = false;   // aucun mur à portée : l'appui redevient un petit saut, la touche tenue un bond libre
            espaceTenue = Math.min(espaceTenue, 1);
            sauter();
            return false;
        }
        if (appuiAttente) {
            appuiAttente = false;
            sauter();
            return false;
        }
        if (espaceTenue < MAINTIEN || maintienServi || !pret) return false;
        // la touche gardée depuis un bond d'avant n'enchaîne qu'après un court appui au mur, et jamais dans le vide
        boolean gardee = suite && tickAppui < repriseMur;
        if (gardee && depuis < TICKS_RACCROCHE + MAINTIEN) return false;
        maintienServi = true;
        if (!bondir(mc, p, !gardee)) return false;
        return true;
    }

    /** Le petit saut part : le mod le joue seul, le serveur est prévenu pour tolérer l'écart. */
    private static void sauter() {
        if (sautTick >= 0) return;
        sautTick = 0;
        sautEcart = 0.0;
        MurCanal.saut(++numero);
    }

    /** Ce qui retire le corps du mur sans attendre : le joueur n'est plus en état de marcher. */
    private static String rupture(LocalPlayer p) {
        if (p != joueur) return "joueur remplacé";
        if (!p.isAlive()) return "mort";
        if (p.isSpectator() || p.getAbilities().flying || p.isPassenger() || p.isFallFlying()) return "autre déplacement";
        if (p.isInWater() || p.isInLava()) return "eau";
        if (ChakraJump.INSTANCE.enVol()) return "saut chargé";
        var ko = fr.reborn.hud.ko.KoClient.state();
        if (ko != null && (ko.phase() == 1 || ko.phase() == 2)) return "à terre";
        // la garde se tient au mur (combat au mur, 22/12) ; l'état du serveur suit la relâche avec un peu de retard
        if (CombatInput.INSTANCE.isBlocking()) derniereGarde = horloge;
        if (EtatClient.enJeu() && EtatClient.refuse("mob") && horloge - derniereGarde > TICKS_REPONSE) return "mouvement refusé";
        return null;
    }

    /** Le joueur est-il en état de s'accrocher (le serveur revérifie tout) ? */
    private static boolean libre(LocalPlayer p) {
        return pasLibre(p) == null;
    }

    /** Ce qui empêche de s'accrocher dans l'état du joueur (null : rien), en clair pour {@code /murdiag}. */
    private static String pasLibre(LocalPlayer p) {
        if (!p.isAlive()) return "mort";
        if (p.isSpectator()) return "en spectateur";
        if (p.getAbilities().flying) return "en vol (créatif)";
        if (p.isPassenger() || p.isFallFlying()) return "monture ou élytres";
        if (p.isInWater() || p.isInLava()) return "dans l'eau";
        if (p.onClimbable()) return "sur une échelle ou une liane";
        if (ChakraJump.INSTANCE.phase() != ChakraJump.Phase.REPOS) return "saut chargé en cours (" + ChakraJump.INSTANCE.phase() + ")";
        if (fr.reborn.hud.armes.ArmesRegles.enGarde()) return "en garde";
        var ko = fr.reborn.hud.ko.KoClient.state();
        if (ko != null && (ko.phase() == 1 || ko.phase() == 2)) return "à terre (KO)";
        if (EtatClient.enJeu() && EtatClient.refuse("mob")) return "état qui refuse la mobilité (" + EtatClient.raison("mob") + ")";
        return null;
    }

    /* ================================================================ accroche */

    /**
     * Au repos, permis en main : trois ticks de poussée contre un mur plein (un seul en course de chakra : la course ne
     * meurt pas contre le mur) envoient la demande, et la bascule part aussitôt. Si le permis exige la course de chakra
     * ({@code ce}), rien n'est tenté sans elle : pousser contre un mur en marchant reste ce qu'il était.
     */
    private static void pousser(Minecraft mc, LocalPlayer p) {
        if (diagLocal) diagPoussee(mc, p);
        if (!permis) {
            poussee = 0;
            return;
        }
        boolean geste = !courseExigee || NarutoRun.INSTANCE.isActive();
        MurFace f = geste && p.horizontalCollision && mc.gui.screen() == null && libre(p) ? faceVisee(p) : null;
        if (f == null) {
            poussee = 0;
            // réarmé seulement quand plus aucune touche de déplacement n'est tenue : après une sortie le joueur n'est
            // plus en collision (horizontalCollision n'est écrit que par move), la garde tombait au tick même
            Vec2 mv = p.input.getMoveVector();
            if (mv.x * mv.x + mv.y * mv.y < 0.01f) relacheExigee = false;
            return;
        }
        if (relacheExigee) return;
        if (f != face) {
            face = f;
            poussee = 0;
        }
        if (++poussee < (NarutoRun.INSTANCE.isActive() ? 1 : TICKS_POUSSEE)) return;
        poussee = 0;
        if (!MurCanal.disponible()) {
            diag("Canal reborn:mur fermé : le serveur n'écoute pas, la demande ne part pas.");
            return;
        }
        if (!accrochePossible(mc.level, p, f)) {
            diag(pasDePlace);
            return;
        }
        diag("Demande d'accroche envoyée (face " + f.code + ").");
        MurCanal.accroche(f, ++numero, false);
        numeroAccroche = numero;
        commencer(mc, p, false);
    }

    /**
     * {@code /murdiag} : touches de déplacement tenues au repos, la première condition de {@link #pousser} qui manque.
     * Les dernières (canal, place couchée) ne se lisent qu'au bout de la poussée, dans {@link #pousser}.
     */
    private static void diagPoussee(Minecraft mc, LocalPlayer p) {
        Vec2 mv = p.input.getMoveVector();
        if (mv.x * mv.x + mv.y * mv.y < 0.01f) return;
        String r;
        if (!permis) r = "Pas d'autorisation du serveur : rien n'est tenté (fais /murtest on, ou vérifie le déblocage).";
        else if (courseExigee && !NarutoRun.INSTANCE.isActive()) r = "Course de chakra pas active : elle est exigée pour s'accrocher.";
        else if (!p.horizontalCollision) r = "Pas de contact : le jeu ne voit pas de mur devant toi.";
        else if (mc.gui.screen() != null) r = "Un écran est ouvert.";
        else if ((r = pasLibre(p)) != null) r = "Bloqué : " + r + ".";
        else if (faceVisee(p) == null) r = "Tu ne pousses pas vers le mur (plus de 60° d'écart).";
        else if (relacheExigee) r = "Relâche toutes les touches de déplacement avant de réessayer.";
        else return;
        diag(r);
    }

    /** La face du mur vers lequel le joueur pousse : direction voulue à moins de 60° de {@code −n}. */
    private static MurFace faceVisee(LocalPlayer p) {
        Vec2 mv = p.input.getMoveVector();
        if (mv.x * mv.x + mv.y * mv.y < 0.01f) return null;
        double lacet = Math.toRadians(p.getYRot()), sin = Math.sin(lacet), cos = Math.cos(lacet);
        double wx = mv.x * cos - mv.y * sin, wz = mv.y * cos + mv.x * sin;
        double max = 0.5 * Math.sqrt(wx * wx + wz * wz);
        MurFace visee = null;
        for (MurFace f : FACES) {
            double d = -(wx * f.nx + wz * f.nz);
            if (d >= max) {
                max = d;
                visee = f;
            }
        }
        return visee;
    }

    /**
     * La place couchée existe-t-elle : joueur debout contre un mur plat et plein, mur plein sous tout le corps à
     * l'arrivée, 1,8 de libre devant la paroi ? Pose la paroi et l'arrivée de la bascule.
     */
    private static boolean accrochePossible(Level level, LocalPlayer p, MurFace f) {
        int sens = f.sens();
        double c = f.surNormale(p.getX(), p.getZ());
        // demi-largeur réelle du corps debout : la taille du personnage (attribut d'échelle de ShinobiCore) la change ;
        // avec 0,3 fixe, tout personnage qui n'était pas à l'échelle 1 n'était jamais « collé » (test du 22/12)
        double contact = p.getBbWidth() / 2.0;
        int bloc = Mth.floor(c - sens * (contact + TOLERANCE));
        double paroi = sens > 0 ? bloc + 1 : bloc;
        double ecart = (c - paroi) * sens - contact;
        if (Math.abs(ecart) > 0.02) {
            pasDePlace = String.format(java.util.Locale.ROOT,
                "Pas collé à une paroi plate (écart %.3f bloc) : mur en relief, dalle, escalier, barrière ou vitre ?", ecart);
            return false;
        }
        double y = p.getY() + ELAN;
        if (!paroiPleine(level, f, bloc, f.surParoi(p.getX(), p.getZ()), y)) {
            pasDePlace = "Mur pas plein sur toute la hauteur du corps couché (environ 3 blocs au-dessus des pieds).";
            return false;
        }
        double n = paroi + sens * DISTANCE;
        double x = f.nx != 0 ? n : p.getX(), z = f.nx != 0 ? p.getZ() : n;
        if (!level.noCollision(p, couchee(f, x, y, z, ARRIERE).deflate(1.0e-4))) {
            pasDePlace = "Pas de place devant le mur pour le corps couché (un bloc gêne à côté ou au-dessus).";
            return false;
        }
        plan = paroi;
        couche = bloc;
        cx = x;
        cy = y;
        cz = z;
        return true;
    }

    /**
     * La demande d'accroche vient de partir : la bascule part sans attendre la réponse (le serveur accepte le corps à
     * hauteur du torse le temps qu'elle lui parvienne). {@link #face}, {@link #plan}, {@link #couche} et l'arrivée de la
     * bascule sont posés par {@link #accrochePossible}.
     */
    private static void commencer(Minecraft mc, LocalPlayer p, boolean raccroche) {
        Etat s = new Etat(p.getId());
        s.face = face;
        s.local = true;
        s.couche = true;
        s.monte = true;
        s.plan = plan;
        s.entite = p;
        s.lacet = s.lacetAvant = s.lacetCible = face.lacet;
        s.x = p.getX();
        s.y = p.getY();
        s.z = p.getZ();
        ETATS.put(s.id, s);
        actif = true;
        moi = s;
        joueur = p;
        phase = Phase.BASCULE;
        sortie = Sortie.VOULUE;
        pas = 0;
        duree = 0;
        nbCorrections = 0;
        depuisControle = 0;
        lacheEnvoye = false;
        confirme = false;
        attente = 0;
        vu = vv = 0.0;
        // une raccroche garde l'élan du vol et bascule plus vite ; l'accroche ordinaire ouvre une nouvelle série
        elan = raccroche || NarutoRun.INSTANCE.isActive();
        ticksBascule = raccroche && gestes ? TICKS_RACCROCHE : TICKS_ACCROCHE;
        sautTick = -1;
        sautEcart = 0.0;
        if (raccroche) {
            repriseMur = horloge;
            maintienServi = false;           // la touche restée tenue peut enchaîner (espace)
            if (gestes && repriseU * repriseU + repriseV * repriseV > 0.01) s.cap = s.capAvant = (float) Math.atan2(-repriseU, repriseV);
        } else {
            serie = 0;
            repriseU = repriseV = 0.0;
            espaceTenue = 0;
            appuiAttente = false;
            maintienServi = true;
        }
        oublierLimite();
        MurEntrees.oublier();
        toucheLache = false;
        if (!raccroche || !gestes) espaceAvant = true;   // Espace tenue à l'accroche (saut contre le mur) : il faudra un nouvel appui
        dx = (cx - p.getX()) / ticksBascule;
        dy = (cy - p.getY()) / ticksBascule;
        dz = (cz - p.getZ()) / ticksBascule;
        toucheCourse();                      // appuis d'avant le mur : oubliés
        MurCamera.accrocher(mc, p, face);   // avant la pose : le cadrage part de l'œil debout
        corpsPris = true;
        MurPas.accroche(mc.level, s, cx, cy, cz, 1f + 0.06f * Math.min(serie, 6));   // le pied se pose sur la paroi : son de pas plus fort, un cercle
        p.setPose(Pose.SWIMMING);
        p.refreshDimensions();
    }

    /* ================================================================ déplacement (PlayerMurMixin) */

    /** {@code PlayerMurMixin}, avant {@code Player.updatePlayerPose} : le jeu remettrait la pose debout à chaque tick. */
    public static void tenirPose(LocalPlayer p) {
        if (p.getPose() != Pose.SWIMMING) p.setPose(Pose.SWIMMING);
    }

    /**
     * Un tick de déplacement au mur, à la place de {@code Player.travel} pour le joueur local : ni gravité, ni frottement,
     * ni glisse. Les collisions restent celles du jeu ({@code move}), avec la boîte couchée ; virages et sorties animées
     * suivent des points lus libres.
     *
     * @return vrai si le tick a été joué ici (le jeu ne fait rien de plus)
     */
    public static boolean voyage(LocalPlayer p) {
        if (enBond) return bondEtape(p);
        if (!corpsPris || p != joueur) return false;
        // un autre déplacement a pris le corps (saut chargé parti, vol, monture) : le tick de fin lâchera
        if (ChakraJump.INSTANCE.enVol() || p.getAbilities().flying || p.isPassenger()) return false;
        Etat s = moi;
        s.kAvant = s.k;
        s.capAvant = s.cap;
        Vec3 rendu = Vec3.ZERO;
        switch (phase) {
            case BASCULE -> {
                p.move(MoverType.SELF, new Vec3(dx, dy, dz));
                s.k = ++pas / (float) ticksBascule;
                if (pas >= ticksBascule) {
                    if (p.distanceToSqr(cx, cy, cz) > 0.0625) {
                        liberer(p, "accroche gênée");
                        return true;
                    }
                    p.setPos(cx, cy, cz);
                    phase = Phase.MARCHE;
                    // Z tenue : la marche reprend la montée de la bascule au lieu de repartir de l'arrêt
                    Minecraft mc = Minecraft.getInstance();
                    vu = 0.0;
                    vv = mc.options.keyUp.isDown() && mc.gui.screen() == null ? Math.max(0.0, dy) : 0.0;
                    if (repriseU != 0.0 || repriseV != 0.0) {
                        vu = repriseU;   // l'élan du vol, le long de la paroi
                        vv = repriseV;
                        repriseU = repriseV = 0.0;
                    }
                }
            }
            case MARCHE -> marcher(p, s);
            case VIRAGE -> {
                double[] c = CHEMIN[pas++];
                p.setPos(c[0], c[1], c[2]);
                s.lacetCible = lacetDepart + lacetTour * pas / nbPas;
                if (pas >= nbPas) finirVirage(p, s);
            }
            case SORTIE -> {
                if (sortie == Sortie.VOULUE) {
                    // vers la paroi, la boîte couchée buterait contre le mur : la place debout a été lue libre, on y glisse
                    if (++pas >= TICKS_SORTIE) p.setPos(cx, cy, cz);
                    else p.setPos(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                    s.k = 1f - pas / (float) TICKS_SORTIE;
                    if (pas >= TICKS_SORTIE) finir(p);
                } else {
                    // sommet ou pied : le corps se redresse le long d'un chemin lu libre, et se tourne vers son arrivée
                    // (s.debout, lu par le rendu : yBodyRot est réécrit à la fin du tick par LocalPlayerBodyMixin)
                    double[] c = CHEMIN[pas++];
                    p.setPos(c[0], c[1], c[2]);
                    s.k = 1f - pas / (float) nbPas;
                    if (pas >= nbPas) {
                        // sommet : le jeu reprend avec l'élan du dernier pas (on continue sur le toit), pied : à l'arrêt
                        if (sortie == Sortie.SOMMET && nbPas >= 2) {
                            double[] a = CHEMIN[nbPas - 2];
                            rendu = new Vec3(c[0] - a[0], 0.0, c[2] - a[2]);
                        }
                        finir(p);
                    }
                }
            }
            default -> { }
        }
        p.setDeltaMovement(rendu);
        p.setOnGround(false);
        p.resetFallDistance();
        return true;
    }

    private static void marcher(LocalPlayer p, Etat s) {
        Minecraft mc = Minecraft.getInstance();
        MurFace f = s.face;
        int sens = f.sens();
        // P tenu à 0,9 de la paroi : un écart infime est rattrapé, un grand (correction du serveur ailleurs) fait lâcher
        double avantSaut = sautEcart;
        double ecart = (f.surNormale(p.getX(), p.getZ()) - s.plan) * sens - DISTANCE - avantSaut;
        if (sautTick >= 0) pasDeSaut(p, s, f);
        if (Math.abs(ecart) > EPS || sautEcart != avantSaut) {
            if (Math.abs(ecart) > TOLERANCE) {
                liberer(p, "écarté de la paroi");
                return;
            }
            double n = s.plan + sens * (DISTANCE + sautEcart);
            p.setPos(f.nx != 0 ? n : p.getX(), p.getY(), f.nx != 0 ? p.getZ() : n);
        }
        // la direction voulue sur la paroi : touches continues, tirées de la caméra (MurEntrees)
        boolean veut = MurEntrees.lire(mc, f) && !CombatInput.INSTANCE.isBlocking();   // en garde : immobile
        if (!veut) elan = false;   // l'élan de la course gardé de l'accroche tombe au premier arrêt
        double allure = MurEntrees.course || elan ? pasCourse : pasMarche;
        double tu = veut ? MurEntrees.u * allure : 0.0, tv = veut ? MurEntrees.v * allure : 0.0;
        rampe(tu, tv);
        // le devant du corps se tourne vers le sens de marche (vers le bas compris : tête la première) ; à l'arrêt, il
        // suit le regard comme le corps du jeu
        if (veut) s.cap = tourner(s.cap, (float) Math.atan2(-tu, tv), 0.4f);
        else capArret(p, s, f);

        Level level = p.level();
        // le pied du mur : à moins d'un bloc du sol en descendant, on se redresse au sol, dos au mur
        if (veut && sautTick < 0 && MurEntrees.v < 0 && !level.noCollision(p, p.getBoundingBox().expandTowards(0, -1.0, 0))) {
            limite(p, s, null, 0);
            sortirParLeBas(p);
            return;
        }
        double mu = vu, mv = vv;
        // les bords : il faut du mur plein sous tout le corps (au plus quatre lectures de bloc par tick)
        double u = f.surParoi(p.getX(), p.getZ()), y = p.getY();
        double vouluU = mu * f.sensTangente();
        double pu = borner(level, f, vouluU, u - DEMI, u + DEMI, y, y + HAUTEUR, false);
        double pv = borner(level, f, mv, y, y + HAUTEUR, u + pu - DEMI, u + pu + DEMI, true);
        if (pu != 0 || pv != 0) p.move(MoverType.SELF, f.nx != 0 ? new Vec3(0, pv, pu) : new Vec3(pu, pv, 0));
        double fait = f.surParoi(p.getX(), p.getZ()) - u, faitV = p.getY() - y;
        // un bord ou un obstacle arrêtent net : la vitesse suit ce que le corps a vraiment fait
        if (Math.abs(fait) < Math.abs(vouluU) - 1.0e-4) vu = fait * f.sensTangente();
        if (Math.abs(faitV) < Math.abs(mv) - 1.0e-4) vv = faitV;
        if (!veut || sautTick >= 0) {
            limite(p, s, null, 0);   // plus de poussée : un virage pas encore parti est annulé
            return;
        }
        // la limite poussée : la fin du mur (rognée par borner) ou un obstacle (arrêt par les collisions du jeu)
        Limite lim = null;
        int sensLimite = 0;
        // (la vitesse doit déjà aller dans le sens voulu : pendant un demi-tour, l'ancien sens ne pousse rien)
        if (Math.abs(MurEntrees.u) >= POUSSEE_MIN && vouluU * MurEntrees.u * f.sensTangente() > 0) {
            if (Math.abs(pu) < Math.abs(vouluU) - EPS) lim = Limite.BORD;
            else if (Math.abs(fait) < Math.abs(pu) - 1.0e-4) lim = Limite.OBSTACLE;
            sensLimite = MurEntrees.u * f.sensTangente() > 0 ? 1 : -1;
        }
        if (lim == null && MurEntrees.v >= POUSSEE_MIN && pv < mv - EPS) {
            lim = Limite.HAUT;
            sensLimite = 1;
        }
        limite(p, s, lim, sensLimite);
    }

    /** Un tick du petit saut : l'écart suit une cloche ; un obstacle au-dessus du corps le retient où il est. */
    private static void pasDeSaut(LocalPlayer p, Etat s, MurFace f) {
        if (++sautTick >= SAUT_TICKS) {
            sautTick = -1;
            sautEcart = 0.0;
            MurPas.accroche(monde, s, p.getX(), p.getY(), p.getZ(), 1f);
            return;
        }
        double t = sautTick / (double) SAUT_TICKS, h = 4.0 * SAUT_HAUT * t * (1.0 - t);
        if (h > sautEcart) {
            double n = s.plan + f.sens() * (DISTANCE + h);
            if (!p.level().noCollision(p, couchee(f, f.nx != 0 ? n : p.getX(), p.getY(), f.nx != 0 ? p.getZ() : n, ARRIERE)
                .deflate(1.0e-4))) return;
        }
        sautEcart = h;
    }

    /**
     * La vitesse sur la paroi rejoint celle voulue ({@code tu}, {@code tv}, blocs par tick) : en
     * {@value #RAMPE_DEPART} ticks depuis l'arrêt, en {@value #RAMPE_ARRET} pour s'arrêter, ralentir ou tourner
     * franchement. Partir dans le sens où l'on va déjà, ou accélérer, suit la rampe de départ.
     */
    private static void rampe(double tu, double tv) {
        double du = tu - vu, dv = tv - vv, l = Math.sqrt(du * du + dv * dv);
        if (l < 1.0e-9) {
            vu = tu;
            vv = tv;
            return;
        }
        double cible = Math.sqrt(tu * tu + tv * tv), cour = Math.sqrt(vu * vu + vv * vv);
        boolean accelere = cible >= cour - 1.0e-9 && tu * vu + tv * vv >= 0.7 * cible * cour;
        double pas = accelere ? Math.max(pasMarche, cible) / RAMPE_DEPART : Math.max(pasMarche, cour) / RAMPE_ARRET;
        if (l <= pas) {
            vu = tu;
            vv = tv;
        } else {
            vu += du * pas / l;
            vv += dv * pas / l;
        }
    }

    /**
     * À l'arrêt, caméra « Suit la paroi » : le corps suit le regard projeté sur la paroi dès qu'il s'en écarte de plus
     * de {@value #CAP_ARRET_DEG}°, juste assez pour revenir à cet écart (le corps du jeu fait de même). Regarder derrière
     * soi tourne donc le corps, et la tête reste dans ses bornes.
     */
    private static void capArret(LocalPlayer p, Etat s, MurFace f) {
        if (!MurCamera.suit()) return;
        MurEntrees.avant(p, f, REGARD);
        s.cap = suivreRegard(s.cap, (float) Math.atan2(-REGARD[0], REGARD[1]));
    }

    /**
     * Un cap qui suit le regard {@code vise} (radians) sans s'en écarter de plus de {@value #CAP_ARRET_DEG}° : tiré
     * juste ce qu'il faut, au tick même (la règle du corps du jeu, {@code LocalPlayerBodyMixin}). Un regard qui tourne
     * vite ne laisse donc jamais la tête au bout de son débattement.
     */
    private static float suivreRegard(float cap, float vise) {
        float ecart = (vise - cap) % TOUR;
        if (ecart > DEMI_TOUR) ecart -= TOUR;
        else if (ecart < -DEMI_TOUR) ecart += TOUR;
        if (Math.abs(ecart) <= CAP_ARRET) return cap;
        return cap + ecart - Math.copySign(CAP_ARRET, ecart);
    }

    /**
     * Borne un pas {@code a} le long d'un axe de la paroi : le bord meneur du corps ({@code min} à {@code max} sur cet axe,
     * {@code oMin} à {@code oMax} sur l'autre) n'entre dans une nouvelle rangée de blocs que si elle est pleine ; sinon il
     * s'arrête pile à sa limite.
     */
    private static double borner(Level level, MurFace f, double a, double min, double max, double oMin, double oMax, boolean vertical) {
        if (a == 0) return 0;
        boolean plus = a > 0;
        double bord = plus ? max : min;
        int ici = Mth.floor(plus ? bord - EPS : bord + EPS), la = Mth.floor(plus ? bord + a - EPS : bord + a + EPS);
        if (la == ici) return a;
        int o0 = Mth.floor(oMin + EPS), o1 = Mth.floor(oMax - EPS);
        for (int o = o0; o <= o1; o++) {
            if (!plein(level, f, couche, vertical ? o : la, vertical ? la : o)) return (plus ? la : ici) - bord;
        }
        return a;
    }

    /** Le mur est-il plein sous tout le corps ({@code u} : centre sur l'horizontale de la paroi, {@code y} : bas) ? */
    static boolean paroiPleine(Level level, MurFace f, int bloc, double u, double y) {
        for (int cu = Mth.floor(u - DEMI + EPS), u1 = Mth.floor(u + DEMI - EPS); cu <= u1; cu++) {
            for (int cy = Mth.floor(y + EPS), y1 = Mth.floor(y + HAUTEUR - EPS); cy <= y1; cy++) {
                if (!plein(level, f, bloc, cu, cy)) return false;
            }
        }
        return true;
    }

    /** Bloc de la couche du mur dont la face tournée vers {@code n} est pleine (forme de collision, règle du serveur). */
    static boolean plein(Level level, MurFace f, int bloc, int cu, int cy) {
        return MurTransitions.facePleine(boites(level, f.nx != 0 ? bloc : cu, cy, f.nx != 0 ? cu : bloc), f);
    }

    /** Boîtes de collision d'un bloc dans son repère : rien n'est créé pour un bloc plein ou vide. */
    private static Collection<double[]> boites(Level level, int x, int y, int z) {
        if (level == null) return List.of();
        POS.set(x, y, z);
        BlockState etat = level.getBlockState(POS);
        if (etat.isCollisionShapeFullBlock(level, POS)) return BLOC_PLEIN;
        VoxelShape forme = etat.getCollisionShape(level, POS);
        if (forme.isEmpty()) return List.of();
        List<double[]> l = new ArrayList<>(4);
        forme.forAllBoxes((x0, y0, z0, x1, y1, z1) -> l.add(new double[] {x0, y0, z0, x1, y1, z1}));
        return l;
    }

    /** Tourne un angle vers un autre par le plus court chemin (radians). */
    private static float tourner(float de, float vers, float part) {
        float d = (vers - de) % TOUR;
        if (d > DEMI_TOUR) d -= TOUR;
        else if (d < -DEMI_TOUR) d += TOUR;
        return de + d * part;
    }

    /** Écart d'angle ramené entre −180 et 180 (degrés). */
    private static float court(float d) {
        d %= 360f;
        if (d > 180f) d -= 360f;
        else if (d < -180f) d += 360f;
        return d;
    }

    /* ================================================================ passages : coins et sommet */

    /**
     * Un tick de marche contre une limite ({@code lim}, null : aucune poussée). Une autre limite, ou plus de poussée,
     * remet le compte à zéro et annule un changement de face pas encore joué. Contre le haut : au tick
     * {@value #TICKS_LIMITE}, la sortie par le sommet si elle est possible. Contre un bord ou un obstacle : au premier
     * tick, le coin est jugé et la face demandée ; le virage part quand la poussée a tenu et que l'accord est arrivé.
     */
    private static void limite(LocalPlayer p, Etat s, Limite lim, int sens) {
        if (lim != limite || sens != limiteSens) {
            annulerDemande();
            limite = lim;
            limiteSens = sens;
            pousseeLimite = 0;
            limiteEchec = false;
        }
        if (lim == null) return;
        pousseeLimite++;
        if (lim == Limite.HAUT) {
            if (pousseeLimite == TICKS_LIMITE && !limiteEchec && !sommet(p, s)) limiteEchec = true;
            return;
        }
        if (faceDemandee == null) {
            if (limiteEchec) return;
            if (!MurCanal.disponible() || !preparerCoin(p, s, lim, sens)) {
                limiteEchec = true;
                return;
            }
            faceDemandee = faceVirage;
            numeroFace = ++numero;
            accord = false;
            attenteFace = 0;
            MurCanal.face(faceDemandee, numeroFace);
            return;
        }
        if (accord && pousseeLimite >= TICKS_LIMITE) {
            // le joueur a pu glisser le long du bord depuis la demande : le virage est relu à l'instant du départ
            if (preparerCoin(p, s, lim, sens) && faceVirage == faceDemandee) virer(p, s);
            else {
                annulerDemande();
                limiteEchec = true;
            }
            return;
        }
        if (++attenteFace > TICKS_REPONSE) {
            // sans accord après une seconde : abandon, on reste au bord (le serveur revient à l'ancienne face)
            annulerDemande();
            limiteEchec = true;
        }
    }

    /** Annule un changement de face demandé et pas encore joué : l'ancienne face est redemandée. */
    private static void annulerDemande() {
        if (faceDemandee == null) return;
        faceDemandee = null;
        accord = false;
        if (moi != null) MurCanal.face(moi.face, ++numero);
    }

    /** Fin de la marche ou nouvelle accroche : plus de limite, plus de demande en cours (rien n'est envoyé). */
    private static void oublierLimite() {
        limite = null;
        limiteSens = 0;
        pousseeLimite = 0;
        limiteEchec = false;
        faceDemandee = null;
        accord = false;
    }

    /**
     * Prépare le coin de cette limite depuis la position actuelle : face d'arrivée ({@link #faceVirage}), paroi, couche
     * et chemin. Coin sortant contre un bord, rentrant contre un obstacle. Faux si le passage n'est pas possible : on
     * reste arrêté au bord, comme en C0.
     */
    private static boolean preparerCoin(LocalPlayer p, Etat s, Limite lim, int sens) {
        MurFace a = s.face;
        // d : le sens de marche, sur l'axe horizontal de la paroi
        MurFace d = a.nx != 0 ? MurFace.deNormale(0, sens) : MurFace.deNormale(sens, 0);
        if (d == null) return false;
        Level level = p.level();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        double[] q = new double[2];
        MurFace b;
        if (lim == Limite.BORD) {
            // coin sortant : la face B est celle du bloc d'angle tournée vers le sens de marche (règle du serveur)
            b = d;
            MurTransitions.Arete arete = MurTransitions.coinSortant(LECTEUR, x, y, z, a, b);
            if (arete == null) return false;
            double[] depart = MurTransitions.departSortant(arete, a, b);
            if (Math.abs(depart[0] - x) > DEPART_ECART || Math.abs(depart[1] - z) > DEPART_ECART) return false;
            nbPas = MurTransitions.ticksSortant(MurEntrees.course ? pasCourse : pasMarche);
            for (int i = 0; i < nbPas; i++) {
                MurTransitions.pointSortant(arete, a, b, (i + 1) / (double) nbPas, q);
                CHEMIN[i][0] = q[0];
                CHEMIN[i][1] = y;
                CHEMIN[i][2] = q[1];
            }
            // le cube libre aux quarts de l'arc
            for (int i = 1; i <= 3; i++) {
                MurTransitions.pointSortant(arete, a, b, i / 4.0, q);
                if (!cubeLibre(level, p, q[0], y, q[1])) return false;
            }
        } else {
            // coin rentrant : la face B du mur qui barre la marche regarde vers nous
            b = MurFace.deNormale(-d.nx, -d.nz);
            double planB = MurTransitions.surfaceDerriere(LECTEUR, x, y + MurTransitions.HAUTEUR_CUBE, z, b, DEMI + TOLERANCE);
            if (Double.isNaN(planB)) return false;
            MurTransitions.departRentrant(s.plan, a, planB, b, q);
            if (Math.abs(q[0] - x) > DEPART_ECART || Math.abs(q[1] - z) > DEPART_ECART) return false;
            MurTransitions.arriveeRentrant(s.plan, a, planB, b, q);
            nbPas = MurTransitions.RENTRANT;
            for (int i = 0; i < nbPas; i++) {
                double t = (i + 1) / (double) nbPas;
                CHEMIN[i][0] = x + (q[0] - x) * t;
                CHEMIN[i][1] = y;
                CHEMIN[i][2] = z + (q[1] - z) * t;
            }
            double[] milieu = CHEMIN[nbPas / 2 - 1];
            if (!cubeLibre(level, p, milieu[0], y, milieu[2])) return false;
        }
        // l'arrivée : la boîte couchée libre sur B, et du mur plein de B sous tout le corps
        double[] fin = CHEMIN[nbPas - 1];
        double planB = b.surNormale(fin[0], fin[2]) - b.sens() * DISTANCE;
        int coucheB = (int) Math.round(b.sens() > 0 ? planB - 1 : planB);
        if (!cubeLibre(level, p, fin[0], y, fin[2])) return false;
        if (!level.noCollision(p, couchee(b, fin[0], y, fin[2], ARRIERE).deflate(1.0e-4))) return false;
        if (!paroiPleine(level, b, coucheB, b.surParoi(fin[0], fin[2]), y)) return false;
        faceVirage = b;
        planVirage = planB;
        coucheVirage = coucheB;
        return true;
    }

    /** Le cube du serveur (pose de nage, 0,6 de côté) tient-il en ce point ? */
    private static boolean cubeLibre(Level level, LocalPlayer p, double x, double y, double z) {
        return level.noCollision(p, p.getDimensions(Pose.SWIMMING).makeBoundingBox(x, y, z).deflate(1.0e-4));
    }

    /**
     * Le virage part : la face tenue devient celle d'arrivée, la boîte devient le cube, la caméra change de face (son
     * lissage fait tourner la vue avec le corps), le corps rendu tourne autour de l'arête. Le cap est conservé : la
     * direction voulue {@code (u, v)} se lit pareil sur la nouvelle face.
     */
    private static void virer(LocalPlayer p, Etat s) {
        MurFace b = faceVirage;
        lacetDepart = s.lacetCible;
        lacetTour = court(b.lacet - s.face.lacet);
        s.face = b;
        s.cube = true;
        faceDemandee = null;
        accord = false;
        limite = null;
        limiteSens = 0;
        pousseeLimite = 0;
        phase = Phase.VIRAGE;
        pas = 0;
        // la marche reprend à l'allure du virage, sans repartir de l'arrêt (le bord avait arrêté la vitesse)
        double allure = MurEntrees.course || elan ? pasCourse : pasMarche;
        vu = MurEntrees.u * allure;
        vv = MurEntrees.v * allure;
        MurCamera.changerFace(b);
        p.setPos(p.getX(), p.getY(), p.getZ());   // la boîte est refaite : le cube
    }

    /** Fin du virage : la paroi d'arrivée est tenue, la boîte couchée posée sur elle, la marche reprend. */
    private static void finirVirage(LocalPlayer p, Etat s) {
        plan = planVirage;
        couche = coucheVirage;
        s.plan = planVirage;
        s.cube = false;
        s.lacetCible = lacetDepart + lacetTour;
        phase = Phase.MARCHE;
        depuisControle = 0;
        p.setPos(p.getX(), p.getY(), p.getZ());   // la boîte est refaite : couchée sur la nouvelle face
    }

    /**
     * Sortie par le sommet (du mur au toit) : montée rognée par la fin du mur, rien au-dessus, un corps debout tient sur
     * tout le chemin et le toit le porte à l'arrivée. On monte de 0,6 puis on avance de 1,2 jusqu'à 0,3 derrière
     * l'arête, debout face au toit. Le {@code lache} part tout de suite (le serveur rend pose et gravité, et sa boîte
     * debout passe sur le même chemin) ; la caméra défait son roulis pendant que le corps se redresse.
     *
     * @return faux si la sortie n'est pas possible (auvent, toit trop bas) : on reste au bord
     */
    private static boolean sommet(LocalPlayer p, Etat s) {
        MurFace f = s.face;
        Level level = p.level();
        EntityDimensions debout = p.getDimensions(Pose.STANDING);
        double haut = p.getY() + HAUTEUR;
        double[] q = new double[2];
        int n = MurTransitions.SOMMET_MONTEE + MurTransitions.SOMMET_AVANCE;
        for (int i = 1; i <= n; i++) {
            MurTransitions.pasSommet(i, DISTANCE, haut, q);
            double c = s.plan + f.sens() * q[0];
            double x = f.nx != 0 ? c : p.getX(), z = f.nx != 0 ? p.getZ() : c;
            CHEMIN[i - 1][0] = x;
            CHEMIN[i - 1][1] = q[1];
            CHEMIN[i - 1][2] = z;
            if (i >= MurTransitions.SOMMET_MONTEE && !level.noCollision(p, debout.makeBoundingBox(x, q[1], z).deflate(1.0e-4))) return false;
        }
        double[] fin = CHEMIN[n - 1];
        if (level.noCollision(p, debout.makeBoundingBox(fin[0], fin[1] - 0.1, fin[2]).deflate(1.0e-4))) return false;
        nbPas = n;
        pas = 0;
        phase = Phase.SORTIE;
        sortie = Sortie.SOMMET;
        corpsVise = f.lacet;
        s.debout = corpsVise;
        s.cube = true;
        oublierLimite();
        MurCanal.lache(nbCorrections);
        lacheEnvoye = true;
        numeroLache = numero;
        MurCamera.lacher(Minecraft.getInstance());
        p.setPos(p.getX(), p.getY(), p.getZ());
        return true;
    }

    /* ================================================================ sorties */

    /**
     * Sortie voulue (Espace, touche de course de chakra, mur disparu) : trois ticks vers une place où un corps debout
     * tient, d'abord contre le mur 0,6 plus bas (l'inverse de l'accroche), puis sur place ; sans place, on lâche là où
     * l'on est et le jeu choisit la pose.
     */
    private static void sortir(LocalPlayer p) {
        MurFace f = moi.face;
        Level level = p.level();
        EntityDimensions debout = p.getDimensions(Pose.STANDING);
        cx = p.getX();
        cy = p.getY();
        cz = p.getZ();
        boolean trouve = false;
        for (int essai = 0; essai < 2 && !trouve; essai++) {
            // debout contre le mur, à la demi-largeur réelle du corps (taille du personnage comprise)
            double recul = DISTANCE - debout.width() / 2.0;
            double x = p.getX() - (essai == 0 ? f.nx * recul : 0), z = p.getZ() - (essai == 0 ? f.nz * recul : 0);
            for (double d : DESCENTES) {
                if (!level.noCollision(p, debout.makeBoundingBox(x, p.getY() + d, z).deflate(1.0e-4))) continue;
                cx = x;
                cy = p.getY() + d;
                cz = z;
                trouve = true;
                break;
            }
        }
        dx = (cx - p.getX()) / TICKS_SORTIE;
        dy = (cy - p.getY()) / TICKS_SORTIE;
        dz = (cz - p.getZ()) / TICKS_SORTIE;
        oublierLimite();
        phase = Phase.SORTIE;
        sortie = Sortie.VOULUE;
        pas = 0;
    }

    /**
     * Pied du mur (du mur au sol) : {@code P} garde sa distance de 0,9 au mur et descend sur le sol trouvé sous lui, le
     * corps se redresse en 4 à 6 ticks et finit dos au mur ; {@code lache} à la fin, comme en C0 (le serveur voit encore
     * le mur derrière). Sans sol où un corps debout tient : la sortie voulue.
     */
    private static void sortirParLeBas(LocalPlayer p) {
        MurFace f = moi.face;
        Level level = p.level();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        double sol = Double.NEGATIVE_INFINITY;
        AABB dessous = new AABB(x - DEMI, y - PIED_PROFONDEUR, z - DEMI, x + DEMI, y, z + DEMI);
        for (VoxelShape forme : level.getBlockCollisions(p, dessous)) {
            double h = forme.max(Direction.Axis.Y);
            if (h <= y + EPS && h > sol) sol = h;
        }
        if (sol == Double.NEGATIVE_INFINITY
            || !level.noCollision(p, p.getDimensions(Pose.STANDING).makeBoundingBox(x, sol, z).deflate(1.0e-4))) {
            sortir(p);
            return;
        }
        nbPas = Mth.clamp(4 + (int) Math.round(2.0 * (y - sol)), 4, 6);
        for (int i = 0; i < nbPas; i++) {
            CHEMIN[i][0] = x;
            CHEMIN[i][1] = y + (sol - y) * (i + 1) / nbPas;
            CHEMIN[i][2] = z;
        }
        oublierLimite();
        pas = 0;
        phase = Phase.SORTIE;
        sortie = Sortie.PIED;
        corpsVise = f.lacet + 180f;
        moi.debout = corpsVise;
        moi.cube = true;
        p.setPos(x, y, z);
    }

    /* ================================================================ bond depuis le mur (20/12) */

    /**
     * Direction d'un bond depuis la face {@code f} pour une visée {@code (x, y, z)} : la visée elle-même si elle part
     * assez vers l'air, sinon sa part dans le plan du mur ramenée pour que {@value #BOND_AIR} de la direction aille vers
     * l'air (regarder le mur ou le long du mur fait bondir en s'en écartant un peu) ; la hauteur bornée de
     * {@value #BOND_Y_MIN} à {@value #BOND_Y_MAX}. Unitaire.
     */
    static double[] directionBond(double x, double y, double z, MurFace f) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1.0e-6) {
            x = 0.0;
            y = 1.0;
            z = 0.0;
        } else {
            x /= l;
            y /= l;
            z /= l;
        }
        double dn = x * f.nx + z * f.nz;
        if (dn < BOND_AIR) {
            // la part de la visée dans le plan du mur (le haut quand on regarde le mur de face)
            double px = x - dn * f.nx, py = y, pz = z - dn * f.nz, lp = Math.sqrt(px * px + py * py + pz * pz);
            if (lp < 1.0e-6) {
                px = 0.0;
                py = 1.0;
                pz = 0.0;
                lp = 1.0;
            }
            double k = Math.sqrt(1.0 - BOND_AIR * BOND_AIR) / lp;
            x = px * k + BOND_AIR * f.nx;
            y = py * k;
            z = pz * k + BOND_AIR * f.nz;
        }
        if (y < BOND_Y_MIN || y > BOND_Y_MAX) {
            // la hauteur bornée, la direction horizontale gardée (elle part toujours vers l'air)
            double yb = Math.max(BOND_Y_MIN, Math.min(BOND_Y_MAX, y)), h = Math.sqrt(x * x + z * z);
            double k = h < 1.0e-9 ? 0.0 : Math.sqrt(1.0 - yb * yb) / h;
            if (k == 0.0) {
                x = f.nx * Math.sqrt(1.0 - yb * yb);
                z = f.nz * Math.sqrt(1.0 - yb * yb);
            } else {
                x *= k;
                z *= k;
            }
            y = yb;
        }
        return new double[] {x, y, z};
    }

    /**
     * Espace en marche, permis de bond en main : le corps se relève en l'air à sa place (un peu plus bas sous un
     * surplomb ; sans place, sortie ordinaire) et part vers la visée réelle à la vitesse du permis. {@code bond} part
     * vers le serveur avec la direction et les corrections ; la marche finit sans {@code lache} (le bond en tient lieu),
     * la caméra quitte la paroi en gardant la visée.
     *
     * <p>Avec les gestes (22/12), un mur à portée règle le vol ({@link MurParcours}).
     *
     * @param libre sans mur à portée, bondir quand même vers la visée
     * @return faux si rien n'est parti (aucun mur à portée, {@code libre} faux)
     */
    private static boolean bondir(Minecraft mc, LocalPlayer p, boolean libre) {
        MurFace f = moi.face;
        Vec3 regard = p.getLookAngle();
        Level level = p.level();
        EntityDimensions debout = p.getDimensions(Pose.STANDING);
        double x = p.getX(), y = p.getY(), z = p.getZ(), depart = Double.NaN;
        for (double b : DESCENTES_BOND) {
            if (level.noCollision(p, debout.makeBoundingBox(x, y + b, z).deflate(1.0e-4))) {
                depart = y + b;
                break;
            }
        }
        if (Double.isNaN(depart)) {
            if (libre) sortir(p);
            return libre;
        }
        MurParcours.Vol v = null;
        double u = 0.0, h = DECALAGE_REPOS;
        if (gestes) {
            if (MurEntrees.vers(mc, f, VOULU)) {
                double loin = MurEntrees.course || elan ? DECALAGE_COURSE : DECALAGE_MARCHE;
                u = VOULU[0] * loin;
                h = VOULU[1] * loin;
            }
            double vite = pasBond * (1.0 + ELAN_SERIE * Math.min(serie, ELAN_SERIE_MAX));
            v = MurParcours.chercher(level, p, f, x, depart, z, regard, u, h, vite);
            if (v == null && !libre) return false;
        }
        double[] d;
        if (v == null) d = directionBond(regard.x, regard.y, regard.z, f);
        else {
            double l = Math.sqrt(v.vx() * v.vx() + v.vy() * v.vy() + v.vz() * v.vz());
            d = new double[] {v.vx() / l, v.vy() / l, v.vz() / l};
        }
        MurCanal.bond(f, d, nbCorrections, ++numero);
        dernierBond = horloge;
        numeroBond = numero;
        lacheEnvoye = true;   // le bond porte les corrections : pas de lache en plus
        if (v != null) MurCamera.commencerParcours(mc, f, u, h);
        else {
            MurCamera.arreterParcours();
            MurCamera.lacherVers(mc, d[0], d[1], d[2]);
        }
        Etat s = moi;
        terminer("bond");
        redresser(p, s);
        if (depart != y) p.setPos(x, depart, z);
        p.setPose(Pose.STANDING);
        p.refreshDimensions();
        // le corps debout part face au vol (sinon il resterait tourné vers le mur qu'il quitte)
        if (d[0] * d[0] + d[2] * d[2] > 0.04) {
            float vers = (float) Math.toDegrees(Math.atan2(-d[0], d[2]));
            p.setYBodyRot(vers);
            p.yBodyRotO = vers;
        }
        if (gestes) relacheExigee = false;   // un bond manqué contre un mur s'y raccroche sans relâcher les touches
        vol = v;
        serie++;
        if (v != null) MurPas.cible(v);
        bondX = v == null ? d[0] * pasBond : v.vx();
        bondY = v == null ? d[1] * pasBond : v.vy();
        bondZ = v == null ? d[2] * pasBond : v.vz();
        p.setDeltaMovement(bondX, bondY, bondZ);
        phase = Phase.BOND;
        enBond = true;
        joueurBond = p;
        bondTicks = 0;
        return true;
    }

    /**
     * Un tick de vol du bond, à la place de {@code Player.travel} : déplacement par les collisions du jeu, puis gravité
     * et frottements du saut chargé, sans aucune poussée des touches. Un mur plein heurté : on s'y raccroche. Fin au sol,
     * dans l'eau, au coup reçu, sous une autre force (la vitesse n'est plus celle laissée au tick d'avant), ou après
     * {@value #BOND_TICKS_MAX} ticks : le jeu reprend.
     *
     * @return vrai si le tick a été joué ici
     */
    private static boolean bondEtape(LocalPlayer p) {
        if (p != joueurBond) {
            finirBond();
            return false;
        }
        if (p.isInWater() || p.isInLava() || p.isFallFlying() || p.getAbilities().flying || p.isPassenger() || p.onClimbable()
            || ChakraJump.INSTANCE.enVol() || (bondTicks > 0 && p.hurtTime > 0) || !p.isAlive()) {
            finirBond();
            return false;
        }
        Vec3 v = p.getDeltaMovement();
        double ex = v.x - bondX, ey = v.y - bondY, ez = v.z - bondZ;
        if (ex * ex + ey * ey + ez * ez > BOND_ECART * BOND_ECART) {
            finirBond();   // une autre force (souffle, coup, téléportation) : elle l'emporte
            return false;
        }
        v = new Vec3(bondX, bondY, bondZ);   // les arrondis du jeu n'entrent pas dans le vol
        p.move(MoverType.SELF, v);
        Vec3 apres = p.getDeltaMovement();   // composantes heurtées déjà mises à zéro par le jeu
        bondTicks++;
        MurParcours.Vol but = vol;
        if (but != null && bondTicks >= but.ticks()) {
            // l'arrivée réglée : le corps est collé au mur prévu (les arrondis sont rattrapés)
            vol = null;
            if (p.distanceToSqr(but.x(), but.y(), but.z()) < 0.04) {
                p.setPos(but.x(), but.y(), but.z());
                if (poserAu(p, but.face(), v)) return true;
            }
        }
        if (p.horizontalCollision && raccrocher(p, v, apres)) return true;
        if (p.onGround() && v.y <= 0) {
            finirBond();
            p.setDeltaMovement(apres.x, apres.y, apres.z);
            return true;
        }
        double wx = apres.x * TRAINEE_H, wy = (apres.y - GRAVITE) * TRAINEE_V, wz = apres.z * TRAINEE_H;
        p.setDeltaMovement(wx, wy, wz);
        bondX = wx;
        bondY = wy;
        bondZ = wz;
        if (bondTicks >= BOND_TICKS_MAX) finirBond();
        return true;
    }

    /**
     * Le vol vient de heurter un mur à l'horizontale : si c'est un mur plein où le corps couché tient, on s'y
     * raccroche aussitôt (la face : celle dont la collision a arrêté l'avance), sans poussée ni course exigée, et la
     * bascule part comme une accroche ordinaire.
     */
    private static boolean raccrocher(LocalPlayer p, Vec3 v, Vec3 apres) {
        if (!permis || !MurCanal.disponible()) return false;
        boolean arretX = Math.abs(v.x) > 1.0e-4 && Math.abs(apres.x) < 1.0e-7;
        boolean arretZ = Math.abs(v.z) > 1.0e-4 && Math.abs(apres.z) < 1.0e-7;
        if (!arretX && !arretZ) return false;
        boolean surX = arretX && (!arretZ || Math.abs(v.x) >= Math.abs(v.z));
        MurFace f = surX ? MurFace.deNormale(v.x > 0 ? -1 : 1, 0) : MurFace.deNormale(0, v.z > 0 ? -1 : 1);
        return f != null && poserAu(p, f, v);
    }

    /** Le corps en vol se pose sur la face {@code f}, avec l'élan {@code v} qu'il a le long d'elle. */
    private static boolean poserAu(LocalPlayer p, MurFace f, Vec3 v) {
        if (!permis || !MurCanal.disponible() || !libre(p) || !accrochePossible(p.level(), p, f)) return false;
        Minecraft mc = Minecraft.getInstance();
        boolean droite = MurCamera.parcours();
        finirBond(droite);
        repriseU = repriseV = 0.0;
        if (gestes) {
            double lu = v.x * f.tx + v.z * f.tz, lv = v.y, l = Math.sqrt(lu * lu + lv * lv);
            double k = l > pasCourse ? pasCourse / l : 1.0;
            repriseU = lu * k;
            repriseV = lv * k;
        }
        face = f;
        MurCanal.accroche(f, ++numero, true);
        numeroAccroche = numero;
        p.setDeltaMovement(Vec3.ZERO);
        commencer(mc, p, true);
        return true;
    }

    /** Fin du vol d'un bond : la physique du jeu reprend (la caméra finit seule son retour). */
    private static void finirBond() { finirBond(false); }

    /** @param suite le vol finit sur un mur : la série et la vue droite continuent */
    private static void finirBond(boolean suite) {
        vol = null;
        if (!suite) MurCamera.arreterParcours();
        if (phase == Phase.BOND) phase = Phase.REPOS;
        enBond = false;
        joueurBond = null;
        bondTicks = 0;
    }

    /** Fin d'une sortie (voulue, sommet ou pied) : le corps est debout, la physique du jeu reprend. */
    private static void finir(LocalPlayer p) {
        Etat s = moi;
        // sommet ou pied : le corps du jeu part de la pose de la dernière image animée, puis rejoint le regard comme au sol
        if (sortie != Sortie.VOULUE) {
            p.yBodyRot = corpsVise;
            p.yBodyRotO = corpsVise;
        }
        terminer(sortie == Sortie.SOMMET ? "sommet" : sortie == Sortie.PIED ? "pied du mur" : "lâché");
        ETATS.remove(s.id);
        actif = !ETATS.isEmpty();
        p.refreshDimensions();
    }

    /**
     * Lâcher immédiat (le serveur lâche, permis retiré, mort, eau, autre déplacement…) : {@code P} ne bouge pas, la boîte
     * redevient celle du jeu tout de suite, le corps rendu se redresse en trois ticks.
     */
    private static void liberer(LocalPlayer p, String raison) {
        Etat s = moi;
        terminer(raison);
        redresser(p, s);
    }

    /** Après la fin d'une marche hors des sorties animées : la boîte du jeu tout de suite, le corps rendu se redresse en trois ticks. */
    private static void redresser(LocalPlayer p, Etat s) {
        if (s == null) return;
        if (p == null || s.entite != p) ETATS.remove(s.id);
        else {
            s.local = false;
            s.couche = false;
            s.monte = false;
            s.cube = false;
            s.debout = Float.NaN;
            // le lacet rendu se cumule d'un coin à l'autre : la face est rejointe par le plus court chemin, sans tour parasite
            s.lacetCible = s.lacet + court(s.face.lacet - s.lacet);
        }
        actif = !ETATS.isEmpty();
        if (p != null) p.refreshDimensions();
    }

    /**
     * Fin d'une marche, quelle qu'en soit la raison : le serveur reçoit le compte des corrections (sauf si le
     * {@code lache} est déjà parti, au sommet), le journal la note ; le marcheur ne la lit au tchat que sous le permis
     * forcé du staff (diagnostic, {@code /murtest on}).
     */
    private static void terminer(String raison) {
        if (!lacheEnvoye) MurCanal.lache(nbCorrections);
        numeroLache = numero;
        lacheEnvoye = false;
        String bilan = String.format(java.util.Locale.ROOT, "Mur : %.1f s, %d correction%s de position (%s)",
            duree / 20.0, nbCorrections, nbCorrections > 1 ? "s" : "", raison);
        LOG.info(bilan);
        derniereLigne = diagnostic ? bilan : null;
        Minecraft mc = Minecraft.getInstance();
        if (diagnostic && mc.player != null) mc.gui.hud.getChat().addClientSystemMessage(Component.literal(bilan));
        moi = null;
        joueur = null;
        phase = Phase.REPOS;
        sortie = Sortie.VOULUE;
        corpsPris = false;
        relacheExigee = true;
        poussee = 0;
        sautTick = -1;
        sautEcart = 0.0;
        oublierLimite();
        MurCamera.lacher(mc);
        if (!"bond".equals(raison)) MurCamera.arreterParcours();
    }

    /** Déconnexion : tout tombe, rien n'est envoyé. */
    private static void oublier() {
        ETATS.clear();
        actif = false;
        corpsPris = false;
        permis = false;
        phase = Phase.REPOS;
        sortie = Sortie.VOULUE;
        moi = null;
        joueur = null;
        monde = null;
        face = null;
        poussee = 0;
        relacheExigee = false;
        nbCorrections = 0;
        numero = 0;
        numeroLache = 0;
        lacheEnvoye = false;
        courseExigee = false;
        diagnostic = false;
        pasMarche = PAS_MARCHE;
        pasCourse = PAS_COURSE;
        pasBond = 0.0;
        gestes = false;
        serie = 0;
        appuiAttente = false;
        espaceTenue = 0;
        dernierBond = Integer.MIN_VALUE / 2;
        numeroAccroche = 0;
        confirme = false;
        vu = vv = 0.0;
        elan = false;
        finirBond();
        oublierLimite();
        MurPas.vider();
        MurCamera.oublier(Minecraft.getInstance());
    }

    /* ================================================================ entités */

    /**
     * Une fois par tick, seulement s'il existe un état : rattache chaque état à son entité (il a pu arriver avant elle, la
     * boîte est alors refaite), tient l'avancement de la bascule et le cap des autres joueurs, fait tourner le lacet rendu
     * de la paroi vers sa cible (virage de coin, au plus {@value #LACET_PAS}° par tick), annule la nage du jeu (la pose de
     * nage ne doit ni coucher le corps ni sortir les bras), oublie l'état d'une entité disparue (tout de suite si elle
     * avait été vue, après dix secondes s'il était arrivé avant elle).
     */
    private static void entites(ClientLevel level) {
        ObjectIterator<Etat> it = ETATS.values().iterator();
        while (it.hasNext()) {
            Etat s = it.next();
            s.lacetAvant = s.lacet;
            s.lacet += Mth.clamp(s.lacetCible - s.lacet, -LACET_PAS, LACET_PAS);
            Entity e = level.getEntity(s.id);
            if (e == null) {
                // entité déjà vue puis sortie du suivi : son « - » ne nous parviendrait plus, l'état tombe tout de suite
                // (le serveur le renvoie à qui la revoit au mur) ; le délai ne sert qu'à l'état arrivé avant son entité
                boolean vue = s.entite != null;
                s.entite = null;
                if (!s.local && (vue || ++s.absent > TICKS_ABSENCE)) it.remove();
                continue;
            }
            s.absent = 0;
            if (e != s.entite) {
                s.entite = e;
                s.x = e.getX();
                s.y = e.getY();
                s.z = e.getZ();
                e.refreshDimensions();
            }
            if (e instanceof LivingEntity vivant) {
                LivingEntityMurAccessor nage = (LivingEntityMurAccessor) vivant;
                nage.reborn$nage(0f);
                nage.reborn$nageAvant(0f);
            }
            if (!s.local) {
                s.kAvant = s.k;
                s.k = s.monte ? Math.min(1f, s.k + 1f / TICKS_ACCROCHE) : Math.max(0f, s.k - 1f / TICKS_SORTIE);
                s.capAvant = s.cap;
                // virage d'un voisin fini : la boîte couchée se pose sur sa nouvelle face
                boolean vire = Math.abs(s.lacetCible - s.lacet) > 1.0e-3f;
                if (s.cube && !vire) {
                    s.cube = false;
                    e.refreshDimensions();
                }
                double du = (e.getX() - s.x) * s.face.tx + (e.getZ() - s.z) * s.face.tz, dv = e.getY() - s.y;
                if (s.couche && !vire && du * du + dv * dv > 4.0e-4) s.cap = tourner(s.cap, (float) Math.atan2(-du, dv), 0.4f);
                else if (s.couche && !vire && s.k >= 1f) {
                    // à l'arrêt, le corps d'un voisin suit son regard (reçu du serveur) comme le nôtre suit la caméra
                    float lacet = e.getYHeadRot() * Mth.DEG_TO_RAD, tangage = e.getXRot() * Mth.DEG_TO_RAD;
                    double c = Mth.cos(tangage);
                    double lu = (-Mth.sin(lacet) * c) * s.face.tx + (Mth.cos(lacet) * c) * s.face.tz, lv = -Mth.sin(tangage);
                    if (lu * lu + lv * lv > 0.01) s.cap = suivreRegard(s.cap, (float) Math.atan2(-lu, lv));
                }
                if (!s.monte && s.k <= 0f) {
                    it.remove();
                    continue;
                }
            }
            MurPas.suivre(level, s, e);
            s.x = e.getX();
            s.y = e.getY();
            s.z = e.getZ();
        }
        actif = !ETATS.isEmpty();
    }
}
