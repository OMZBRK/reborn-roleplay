package fr.reborn.hud.corde;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * <b>Corde de ligotage dessinée par le mod</b> (version 4 du 27/11) : une vraie corde posée sur le modèle du joueur,
 * habillée de la bande {@code textures/entity/corde/corde.png} (script
 * {@code Maquettes/gameplan/20_stele_corde/v4/corde_v4_texture.py}).
 *
 * <p>Chaque brin est un <b>prisme à huit faces</b> (section 1,5 x 1 px, coins cassés de 0,25 px) qui suit un chemin :
 * les segments se raccordent en <b>onglet</b>, un tour fermé n'a donc aucune face de bout, et seuls les bouts libres
 * reçoivent une section coupée (octogone). La bande de texture fait le tour de la section (v) et suit la corde (u), à
 * 4 texels par pixel : les torons, en diagonale, continuent d'une face à l'autre comme une hélice, dans le sens de
 * chaque segment, sans étirement.
 *
 * <p>À chaque image, la couche relit les membres <b>déjà posés</b> ({@code setupAnim} et la pose de {@link CordePose}
 * sont passés avant les couches) :
 * <ul>
 *   <li>chaque tour du torse est l'<b>enveloppe convexe</b> du torse et des deux bras coupés à la même hauteur, décalée
 *       de la peau avec des coins arrondis (un sommet de plus tous les 45 degrés) : une bande continue autour du corps et
 *       des bras, à 0,22 px de la peau (la couche extérieure du skin, gonflée de 0,25, passe dessous) ;</li>
 *   <li>bretelles devant, croix dans le dos qui descend sur le second tour ;</li>
 *   <li>deux tours serrés autour des <b>deux poignets</b>, dans le plan perpendiculaire à l'axe moyen des avant-bras, et
 *       sur eux le <b>noeud</b> : deux boucles qui se croisent, un tour qui les serre, deux bouts qui pendent (repoussés
 *       par les jambes quand elles passent derrière) ;</li>
 *   <li>en {@link CordeLigotes#COMPLET}, deux tours aux genoux et deux aux chevilles autour des deux jambes, aux coins
 *       cassés, reliés devant par un brin.</li>
 * </ul>
 *
 * <p>Rien n'est fait pour un avatar qui n'est pas dans {@link CordeLigotes} (un entier lu si la liste est vide, et
 * aucune réserve créée tant que personne n'a été ligoté). Aucune allocation par image : tableaux de travail fixes (fil
 * de rendu seul) et réserve tournante de {@value #RESERVE} géométries, chacune remplie puis dessinée dans la même image.
 */
public final class CordeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("reborn-hud", "textures/entity/corde/corde.png");
    private static RenderType rendu;

    /** Gabarit de la texture (texels) : 128 x 32, 4 texels par pixel du jeu, torons de période 6. */
    private static final float TW = 128f, TH = 32f, K = 4f, P = 6f;
    /** Rangs de la bande (v) à chaque coin de la section, dans l'ordre du tour : 8 faces, 20 rangs. */
    private static final float[] V_COIN = {0f, 2f, 4f, 6f, 10f, 12f, 14f, 16f, 20f};

    /* --- mesures (pixels du jeu) */
    /** Section d'un tour : demi-hauteur, demi-épaisseur, coin cassé. */
    private static final float HW = 0.75f, HD = 0.5f, CH = 0.25f;
    /** Section plus mince : bretelles, croix, brin des jambes. */
    private static final float HW2 = 0.65f, HD2 = 0.42f, CH2 = 0.2f;
    /** Section du noeud et des bouts qui pendent. */
    private static final float HWN = 0.5f, HDN = 0.45f, CHN = 0.17f;
    /** Écart entre la peau et la face intérieure de la corde (≤ 0,25 : la couche extérieure du skin passe dessous). */
    private static final float JEU = 0.22f;
    /** Tours du torse, depuis le haut des épaules : sous les aisselles ; au-dessus des coudes, près du corps. */
    private static final float Y_TOUR_1 = 3.5f, Y_TOUR_2 = 6.6f;
    /** Poignets : hauteur le long du bras (de -2 à 10), écart des deux tours. */
    private static final float LY_POIGNET = 6.9f, ECART_POIGNET = 0.72f;
    /** Tours des jambes, en repère du modèle (haut des cuisses à 12), et écart des deux tours de chaque lien. */
    private static final float Y_GENOU = 12f + 4.6f, Y_CHEVILLE = 12f + 10.1f, ECART_JAMBES = 0.74f;
    /** Longueur des bouts qui pendent sous le noeud. */
    private static final float BOUT = 10.5f;

    /* --- réserve de géométries */
    private static final int RESERVE = 32;
    private static final int MAX_PTS = 640, PV = 11, MAX_CH = 48;
    private static final int FERME = 1, BOUT_DEBUT = 2, BOUT_FIN = 4;
    private static Geometrie[] geo;
    private static int suivante;

    public CordeLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        if (CordeLigotes.n == 0) return;
        byte v = CordeLigotes.variante(state.id);
        if (v == CordeLigotes.AUCUNE || state.isInvisible || state.isSpectator) return;
        boolean fin = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
        if (geo == null) {                                       // une fois, au premier ligoté dessiné
            geo = new Geometrie[RESERVE];
            for (int i = 0; i < RESERVE; i++) geo[i] = new Geometrie();
        }
        Geometrie g = geo[suivante];
        suivante = (suivante + 1) % RESERVE;
        g.light = light;
        construire(g, getParentModel(), fin, v == CordeLigotes.COMPLET);
        if (g.nch == 0) return;
        if (rendu == null) rendu = RenderTypes.entityCutout(TEXTURE);
        poseStack.pushPose();
        poseStack.scale(1f / 16f, 1f / 16f, 1f / 16f);
        collector.submitCustomGeometry(poseStack, rendu, g);
        poseStack.popPose();
    }

    /* ================================================================ construction (fil de rendu) */

    /** Géométrie en cours de remplissage. */
    private static Geometrie G;
    /** Repère courant : position et rotation (3 x 3, par lignes) qui ramènent ses coordonnées au repère du modèle. */
    private static final float[] FP = new float[3], FR = new float[9];
    /** Membre coupé : position et rotation. */
    private static final float[] MP = new float[3], MR = new float[9];
    /** Points coupés (x, z dans le repère courant), enveloppe. */
    private static final float[] PX = new float[16], PZ = new float[16];
    private static int np;
    private static final int[] ORD = new int[16], ENV = new int[34];
    private static final float[] HX = new float[18], HZ = new float[18];
    private static int hn;
    /** Chemin de travail (repère courant) : tour décalé, boucle, brin. */
    private static final float[] AX = new float[72], AY = new float[72], AZ = new float[72];
    private static int an;
    /** Second tour du torse (repère du torse), gardé pour poser le bas de la croix dessus. */
    private static final float[] T2X = new float[72], T2Z = new float[72];
    private static int t2n;
    /** Avant du dernier tour construit (repère courant, centre de la corde) et milieu de ses points coupés. */
    private static float zAvant, xMilieu;

    private static void construire(Geometrie g, PlayerModel m, boolean fin, boolean complet) {
        G = g;
        g.npts = 0;
        g.nch = 0;
        float bd0 = fin ? -2f : -3f, bd1 = 1f, bg0 = -1f, bg1 = fin ? 2f : 3f;

        // ---- torse et bras, repère du torse : deux tours
        repere(m.body);
        t2n = 0;
        for (int k = 0; k < 2; k++) {
            float h = k == 0 ? Y_TOUR_1 : Y_TOUR_2;
            np = 0;
            couper(m.body, -4f, 4f, 0f, 12f, -2f, 2f, h);
            couper(m.rightArm, bd0, bd1, -2f, 10f, -2f, 2f, h);
            couper(m.leftArm, bg0, bg1, -2f, 10f, -2f, 2f, h);
            if (np < 3) continue;
            enveloppe();
            tour(h, HW, HD, CH);
            if (k == 1) {
                t2n = an;
                System.arraycopy(AX, 0, T2X, 0, an);
                System.arraycopy(AZ, 0, T2Z, 0, an);
            }
        }
        // ---- bretelles devant : du cou (sous le bord de la tête) au premier tour, en s'écartant
        float zb = -2f - JEU - HD2;
        segment(-2.1f, -0.3f, zb, -3.0f, Y_TOUR_1, zb, 0f, 0f, -1f);
        segment(2.1f, -0.3f, zb, 3.0f, Y_TOUR_1, zb, 0f, 0f, -1f);
        // ---- croix du dos : de chaque épaule au second tour, côté opposé ; le brin de droite passe dessus au croisement
        float zc = 2f + JEU + HD2;
        float zd = dosTour2(2.3f, zc), zg = dosTour2(-2.3f, zc);
        segment(-2.9f, -0.3f, zc, 2.3f, Y_TOUR_2, zd, 0f, 0f, 1f);
        an = 0;
        ajouter(2.9f, -0.3f, zc);
        float tc = 2.9f / 5.2f;                                  // croisement en x = 0
        ajouter(0f, -0.3f + tc * (Y_TOUR_2 + 0.3f), zc + tc * (zg - zc) + 0.42f);
        ajouter(-2.3f, Y_TOUR_2, zg);
        brin(0f, 0f, 1f, HW2, HD2, CH2, 0);

        // ---- poignets : repère dont l'axe y suit l'axe moyen des deux avant-bras, origine entre les deux poignets
        if (reperePoignets(m.rightArm, (bd0 + bd1) * 0.5f, m.leftArm, (bg0 + bg1) * 0.5f)) {
            int debut = g.npts;
            for (int k = 0; k < 2; k++) {
                float h = k == 0 ? -ECART_POIGNET : ECART_POIGNET;
                np = 0;
                couper(m.rightArm, bd0, bd1, -2f, 10f, -2f, 2f, h);
                couper(m.leftArm, bg0, bg1, -2f, 10f, -2f, 2f, h);
                if (np < 3) continue;
                enveloppe();
                tour(h, HW, HD, CH);
            }
            if (g.npts > debut) noeud(m, debut, g.npts);
        }

        if (!complet) return;
        // ---- jambes : repère du modèle (les jambes ne sont pas des enfants du torse) ; deux tours par lien
        identite();
        float avantG = -2f - JEU - HD, avantC = avantG, xG = 0f, xC = 0f;
        for (int k = 0; k < 4; k++) {
            float h = (k < 2 ? Y_GENOU : Y_CHEVILLE) + ((k & 1) == 0 ? -ECART_JAMBES : ECART_JAMBES);
            np = 0;
            couper(m.rightLeg, -2f, 2f, 0f, 12f, -2f, 2f, h);
            couper(m.leftLeg, -2f, 2f, 0f, 12f, -2f, 2f, h);
            if (np < 3) continue;
            enveloppe();
            tour(h, HW, HD, CH);
            if (k == 1) { avantG = zAvant; xG = xMilieu; }
            if (k == 2) { avantC = zAvant; xC = xMilieu; }
        }
        // brin de liaison devant, dans le creux entre les deux jambes, du genou à la cheville
        segment(xG, Y_GENOU + ECART_JAMBES, avantG + HD - HD2, xC, Y_CHEVILLE - ECART_JAMBES, avantC + HD - HD2, 0f, 0f, -1f);
    }

    /** z du second tour (centre de la corde, côté dos) à l'abscisse {@code x} ; {@code defaut} s'il ne la croise pas. */
    private static float dosTour2(float x, float defaut) {
        float best = -Float.MAX_VALUE;
        for (int i = 0; i < t2n; i++) {
            int j = (i + 1) % t2n;
            float x0 = T2X[i], x1 = T2X[j];
            if ((x0 - x) * (x1 - x) > 0f || Math.abs(x1 - x0) < 1e-4f) continue;
            float t = (x - x0) / (x1 - x0);
            best = Math.max(best, T2Z[i] + t * (T2Z[j] - T2Z[i]));
        }
        return best > 0f ? best : defaut;
    }

    /**
     * Le noeud sur les tours des poignets (points {@code [debut, fin)} de la géométrie, repère du modèle) : deux boucles
     * à plat sur le dos des poignets, celle de droite devant, un tour qui les serre au milieu, deux bouts qui pendent.
     */
    private static void noeud(PlayerModel m, int debut, int fin) {
        float[] v = G.v;
        float zMax = -Float.MAX_VALUE, sx = 0f, sy = 0f;
        for (int i = debut; i < fin; i++) {
            int o = i * PV;
            float z = v[o + 2] + v[o + 5] * v[o + 9] * HD;
            if (z > zMax) zMax = z;
            sx += v[o];
            sy += v[o + 1];
        }
        int nb = fin - debut;
        float kx = sx / nb, ky = sy / nb, kz = zMax + 0.3f;
        identite();
        // deux boucles qui se croisent : ellipses penchées, pointe vers le haut et vers le dehors
        for (int c = -1; c <= 1; c += 2) {
            float cx = kx + c * 1.1f, cy = ky - 0.35f, cz = kz + (c > 0 ? 0.3f : 0f);
            float ax = c * 0.94f, ay = -0.34f;                     // grand axe (1,35 px), penché de 20 degrés
            an = 0;
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI / 5.0;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                ajouter(cx + 1.35f * ca * ax + 0.8f * sa * (-ay), cy + 1.35f * ca * ay + 0.8f * sa * ax, cz);
            }
            anneau(0f, 0f, 1f, HWN, HDN, CHN);
        }
        // le tour qui serre les boucles au milieu : un anneau d'axe x
        an = 0;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4.0;
            ajouter(kx, ky - 0.3f + 0.7f * (float) Math.cos(a), kz + 0.25f + 0.55f * (float) Math.sin(a));
        }
        anneau(1f, 0f, 0f, 0.62f, 0.36f, 0.14f);
        // deux bouts qui pendent, un peu écartés, repoussés par les jambes
        for (int c = -1; c <= 1; c += 2) {
            an = 0;
            ajouter(kx + c * 0.35f, ky + 0.2f, kz + 0.35f);
            ajouter(kx + c * 0.75f, ky + BOUT * 0.5f, kz + 0.55f);
            ajouter(kx + c * 0.95f, ky + BOUT, kz + 0.4f);
            for (int i = 1; i < an; i++) repousser(m, i);
            brin(0f, 0f, 1f, HWN, HDN, CHN, BOUT_FIN);
        }
    }

    /** Le point {@code i} du chemin (repère du modèle) passe derrière une jambe qui le traverserait. */
    private static void repousser(PlayerModel m, int i) {
        for (int k = 0; k < 2; k++) {
            np = 0;
            couper(k == 0 ? m.rightLeg : m.leftLeg, -2f, 2f, 0f, 12f, -2f, 2f, AY[i]);
            if (np < 4) continue;
            float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, zm = -Float.MAX_VALUE;
            for (int j = 0; j < np; j++) {
                x0 = Math.min(x0, PX[j]);
                x1 = Math.max(x1, PX[j]);
                zm = Math.max(zm, PZ[j]);
            }
            if (AX[i] > x0 - 0.6f && AX[i] < x1 + 0.6f && AZ[i] < zm + 0.75f) AZ[i] = zm + 0.75f;
        }
    }

    /** Le repère courant devient celui de {@code p} (sa pose animée), en repère du modèle. */
    private static void repere(ModelPart p) {
        FP[0] = p.x; FP[1] = p.y; FP[2] = p.z;
        rotation(p, FR);
    }

    private static void identite() {
        FP[0] = FP[1] = FP[2] = 0f;
        FR[0] = 1f; FR[1] = 0f; FR[2] = 0f;
        FR[3] = 0f; FR[4] = 1f; FR[5] = 0f;
        FR[6] = 0f; FR[7] = 0f; FR[8] = 1f;
    }

    /**
     * Repère des poignets : origine au milieu des deux poignets (hauteur {@value #LY_POIGNET} le long de chaque bras,
     * {@code cd} et {@code cg} : milieu de chaque bras en x local), axe y le long de l'axe moyen des deux bras.
     */
    private static boolean reperePoignets(ModelPart d, float cd, ModelPart g, float cg) {
        rotation(d, MR);
        float dx = MR[1], dy = MR[4], dz = MR[7];
        float px = d.x + MR[0] * cd * d.xScale + MR[1] * LY_POIGNET * d.yScale;
        float py = d.y + MR[3] * cd * d.xScale + MR[4] * LY_POIGNET * d.yScale;
        float pz = d.z + MR[6] * cd * d.xScale + MR[7] * LY_POIGNET * d.yScale;
        rotation(g, MR);
        float ex = MR[1] + dx, ey = MR[4] + dy, ez = MR[7] + dz;
        px += g.x + MR[0] * cg * g.xScale + MR[1] * LY_POIGNET * g.yScale;
        py += g.y + MR[3] * cg * g.xScale + MR[4] * LY_POIGNET * g.yScale;
        pz += g.z + MR[6] * cg * g.xScale + MR[7] * LY_POIGNET * g.yScale;
        float l = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (l < 0.5f) return false;                              // bras opposés : pas de poignets liés
        ex /= l; ey /= l; ez /= l;
        // x : celui du modèle, rendu perpendiculaire à y ; z = x ^ y
        float xx = 1f - ex * ex, xy = -ex * ey, xz = -ex * ez;
        float lx = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        if (lx < 0.2f) return false;
        xx /= lx; xy /= lx; xz /= lx;
        float zx = xy * ez - xz * ey, zy = xz * ex - xx * ez, zz = xx * ey - xy * ex;
        FP[0] = px * 0.5f; FP[1] = py * 0.5f; FP[2] = pz * 0.5f;
        FR[0] = xx; FR[1] = ex; FR[2] = zx;
        FR[3] = xy; FR[4] = ey; FR[5] = zy;
        FR[6] = xz; FR[7] = ez; FR[8] = zz;
        return true;
    }

    /** R = Rz · Ry · Rx, comme {@code ModelPart.translateAndRotate} ({@code rotationZYX}). */
    private static void rotation(ModelPart p, float[] r) {
        float cx = (float) Math.cos(p.xRot), sx = (float) Math.sin(p.xRot);
        float cy = (float) Math.cos(p.yRot), sy = (float) Math.sin(p.yRot);
        float cz = (float) Math.cos(p.zRot), sz = (float) Math.sin(p.zRot);
        r[0] = cz * cy; r[1] = cz * sy * sx - sz * cx; r[2] = cz * sy * cx + sz * sx;
        r[3] = sz * cy; r[4] = sz * sy * sx + cz * cx; r[5] = sz * sy * cx - cz * sx;
        r[6] = -sy;     r[7] = cy * sx;                r[8] = cy * cx;
    }

    /** Coupe le membre {@code p} (boîte locale) à la hauteur {@code h} du repère courant : ses 4 arêtes verticales. */
    private static void couper(ModelPart p, float x0, float x1, float y0, float y1, float z0, float z1, float h) {
        MP[0] = p.x; MP[1] = p.y; MP[2] = p.z;
        rotation(p, MR);
        float sx = p.xScale, sy = p.yScale, sz = p.zScale;
        // direction de l'arête (axe y du membre) dans le repère courant : FRᵀ · MR · (0, sy, 0)
        float ex = MR[1] * sy, ey = MR[4] * sy, ez = MR[7] * sy;
        float dx = FR[0] * ex + FR[3] * ey + FR[6] * ez;
        float dy = FR[1] * ex + FR[4] * ey + FR[7] * ez;
        float dz = FR[2] * ex + FR[5] * ey + FR[8] * ez;
        if (Math.abs(dy) < 0.25f) return;                       // membre presque à l'horizontale : pas de coupe
        int debut = np;
        for (int c = 0; c < 4; c++) {
            float lx = ((c & 1) == 0 ? x0 : x1) * sx, lz = ((c & 2) == 0 ? z0 : z1) * sz;
            // point d'arête à t = 0, en repère du modèle puis du repère courant
            float rx = MP[0] + MR[0] * lx + MR[2] * lz - FP[0];
            float ry = MP[1] + MR[3] * lx + MR[5] * lz - FP[1];
            float rz = MP[2] + MR[6] * lx + MR[8] * lz - FP[2];
            float qx = FR[0] * rx + FR[3] * ry + FR[6] * rz;
            float qy = FR[1] * rx + FR[4] * ry + FR[7] * rz;
            float qz = FR[2] * rx + FR[5] * ry + FR[8] * rz;
            float t = (h - qy) / dy;
            if (t < y0 - 0.5f || t > y1 + 0.5f) { np = debut; return; }   // le membre n'est pas à cette hauteur
            PX[np] = qx + t * dx;
            PZ[np] = qz + t * dz;
            np++;
        }
    }

    /** Enveloppe convexe des points coupés (chaîne monotone d'Andrew), sens trigonométrique dans le plan (x, z). */
    private static void enveloppe() {
        for (int i = 0; i < np; i++) ORD[i] = i;
        for (int i = 1; i < np; i++) {                           // tri par insertion (12 points au plus)
            int a = ORD[i], j = i - 1;
            while (j >= 0 && (PX[ORD[j]] > PX[a] || (PX[ORD[j]] == PX[a] && PZ[ORD[j]] > PZ[a]))) { ORD[j + 1] = ORD[j]; j--; }
            ORD[j + 1] = a;
        }
        int k = 0;
        for (int i = 0; i < np; i++) {
            while (k >= 2 && vect(ENV[k - 2], ENV[k - 1], ORD[i]) <= 1e-3f) k--;
            ENV[k++] = ORD[i];
        }
        for (int i = np - 2, t = k + 1; i >= 0; i--) {
            while (k >= t && vect(ENV[k - 2], ENV[k - 1], ORD[i]) <= 1e-3f) k--;
            ENV[k++] = ORD[i];
        }
        hn = k - 1;
        for (int i = 0; i < hn; i++) { HX[i] = PX[ENV[i]]; HZ[i] = PZ[ENV[i]]; }
        HX[hn] = HX[0];
        HZ[hn] = HZ[0];
        float s = 0f;
        for (int i = 0; i < np; i++) s += PX[i];
        xMilieu = np > 0 ? s / np : 0f;
    }

    private static float vect(int o, int a, int b) {
        return (PX[a] - PX[o]) * (PZ[b] - PZ[o]) - (PZ[a] - PZ[o]) * (PX[b] - PX[o]);
    }

    /**
     * Un tour à la hauteur {@code h} : l'enveloppe décalée de la peau du rayon de la corde, coins arrondis (un sommet
     * tous les 45 degrés au plus : les angles droits deviennent deux pans coupés), puis un anneau fermé.
     */
    private static void tour(float h, float hw, float hd, float ch) {
        float off = JEU + hd;
        an = 0;
        zAvant = Float.MAX_VALUE;
        for (int i = 0; i < hn && an < AX.length - 6; i++) {
            int p = (i + hn - 1) % hn;
            float ix = HX[i] - HX[p], iz = HZ[i] - HZ[p];
            float ox = HX[i + 1] - HX[i], oz = HZ[i + 1] - HZ[i];
            float li = (float) Math.sqrt(ix * ix + iz * iz), lo = (float) Math.sqrt(ox * ox + oz * oz);
            if (li < 1e-4f || lo < 1e-4f) continue;
            float a0 = (float) Math.atan2(-ix / li, iz / li);      // normale extérieure (dz, -dx) : angle atan2(z, x)
            float a1 = (float) Math.atan2(-ox / lo, oz / lo);
            float d = a1 - a0;
            while (d <= (float) -Math.PI) d += (float) (2 * Math.PI);
            while (d > (float) Math.PI) d -= (float) (2 * Math.PI);
            if (d < 0.14f) {                                     // presque droit : un seul sommet, en onglet
                float am = a0 + d * 0.5f, r = off / (float) Math.cos(d * 0.5f);
                ajouter(HX[i] + r * (float) Math.cos(am), h, HZ[i] + r * (float) Math.sin(am));
            } else {
                int n = (int) Math.ceil(d / (Math.PI / 4.0));
                for (int j = 0; j <= n; j++) {
                    float a = a0 + d * j / n;
                    ajouter(HX[i] + off * (float) Math.cos(a), h, HZ[i] + off * (float) Math.sin(a));
                }
            }
        }
        for (int i = 0; i < an; i++) zAvant = Math.min(zAvant, AZ[i]);
        anneau(0f, -1f, 0f, hw, hd, ch);
    }

    /** Ajoute un point au chemin de travail (repère courant), en sautant un point confondu avec le précédent. */
    private static void ajouter(float x, float y, float z) {
        if (an > 0) {
            float dx = x - AX[an - 1], dy = y - AY[an - 1], dz = z - AZ[an - 1];
            if (dx * dx + dy * dy + dz * dz < 4e-4f) return;
        }
        if (an >= AX.length) return;
        AX[an] = x; AY[an] = y; AZ[an] = z;
        an++;
    }

    /**
     * Anneau fermé sur le chemin de travail, dans le plan de normale {@code w} (repère courant) : la section a son
     * dessus vers {@code w} et sa face extérieure vers le dehors de l'anneau ; raccords en onglet à chaque sommet.
     */
    private static void anneau(float wx, float wy, float wz, float hw, float hd, float ch) {
        int n = an;
        if (n > 1) {                                             // dernier point confondu avec le premier
            float dx = AX[n - 1] - AX[0], dy = AY[n - 1] - AY[0], dz = AZ[n - 1] - AZ[0];
            if (dx * dx + dy * dy + dz * dz < 4e-4f) n--;
        }
        if (n < 3) return;
        float cx = 0f, cy = 0f, cz = 0f;
        for (int i = 0; i < n; i++) { cx += AX[i]; cy += AY[i]; cz += AZ[i]; }
        cx /= n; cy /= n; cz /= n;
        // sens : la normale w ^ t du premier côté doit s'éloigner du centre
        float tx = AX[1] - AX[0], ty = AY[1] - AY[0], tz = AZ[1] - AZ[0];
        float sx = wy * tz - wz * ty, sy = wz * tx - wx * tz, sz = wx * ty - wy * tx;
        float mx = (AX[0] + AX[1]) * 0.5f - cx, my = (AY[0] + AY[1]) * 0.5f - cy, mz = (AZ[0] + AZ[1]) * 0.5f - cz;
        float signe = sx * mx + sy * my + sz * mz >= 0f ? 1f : -1f;
        if (!debut(hw, hd, ch)) return;
        for (int i = 0; i < n; i++) {
            int p = (i + n - 1) % n, s = (i + 1) % n;
            // normales des deux côtés (w ^ t, dans le plan), puis leur bissectrice
            float ax = AX[i] - AX[p], ay = AY[i] - AY[p], az = AZ[i] - AZ[p];
            float bx = AX[s] - AX[i], by = AY[s] - AY[i], bz = AZ[s] - AZ[i];
            float nax = wy * az - wz * ay, nay = wz * ax - wx * az, naz = wx * ay - wy * ax;
            float nbx = wy * bz - wz * by, nby = wz * bx - wx * bz, nbz = wx * by - wy * bx;
            float la = (float) Math.sqrt(nax * nax + nay * nay + naz * naz), lb = (float) Math.sqrt(nbx * nbx + nby * nby + nbz * nbz);
            if (la < 1e-5f || lb < 1e-5f) continue;
            nax /= la; nay /= la; naz /= la;
            nbx /= lb; nby /= lb; nbz /= lb;
            float nx = nax + nbx, ny = nay + nby, nz = naz + nbz;
            float ln = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (ln < 1e-4f) continue;
            nx /= ln; ny /= ln; nz /= ln;
            float onglet = 1f / Math.max(0.6f, nx * nax + ny * nay + nz * naz);
            point(AX[i], AY[i], AZ[i], nx * signe, ny * signe, nz * signe, wx, wy, wz, onglet);
        }
        fin(FERME);
    }

    /** Brin droit de A à B (repère courant), face extérieure vers {@code r}, section mince ; bouts cachés. */
    private static void segment(float ax, float ay, float az, float bx, float by, float bz, float rx, float ry, float rz) {
        an = 0;
        ajouter(ax, ay, az);
        ajouter(bx, by, bz);
        brin(rx, ry, rz, HW2, HD2, CH2, 0);
    }

    /** Brin ouvert sur le chemin de travail (repère courant), face extérieure vers {@code r}, dessus vers le haut. */
    private static void brin(float rx, float ry, float rz, float hw, float hd, float ch, int bouts) {
        int n = an;
        if (n < 2 || !debut(hw, hd, ch)) return;
        float pwx = 0f, pwy = -1f, pwz = 0f;
        for (int i = 0; i < n; i++) {
            int p = Math.max(0, i - 1), s = Math.min(n - 1, i + 1);
            float tx = AX[s] - AX[p], ty = AY[s] - AY[p], tz = AZ[s] - AZ[p];
            float lt = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (lt < 1e-5f) continue;
            tx /= lt; ty /= lt; tz /= lt;
            float d = rx * tx + ry * ty + rz * tz;
            float nx = rx - d * tx, ny = ry - d * ty, nz = rz - d * tz;
            float ln = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (ln < 1e-4f) continue;
            nx /= ln; ny /= ln; nz /= ln;
            float wx = ty * nz - tz * ny, wy = tz * nx - tx * nz, wz = tx * ny - ty * nx;
            if (wx * pwx + wy * pwy + wz * pwz < 0f) { wx = -wx; wy = -wy; wz = -wz; }   // dessus vers le haut, puis continu
            pwx = wx; pwy = wy; pwz = wz;
            point(AX[i], AY[i], AZ[i], nx, ny, nz, wx, wy, wz, 1f);
        }
        fin(bouts);
    }

    private static boolean debut(float hw, float hd, float ch) {
        Geometrie g = G;
        if (g.nch >= MAX_CH || g.npts > MAX_PTS - 40) return false;
        g.deb[g.nch] = g.npts;
        g.chw[g.nch] = hw;
        g.chd[g.nch] = hd;
        g.cch[g.nch] = ch;
        return true;
    }

    /** Un sommet du chemin en cours : centre, normale extérieure n, dessus w (repère courant), onglet le long de n. */
    private static void point(float x, float y, float z, float nx, float ny, float nz, float wx, float wy, float wz, float onglet) {
        Geometrie g = G;
        if (g.npts >= MAX_PTS) return;
        float[] v = g.v;
        int o = g.npts * PV;
        v[o] = FP[0] + FR[0] * x + FR[1] * y + FR[2] * z;
        v[o + 1] = FP[1] + FR[3] * x + FR[4] * y + FR[5] * z;
        v[o + 2] = FP[2] + FR[6] * x + FR[7] * y + FR[8] * z;
        v[o + 3] = FR[0] * nx + FR[1] * ny + FR[2] * nz;
        v[o + 4] = FR[3] * nx + FR[4] * ny + FR[5] * nz;
        v[o + 5] = FR[6] * nx + FR[7] * ny + FR[8] * nz;
        v[o + 6] = FR[0] * wx + FR[1] * wy + FR[2] * wz;
        v[o + 7] = FR[3] * wx + FR[4] * wy + FR[5] * wz;
        v[o + 8] = FR[6] * wx + FR[7] * wy + FR[8] * wz;
        v[o + 9] = onglet;
        float u = 0f;
        if (g.npts > g.deb[g.nch]) {
            int q = o - PV;
            float dx = v[o] - v[q], dy = v[o + 1] - v[q + 1], dz = v[o + 2] - v[q + 2];
            u = v[q + 10] + (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * K;
        }
        v[o + 10] = u;
        g.npts++;
    }

    private static void fin(int drapeaux) {
        Geometrie g = G;
        int n = g.npts - g.deb[g.nch];
        if (n < 2) { g.npts = g.deb[g.nch]; return; }
        g.nb[g.nch] = n;
        g.fl[g.nch] = drapeaux;
        g.nch++;
    }

    /* ================================================================ dessin */

    /** Chemins d'un avatar pour une image (remplis par la couche, lus au dessin des nœuds, aucune capture). */
    private static final class Geometrie implements SubmitNodeCollector.CustomGeometryRenderer {
        /** Sommets : centre (3), n (3), w (3), onglet, u (texels depuis le début du chemin). */
        final float[] v = new float[MAX_PTS * PV];
        final int[] deb = new int[MAX_CH], nb = new int[MAX_CH], fl = new int[MAX_CH];
        final float[] chw = new float[MAX_CH], chd = new float[MAX_CH], cch = new float[MAX_CH];
        int npts, nch, light;
        /** Section du chemin en cours de dessin : coins (n, w) et normales des 8 faces. */
        private final float[] cn = new float[9], cw = new float[9], fn = new float[8], fw = new float[8];

        @Override
        public void render(PoseStack.Pose pose, VertexConsumer vc) {
            for (int c = 0; c < nch; c++) {
                section(chw[c], chd[c], cch[c]);
                int d = deb[c], n = nb[c];
                boolean ferme = (fl[c] & FERME) != 0;
                for (int i = 0; i < n - 1; i++) troncon(pose, vc, (d + i) * PV, (d + i + 1) * PV, 0f);
                if (ferme) troncon(pose, vc, (d + n - 1) * PV, d * PV, -1f);
                if ((fl[c] & BOUT_DEBUT) != 0) bout(pose, vc, d * PV, (d + 1) * PV);
                if ((fl[c] & BOUT_FIN) != 0) bout(pose, vc, (d + n - 1) * PV, (d + n - 2) * PV);
            }
        }

        /** Coins de l'octogone dans l'ordre du tour (dessus côté corps, dessus, dehors, dessous, corps) et normales. */
        private void section(float hw, float hd, float ch) {
            cn[0] = -hd;      cw[0] = hw - ch;
            cn[1] = -hd + ch; cw[1] = hw;
            cn[2] = hd - ch;  cw[2] = hw;
            cn[3] = hd;       cw[3] = hw - ch;
            cn[4] = hd;       cw[4] = -hw + ch;
            cn[5] = hd - ch;  cw[5] = -hw;
            cn[6] = -hd + ch; cw[6] = -hw;
            cn[7] = -hd;      cw[7] = -hw + ch;
            cn[8] = cn[0];    cw[8] = cw[0];
            for (int k = 0; k < 8; k++) {
                float en = cn[k + 1] - cn[k], ew = cw[k + 1] - cw[k];
                float l = (float) Math.sqrt(en * en + ew * ew);
                fn[k] = -ew / l;
                fw[k] = en / l;
            }
        }

        /** Le tronçon de A à B : 8 faces ; {@code uFerme} &lt; 0 : tronçon qui referme l'anneau (u prolongé). */
        private void troncon(PoseStack.Pose pose, VertexConsumer vc, int a, int b, float uFerme) {
            float ax = v[a], ay = v[a + 1], az = v[a + 2], bx = v[b], by = v[b + 1], bz = v[b + 2];
            float tx = bx - ax, ty = by - ay, tz = bz - az;
            float l = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (l < 1e-4f) return;
            float ua = v[a + 10];
            float du = uFerme < 0f ? l * K : v[b + 10] - ua;
            float u0 = ua % P;
            if (u0 < 0f) u0 += P;
            float u1 = Math.min(u0 + du, TW - 1f);
            u0 /= TW;
            u1 /= TW;
            // sens des sommets : la face extérieure doit être vue de dehors (rendu avec élimination des faces arrière)
            float nax = v[a + 3], nay = v[a + 4], naz = v[a + 5], wax = v[a + 6], way = v[a + 7], waz = v[a + 8];
            float hx = ty * waz - tz * way, hy = tz * wax - tx * waz, hz = tx * way - ty * wax;
            boolean direct = hx * nax + hy * nay + hz * naz < 0f;
            float sa = v[a + 9], sb = v[b + 9];
            float nbx = v[b + 3], nby = v[b + 4], nbz = v[b + 5], wbx = v[b + 6], wby = v[b + 7], wbz = v[b + 8];
            for (int k = 0; k < 8; k++) {
                int k0 = direct ? k : k + 1, k1 = direct ? k + 1 : k;
                float v0 = V_COIN[k0] / TH, v1 = V_COIN[k1] / TH;
                float fnk = fn[k], fwk = fw[k];
                float ox = fnk * nax + fwk * wax, oy = fnk * nay + fwk * way, oz = fnk * naz + fwk * waz;
                float px = fnk * nbx + fwk * wbx, py = fnk * nby + fwk * wby, pz = fnk * nbz + fwk * wbz;
                float n0a = cn[k0] * sa, n1a = cn[k1] * sa, n0b = cn[k0] * sb, n1b = cn[k1] * sb;
                sommet(vc, pose, ax + n0a * nax + cw[k0] * wax, ay + n0a * nay + cw[k0] * way, az + n0a * naz + cw[k0] * waz,
                    u0, v0, ox, oy, oz);
                sommet(vc, pose, bx + n0b * nbx + cw[k0] * wbx, by + n0b * nby + cw[k0] * wby, bz + n0b * nbz + cw[k0] * wbz,
                    u1, v0, px, py, pz);
                sommet(vc, pose, bx + n1b * nbx + cw[k1] * wbx, by + n1b * nby + cw[k1] * wby, bz + n1b * nbz + cw[k1] * wbz,
                    u1, v1, px, py, pz);
                sommet(vc, pose, ax + n1a * nax + cw[k1] * wax, ay + n1a * nay + cw[k1] * way, az + n1a * naz + cw[k1] * waz,
                    u0, v1, ox, oy, oz);
            }
        }

        /** Bout coupé au sommet {@code e}, tourné à l'opposé du sommet voisin {@code q} : un octogone (3 quads). */
        private void bout(PoseStack.Pose pose, VertexConsumer vc, int e, int q) {
            float cx = v[e], cy = v[e + 1], cz = v[e + 2];
            float ox = cx - v[q], oy = cy - v[q + 1], oz = cz - v[q + 2];
            float lo = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (lo < 1e-4f) return;
            ox /= lo; oy /= lo; oz /= lo;
            float nx = v[e + 3], ny = v[e + 4], nz = v[e + 5], wx = v[e + 6], wy = v[e + 7], wz = v[e + 8];
            // l'ordre 0..7 tourne dans le sens horaire dans (n, w) : sa normale est -(n ^ w)
            float gx = -(ny * wz - nz * wy), gy = -(nz * wx - nx * wz), gz = -(nx * wy - ny * wx);
            boolean direct = gx * ox + gy * oy + gz * oz > 0f;
            float hd = Math.abs(cn[3]), hw = Math.abs(cw[1]);
            bQuad(pose, vc, cx, cy, cz, nx, ny, nz, wx, wy, wz, hd, hw, ox, oy, oz, direct, 0, 1, 2, 3);
            bQuad(pose, vc, cx, cy, cz, nx, ny, nz, wx, wy, wz, hd, hw, ox, oy, oz, direct, 0, 3, 4, 7);
            bQuad(pose, vc, cx, cy, cz, nx, ny, nz, wx, wy, wz, hd, hw, ox, oy, oz, direct, 4, 5, 6, 7);
        }

        private void bQuad(PoseStack.Pose pose, VertexConsumer vc, float cx, float cy, float cz, float nx, float ny, float nz,
                           float wx, float wy, float wz, float hd, float hw, float ox, float oy, float oz, boolean direct,
                           int i0, int i1, int i2, int i3) {
            for (int j = 0; j < 4; j++) {
                int k = direct ? (j == 0 ? i0 : j == 1 ? i1 : j == 2 ? i2 : i3) : (j == 0 ? i3 : j == 1 ? i2 : j == 2 ? i1 : i0);
                float a = cn[k], b = cw[k];
                float tu = (4f + 4f * a / hd) / TW, tv = (28f - 4f * b / hw) / TH;
                sommet(vc, pose, cx + a * nx + b * wx, cy + a * ny + b * wy, cz + a * nz + b * wz, tu, tv, ox, oy, oz);
            }
        }

        private void sommet(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                            float nx, float ny, float nz) {
            vc.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
        }
    }
}
