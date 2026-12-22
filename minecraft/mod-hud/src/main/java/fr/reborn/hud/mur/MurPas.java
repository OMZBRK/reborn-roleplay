package fr.reborn.hud.mur;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.reborn.hud.runtime.VitalsMode;
import fr.reborn.hud.ui.DaKit;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Pas sur la paroi</b> (lot 5, étape C1b, cahier §3, maquette m4b-02) : à chaque pas d'un marcheur, un petit cercle
 * fin posé sur la paroi sous le pied, et le son de pas du bloc du mur. <b>Sans réseau</b> : chaque client le pose pour
 * tous les marcheurs dont il connaît l'état ({@link MurClient}, qui l'appelle une fois par tick et par marcheur), comme
 * les pas de la marche sur l'eau ; tout le monde voit et entend les mêmes pas.
 *
 * <ul>
 *   <li><b>Pas</b> : d'après le chemin fait en 3D sur la paroi (monter ne bouge ni x ni z), un pas tous les
 *       {@code 0,55 + 0,17 v} blocs (bornés de 0,75 à 1,75 ; v la vitesse lissée en blocs/s, la règle de l'eau),
 *       pied gauche et pied droit en alternance, de part et d'autre de l'axe du corps. Rien pendant un virage de coin,
 *       une bascule ou une sortie animée.</li>
 *   <li><b>Cercle</b> : anneau pixel art de {@value #TEXELS} texels (1/16 de bloc), bleu de la course
 *       ({@link #BLEU}), vermillon ({@link #VERMILLON}) pour le marcheur local quand son chakra est sous 5 % (les autres
 *       restent bleus : on ne connaît pas leur réserve) ; il s'étale à peine et s'efface en {@value #VIE_MS} ms. Un quad
 *       par cercle, un seul lot, aucune allocation par image (tampon circulaire préalloué, émetteur sans capture).</li>
 *   <li><b>Son</b> : le son de pas du bloc du mur sous le pied (au plus deux blocs lus par pas), au volume d'un
 *       pas du jeu ; à l'accroche, le même un peu plus fort. Aucun fichier son neuf.</li>
 *   <li><b>Portée</b> : depuis la caméra, aucun cercle au-delà de 56 blocs, aucun son au-delà de 16.</li>
 * </ul>
 */
public final class MurPas {

    private static final Identifier TEX = DaKit.tex("mur", "pas");
    /** Côté de l'anneau en texels de 1/16 de bloc. */
    private static final int TEXELS = 9;
    private static final float DEMI = TEXELS / 32f;
    /** Bleu de la course de chakra (celui des maquettes), vermillon du chakra bas. */
    public static final int BLEU = 0x62D0FF, VERMILLON = 0xE0563C;
    /** Durée de vie d'un cercle, et son fondu d'entrée. */
    static final long VIE_MS = 600L, ENTREE_MS = 60L;
    /** Étalement du cercle : échelle à la pose, puis en fin de vie. */
    private static final float ECHELLE_DEBUT = 0.85f, ECHELLE_FIN = 1.15f;
    /** Pied gauche et pied droit : décalage le long de la droite du corps (blocs). */
    private static final double ECART_PIEDS = 0.12;
    /** Hauteur des semelles au-dessus de {@code P}, corps couché (le centre du corps rendu, {@link MurRendu}). */
    private static final double SEMELLES = 0.3;
    /** Écart du cercle à la surface de la paroi, vers l'air (pas de scintillement contre le bloc). */
    private static final double DECOLLE = 0.015;
    /** Lectures du mur sous le pied, vers {@code −n} depuis {@code P} : debout contre le mur (0,3), puis couché (0,9). */
    private static final double[] SONDES = {0.35, 0.95};
    /** Sous cette vitesse lissée (blocs/s), le marcheur est arrêté : plus de pas. */
    private static final double ARRET = 0.6;
    /** Volumes : un pas du jeu, un pas de course, l'accroche. */
    private static final float SON_PAS = 0.15f, SON_COURSE = 0.2f, SON_ACCROCHE = 0.35f;
    /** Au-delà de cette allure (blocs/s), le pas est un pas de course. */
    private static final double ALLURE_COURSE = 4.5;
    /** Part de chakra sous laquelle le cercle du marcheur local passe au vermillon. */
    private static final float CHAKRA_BAS = 0.05f;
    /** Portées depuis la caméra (blocs) : le cercle, comme les ondes de l'eau ; le son, celle d'un son de volume 1 au plus. */
    private static final double PORTEE = 56.0, PORTEE_SON = 16.0;

    /** Cercles en cours : tableaux parallèles préalloués (tampon circulaire). Centre, axe tangent (x, z), naissance, couleur. */
    private static final int CAPACITE = 32;
    private static final float[] CX = new float[CAPACITE], CY = new float[CAPACITE], CZ = new float[CAPACITE];
    private static final float[] TX = new float[CAPACITE], TZ = new float[CAPACITE], NX = new float[CAPACITE], NZ = new float[CAPACITE];
    private static final long[] NE = new long[CAPACITE];
    private static final int[] RGB = new int[CAPACITE];
    private static int suivant;
    /** Fin de vie du cercle le plus récent (0 : aucun) : passée, rien n'est soumis au rendu. */
    private static long fin;
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    /** Résultat de {@link #paroi} : coordonnée de la surface sur l'axe de la normale, et l'état du bloc. */
    private static double surface;
    private static BlockState bloc;

    /* ---- banc (audit/MurSpike) */
    /** Pas posés depuis le lancement (cercles, accroches comprises), sons joués. */
    public static int debugPas, debugSons;
    /** Lots soumis au rendu depuis le lancement : aucun tant que personne n'a marché sur un mur. */
    public static int debugLots;
    /** Couleur du dernier cercle posé (RVB). */
    public static int debugCouleur;
    /** Centre du dernier cercle posé (x, z), et le bloc du dernier son joué. */
    public static float debugX, debugZ;
    public static BlockState debugBloc;
    /** Chakra bas imposé au marcheur local (null : la vraie réserve). */
    public static volatile Boolean debugChakraBas;

    /* ---- image en cours (émetteur sans capture) */
    private static long maintenant;
    private static double camX, camY, camZ;

    private MurPas() {}

    static void init() {
        LevelRenderEvents.COLLECT_SUBMITS.register(MurPas::collecter);
    }

    /** Déconnexion : plus aucun cercle. */
    static void vider() {
        fin = 0L;
        for (int i = 0; i < CAPACITE; i++) NE[i] = Long.MIN_VALUE;
    }

    /** Nombre de cercles encore visibles (banc). */
    public static int visibles() {
        long t = Util.getMillis();
        int n = 0;
        for (int i = 0; i < CAPACITE; i++) if (NE[i] != Long.MIN_VALUE && t - NE[i] < VIE_MS) n++;
        return n;
    }

    /* ================================================================ pas */

    /**
     * Un tick d'un marcheur ({@link MurClient#entites}, avant que sa position d'avant ne soit remplacée) : chemin fait en
     * 3D, vitesse lissée, et un pas quand le chemin d'un pas est fait.
     */
    static void suivre(ClientLevel level, MurClient.Etat s, Entity e) {
        double dx = e.getX() - s.x, dy = e.getY() - s.y, dz = e.getZ() - s.z;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > 3.0) d = 0.0;   // téléporté, ou position d'avant pas encore connue
        s.vitesse = s.vitesse * 0.55 + d * 20.0 * 0.45;
        boolean posee = s.couche && !s.cube && !(s.local && MurClient.enSaut()) && s.face != null && s.k >= 1f;
        if (!posee || s.vitesse < ARRET) {
            // à l'arrêt, le prochain pas tombe à mi-chemin d'un pas : on n'attend pas un pas entier pour l'entendre
            s.chemin = longueur(Math.max(s.vitesse, 3.2)) * 0.5;
            return;
        }
        s.chemin += d;
        double l = longueur(s.vitesse);
        if (s.chemin < l) return;
        s.chemin -= l;
        s.pied = !s.pied;
        pas(level, s, e.getX(), e.getY(), e.getZ(), s.pied ? 1 : -1,
            s.vitesse > ALLURE_COURSE ? SON_COURSE : SON_PAS, 1f);
    }

    /** Longueur d'un pas à cette vitesse (blocs/s), comme sur l'eau. */
    private static double longueur(double v) {
        return Mth.clamp(0.55 + 0.17 * v, 0.75, 1.75);
    }

    /** L'accroche (joueur local à la confirmation, autre joueur à son premier état) : le pied se pose, un peu plus fort. */
    static void accroche(ClientLevel level, MurClient.Etat s, double x, double y, double z) {
        accroche(level, s, x, y, z, 1f);
    }

    /** @param ton hauteur du son : il monte un peu à chaque maillon d'une série de bonds */
    static void accroche(ClientLevel level, MurClient.Etat s, double x, double y, double z, float ton) {
        if (level == null || s.face == null) return;
        s.chemin = longueur(3.2) * 0.5;
        pas(level, s, x, y, z, 0, SON_ACCROCHE, ton);
    }

    /**
     * Un pas en {@code P = (x, y, z)} : le pied {@code cote} (+1 droit, −1 gauche, 0 au milieu) sur la paroi, son cercle
     * et le son du bloc du mur sous lui. Sans mur sous le pied (bord, coin), ni cercle ni son ; loin de la caméra non plus
     * ({@link #PORTEE}, {@link #PORTEE_SON}), mais le chemin du marcheur reste suivi.
     */
    private static void pas(ClientLevel level, MurClient.Etat s, double x, double y, double z, int cote, float volume, float ton) {
        MurFace f = s.face;
        // droite du corps sur la paroi : cos(cap) t + sin(cap) haut (MurRendu)
        double cc = Math.cos(s.cap), sc = Math.sin(s.cap);
        double u = cote * ECART_PIEDS * cc, h = SEMELLES + cote * ECART_PIEDS * sc;
        double px = x + f.tx * u, py = y + h, pz = z + f.tz * u;
        double d2 = Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(px, py, pz);
        if (d2 > PORTEE * PORTEE || !paroi(level, f, px, py, pz)) return;
        double c = surface + f.sens() * DECOLLE;
        float cx = (float) (f.nx != 0 ? c : px), cz = (float) (f.nx != 0 ? pz : c);
        cercle(cx, (float) py, cz, f, couleur(s));
        if (d2 > PORTEE_SON * PORTEE_SON) return;   // hors de portée, le moteur de son prendrait quand même un canal
        SoundType son = bloc.getSoundType();
        float var = 0.9f + level.getRandom().nextFloat() * 0.2f;
        level.playLocalSound(cx, py, cz, son.getStepSound(), SoundSource.PLAYERS, son.getVolume() * volume * var,
            son.getPitch() * ton * (0.95f + level.getRandom().nextFloat() * 0.1f), false);
        debugSons++;
        debugBloc = bloc;
    }

    /**
     * Le bloc du mur sous le pied, lu vers {@code −n} depuis le pied ({@link #SONDES}) : pose {@link #surface} (sa face
     * tournée vers {@code n}) et {@link #bloc}. Seule une face pleine est une paroi, comme à l'accroche : un tapis
     * ou une dalle devant le mur n'en est pas une. Faux s'il n'y a pas de face pleine sous le pied.
     */
    private static boolean paroi(ClientLevel level, MurFace f, double x, double y, double z) {
        int by = Mth.floor(y);
        for (double d : SONDES) {
            double c = f.surNormale(x, z) - f.sens() * d;
            int b = Mth.floor(c);
            int bx = f.nx != 0 ? b : Mth.floor(x), bz = f.nx != 0 ? Mth.floor(z) : b;
            POS.set(bx, by, bz);
            BlockState etat = level.getBlockState(POS);
            if (etat.isAir() || !MurClient.plein(level, f, b, Mth.floor(f.surParoi(x, z)), by)) continue;
            bloc = etat;
            surface = f.sens() > 0 ? b + 1 : b;
            return true;
        }
        return false;
    }

    /** Mur à mur : le cercle posé au point d'arrivée dès le départ du bond ; il s'éteint quand le corps y est. */
    static void cible(MurParcours.Vol v) {
        MurFace f = v.face();
        double demi = Minecraft.getInstance().player.getBbWidth() / 2.0 - DECOLLE;
        cercle((float) (v.x() - f.nx * demi), (float) (v.y() + MurClient.ELAN + SEMELLES), (float) (v.z() - f.nz * demi), f, BLEU);
    }

    /** Bleu ; vermillon pour le marcheur local sous 5 % de chakra (la réserve des autres n'est pas connue). */
    private static int couleur(MurClient.Etat s) {
        if (!s.local) return BLEU;
        Boolean d = debugChakraBas;
        boolean bas;
        if (d != null) bas = d;
        else {
            float part = VitalsMode.chakraPart();
            bas = part >= 0f && part < CHAKRA_BAS;
        }
        return bas ? VERMILLON : BLEU;
    }

    private static void cercle(float x, float y, float z, MurFace f, int rgb) {
        int i = suivant;
        suivant = (suivant + 1) % CAPACITE;
        CX[i] = x;
        CY[i] = y;
        CZ[i] = z;
        TX[i] = f.tx;
        TZ[i] = f.tz;
        NX[i] = f.nx;
        NZ[i] = f.nz;
        RGB[i] = rgb;
        NE[i] = Util.getMillis();
        fin = NE[i] + VIE_MS;
        debugPas++;
        debugCouleur = rgb;
        debugX = x;
        debugZ = z;
    }

    /* ================================================================ rendu */

    private static final SubmitNodeCollector.CustomGeometryRenderer GEO = MurPas::emettre;

    private static void collecter(LevelRenderContext ctx) {
        long t = Util.getMillis();
        // un effet du monde, pas du HUD : il reste visible HUD masqué (F1, mode photo), comme les ondes de l'eau
        if (t >= fin || Minecraft.getInstance().level == null) return;
        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        if (cam == null) return;
        maintenant = t;
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        debugLots++;
        ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(TEX), GEO);
    }

    private static void emettre(PoseStack.Pose pose, VertexConsumer vc) {
        for (int i = 0; i < CAPACITE; i++) {
            long age = maintenant - NE[i];
            if (NE[i] == Long.MIN_VALUE || age < 0L || age >= VIE_MS) continue;
            float k = age / (float) VIE_MS;
            float a = Math.min(1f, age / (float) ENTREE_MS) * (1f - k * k);
            if (a <= 0.01f) continue;
            float h = DEMI * (ECHELLE_DEBUT + (ECHELLE_FIN - ECHELLE_DEBUT) * k);
            int c = (Math.round(a * 255f) & 0xFF) << 24 | RGB[i];
            float x = (float) (CX[i] - camX), y = (float) (CY[i] - camY), z = (float) (CZ[i] - camZ);
            float tx = TX[i] * h, tz = TZ[i] * h;
            sommet(pose, vc, x - tx, y - h, z - tz, 0f, 1f, c, i);
            sommet(pose, vc, x + tx, y - h, z + tz, 1f, 1f, c, i);
            sommet(pose, vc, x + tx, y + h, z + tz, 1f, 0f, c, i);
            sommet(pose, vc, x - tx, y + h, z - tz, 0f, 0f, c, i);
        }
    }

    private static void sommet(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float u, float v, int argb, int i) {
        vc.addVertex(pose, x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, NX[i], 0f, NZ[i]);
    }
}
