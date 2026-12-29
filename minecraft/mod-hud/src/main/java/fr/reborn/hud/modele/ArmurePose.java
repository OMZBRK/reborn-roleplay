package fr.reborn.hud.modele;

import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.reborn.hud.modele.ArmureForme.Pan;
import fr.reborn.hud.modele.ArmureForme.Piece;
import fr.reborn.hud.modele.Forme.Os;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Le corps d'un joueur à un instant : tout ce qu'il faut pour dessiner son armure plus tard. En 26.3 le dessin est différé et
 * le même modèle sert à tous les joueurs : la pose est donc recopiée ici au moment où le jeu dessine celui-ci.
 *
 * <p>Les angles sont dans le repère du buste : « avant » positif quand la cuisse se lève devant.
 */
final class ArmurePose {

    private static final float RAIDE = 0.12f, EVASE = 0.09f;
    private static final float TORSION = 0.9f;
    /** Les cosmétiques voient la caméra osciller en marchant : on garde une face jusqu'à 0,25 bloc derrière son plan. */
    private static final float DOS = 0.25f;

    /** Instant de la création, pour la réserve de {@link ArmureCouche}. */
    long ne;

    private final Matrix4f[] os = new Matrix4f[Os.TOUS.length];
    private final boolean[] visible = new boolean[Os.TOUS.length];
    private final float[] pli = new float[Os.TOUS.length];
    /** Par pan : écart au repos du haut et du bas, vers l'avant puis vers la gauche ; décalage de la hanche (y, z). */
    final float[] pans = new float[Pan.NOMBRE * PAN];
    static final int PAN = 5, HAUT = 0, BAS = 1, COTE = 2, DY = 3, DZ = 4;
    private final Quaternionf[] bras = {new Quaternionf(), new Quaternionf()}, dessus = {new Quaternionf(), new Quaternionf()};
    private final Vector3f[] epaule = {new Vector3f(), new Vector3f()};
    private final float[] souleve = new float[2];
    /** Le skin garde sa manche en relief sous l'épaulière (armure sans manches) : droite, gauche. */
    final boolean[] manche = new boolean[2];

    boolean sansHaut;
    /** Distance à la caméra, ou −1 hors du monde (portrait dans un menu). */
    float distance;
    boolean facesDeDos;

    ArmurePose() {
        for (int i = 0; i < os.length; i++) os[i] = new Matrix4f();
    }

    /* ================================================================ lecture du corps */

    // calculs de passage, sur le fil de rendu seulement
    private static final Matrix4f BUSTE = new Matrix4f(), BUSTE_INV = new Matrix4f(), HAUT_INV = new Matrix4f(), M = new Matrix4f();
    private static final Vector3f V = new Vector3f();
    private static final Quaternionf Q = new Quaternionf();
    private static final float[] CUISSE = new float[2], MOLLET = new float[2], ECART = new float[2], HY = new float[2], HZ = new float[2];

    private static ModelPart membre(PlayerModel m, Os o) {
        return switch (o) {
            case TETE -> m.head;
            case BUSTE -> m.body;
            case BRAS_DROIT -> m.rightArm;
            case BRAS_GAUCHE -> m.leftArm;
            case JAMBE_DROITE -> m.rightLeg;
            case JAMBE_GAUCHE -> m.leftLeg;
        };
    }

    /** La place d'un membre dans le corps, comme {@code ModelPart.translateAndRotate}. */
    private static Matrix4f place(ModelPart p, Matrix4f m) {
        m.translation(p.x / 16, p.y / 16, p.z / 16).rotateZYX(p.zRot, p.yRot, p.xRot);
        return p.xScale == 1 && p.yScale == 1 && p.zScale == 1 ? m : m.scale(p.xScale, p.yScale, p.zScale);
    }

    /**
     * @param pile   matrice du corps entier au moment du dessin
     * @param retard mémoire de ce joueur pour les pans ; null = pas de retard
     */
    void lire(Matrix4f pile, PlayerModel modele, boolean mince, Retard retard) {
        for (Os o : Os.TOUS) {
            ModelPart p = membre(modele, o);
            int i = o.ordinal();
            visible[i] = p.visible;
            pli[i] = o == Os.TETE ? 0 : LienPliure.pliure(p);
            pile.mul(place(p, M), os[i]);
        }
        // le buste, sans sa pliure en bas (ceinture), avec en haut (épaules)
        place(modele.body, BUSTE).invertAffine(BUSTE_INV);
        jambe(0, modele.rightLeg, pli[Os.JAMBE_DROITE.ordinal()], -1.9f);
        jambe(1, modele.leftLeg, pli[Os.JAMBE_GAUCHE.ordinal()], 1.9f);
        pans(pesanteur(modele.body));
        if (retard != null) retard.passer(pans);
        float pliBuste = pli[Os.BUSTE.ordinal()];
        HAUT_INV.set(BUSTE);
        if (pliBuste != 0) Pliure.tourner(HAUT_INV, pliBuste, 6 / 16f);
        HAUT_INV.invertAffine();
        epaule(0, modele.rightArm, mince);
        epaule(1, modele.leftArm, mince);
    }

    /** Un seul bras, celui de la vue à la première personne. */
    void lireBras(Matrix4f pile, ModelPart bras, Os o) {
        java.util.Arrays.fill(visible, false);
        int i = o.ordinal();
        visible[i] = true;
        pli[i] = LienPliure.pliure(bras);
        pile.mul(place(bras, M), os[i]);
        sansHaut = true;
        distance = -1;
        facesDeDos = true;
    }

    /** Direction de la cuisse et du mollet, et place de la hanche, vues du buste. */
    private static void jambe(int i, ModelPart jambe, float genou, float repos) {
        BUSTE_INV.mul(place(jambe, M), M);
        V.set(M.m10(), M.m11(), M.m12()).normalize();
        CUISSE[i] = (float) Math.atan2(-V.z, V.y);
        ECART[i] = (float) Math.asin(Math.clamp(V.x, -1, 1));
        MOLLET[i] = CUISSE[i] - Math.max(0, genou);   // un genou ne plie que vers l'arrière
        HY[i] = Math.clamp(M.m31() - ArmureForme.CEINTURE / 16, -4 / 16f, 2 / 16f);
        HZ[i] = Math.clamp(M.m32(), -4 / 16f, 4 / 16f);
    }

    /** Penché en avant (accroupi, course ninja), le buste laisse les pans pendre droit ; couché, ils restent le long du corps. */
    private static float pesanteur(ModelPart buste) {
        float a = (float) Math.atan2(-BUSTE.m21(), BUSTE.m11()), loin = Math.abs(a);
        if (loin > 1.25f) return 0;
        return loin < 0.9f ? a : a * (1.25f - loin) / 0.35f;
    }

    private void pans(float pend) {
        int devant = CUISSE[0] >= CUISSE[1] ? 0 : 1;
        float ecart = (ECART[0] + ECART[1]) / 2;
        avant(Pan.AVANT, devant, pend, ecart);
        avant(Pan.AVANT_DROIT, 0, pend, ECART[0]);
        avant(Pan.AVANT_GAUCHE, 1, pend, ECART[1]);
        arriere(Pan.ARRIERE, 1 - devant, pend, ecart);
        arriere(Pan.ARRIERE_DROIT, 0, pend, ECART[0]);
        arriere(Pan.ARRIERE_GAUCHE, 1, pend, ECART[1]);
        for (int i = 0; i < 2; i++) {
            float haut = pend + (CUISSE[i] - pend) * 0.85f;
            ranger(i == 0 ? Pan.HANCHE_DROITE : Pan.HANCHE_GAUCHE, haut, haut, i == 0 ? Math.min(ECART[0], 0) : Math.max(ECART[1], 0), i);
        }
    }

    /** Devant : la cuisse pousse le pan ; passé le genou, il retombe sur le tibia sans passer derrière la verticale. */
    private void avant(Pan pan, int jambe, float pend, float ecart) {
        float haut = Math.max(CUISSE[jambe], pend);
        if (pan == Pan.AVANT) haut -= poser(haut - pend);
        ranger(pan, haut, Math.min(haut, Math.max(MOLLET[jambe], pend)), ecart, jambe);
    }

    /** Derrière : la cuisse reculée le pousse, et le talon qui se lève écarte le bas. */
    private void arriere(Pan pan, int jambe, float pend, float ecart) {
        float haut = Math.min(CUISSE[jambe], pend), bas = Math.min(haut, MOLLET[jambe]);
        if (pan == Pan.ARRIERE) {   // l'autre mollet peut dépasser derrière, même cuisse en avant
            int a = 1 - jambe;
            float y = 6 * (float) (Math.cos(CUISSE[a]) + Math.cos(MOLLET[a]) - Math.cos(haut));
            float z = 6 * (float) (Math.sin(CUISSE[a]) + Math.sin(MOLLET[a]) - Math.sin(haut));
            if (y > 0.5f) bas = Math.min(bas, (float) Math.atan2(z, y));
            haut += poser(pend - haut);
            bas = Math.min(bas, haut);
        }
        ranger(pan, haut, Math.max(bas, haut - 1.9f), ecart, jambe);
    }

    /** Un tablier est évasé : soulevé par la cuisse, il se couche dessus au lieu de garder cet écart. */
    private static float poser(float souleve) { return EVASE * Math.clamp(souleve / 0.6f, 0, 1); }

    private void ranger(Pan pan, float haut, float bas, float ecart, int jambe) {
        int k = pan.ordinal() * PAN;
        pans[k + HAUT] = haut;
        pans[k + BAS] = bas;
        pans[k + COTE] = ecart;
        pans[k + DY] = HY[jambe];
        // reculée, la cuisse n'emmène pas le pan de devant ; avancée, elle n'emmène pas celui de derrière
        pans[k + DZ] = pan.ordinal() < Pan.ARRIERE.ordinal() ? Math.min(HZ[jambe], 0) : pan.ordinal() < Pan.HANCHE_DROITE.ordinal() ? Math.max(HZ[jambe], 0) : HZ[jambe];
    }

    /**
     * L'épaulière : les lames du bas tiennent au bras, le dessus reste posé sur l'épaule et ne bascule que si le bras passe
     * au-dessus de l'horizontale. Bras levé par le côté, elle s'arrête avant la tête.
     */
    private void epaule(int i, ModelPart bras, boolean mince) {
        HAUT_INV.mul(place(bras, M), M);
        epaule[i].set(M.m30(), M.m31(), M.m32());
        M.getUnnormalizedRotation(Q).normalize();
        if (Q.w < 0) Q.set(-Q.x, -Q.y, -Q.z, -Q.w);
        // le coin du bras qui monte pousse le dessus de l'épaulière
        float dehors = -Q.transform(V.set(i == 0 ? -1 : 1, 0, 0)).y, fort = mince ? 2 : 3;
        float monte = 2 * Math.abs(Q.transform(V.set(0, 1, 0)).y) + 2 * Math.abs(Q.transform(V.set(0, 0, 1)).y) + (dehors > 0 ? fort * dehors : -dehors);
        souleve[i] = Math.clamp(monte - 2, 0, 1.6f) * 0.7f / 16;
        detordre(Q);
        float angle = 2 * (float) Math.acos(Math.min(1, Q.w));
        float vers = Math.clamp((i == 0 ? -1 : 1) * Q.transform(V.set(i == 0 ? -1 : 1, 0, 0)).x * -1, 0, 1);
        float suivi = angle < 0.01f ? 1 : 1 - vers * (1 - Math.min(1, (float) Math.PI / 2 / angle));
        this.bras[i].identity().slerp(Q, suivi);
        float pose = angle < 0.01f ? 0.25f : 0.25f + Math.max(0, angle - (float) Math.PI / 2) * 0.83f / angle;
        dessus[i].identity().slerp(Q, Math.min(1, pose) * suivi);
    }

    /**
     * Un bras tourné sur lui-même (course ninja : un demi-tour) garde l'épaulière dehors : elle suit la direction du bras, et
     * sa torsion seulement jusqu'à {@link #TORSION}, puis de moins en moins. Bras à la verticale, tête en bas, la torsion ne
     * veut plus rien dire : rien n'est retiré.
     */
    static void detordre(Quaternionf q) {
        float sur = q.y * q.y + q.w * q.w;
        if (sur < 0.02f) return;
        float torsion = 2 * (float) Math.atan2(q.y, q.w), pi = (float) Math.PI;
        if (torsion > pi) torsion -= 2 * pi;
        else if (torsion < -pi) torsion += 2 * pi;
        float a = Math.abs(torsion);
        if (a <= TORSION) return;
        float garde = Math.signum(torsion) * TORSION * (pi - a) / (pi - TORSION);
        q.rotateY((garde - torsion) * Math.min(1, (sur - 0.02f) / 0.13f));
        if (q.w < 0) q.set(-q.x, -q.y, -q.z, -q.w);
    }

    /* ================================================================ dessin */

    private static final Matrix4f[] CRANS = new Matrix4f[Math.max(ArmureForme.PAN_CRANS, ArmureForme.EPAULE_CRANS)];
    static {
        for (int i = 0; i < CRANS.length; i++) CRANS[i] = new Matrix4f();
    }
    private static final Pliure PLIURE = new Pliure();

    void dessiner(Piece[] pieces, VertexConsumer t, int lumiere, int surcouche, int couleur) {
        float seuil = distance < 0 ? 0 : distance * 0.0015f;   // un peu plus d'un pixel en 1080p
        boolean loin = distance > 24;
        float dos = facesDeDos || distance < 0 ? Float.MAX_VALUE : DOS;
        for (Piece p : pieces) {
            if (p.haut() && sansHaut) continue;
            switch (p.genre()) {
                case OS -> {
                    int o = p.numero();
                    if (!visible[o] || o == Os.TETE.ordinal() && sansHaut) continue;
                    if (pli[o] == 0 || o == Os.TETE.ordinal()) raide(p.simple(), seuil, os[o], dos, t, lumiere, surcouche, couleur);
                    else plie(p.fin(), seuil, os[o], pli[o], o, dos, t, lumiere, surcouche, couleur);
                }
                case PAN -> {
                    if (!visible[Os.BUSTE.ordinal()]) continue;
                    boolean calme = cransPan(p.numero());
                    if (calme) raide(p.simple(), seuil, os[Os.BUSTE.ordinal()], dos, t, lumiere, surcouche, couleur);
                    else courbe(loin ? p.simple() : p.fin(), seuil, ArmureForme.PAN_CRANS, dos, t, lumiere, surcouche, couleur);
                }
                case EPAULE -> {
                    if (!visible[Os.BUSTE.ordinal()]) continue;
                    boolean calme = cransEpaule(p.numero());
                    courbe(loin || calme ? p.simple() : p.fin(), seuil, ArmureForme.EPAULE_CRANS, dos, t, lumiere, surcouche, couleur);
                }
            }
        }
    }

    /** Pose les crans d'un pan ; vrai s'il pend tout droit. */
    private boolean cransPan(int pan) {
        int k = pan * PAN;
        float haut = pans[k + HAUT], bas = pans[k + BAS], cote = pans[k + COTE], dy = pans[k + DY], dz = pans[k + DZ];
        if (Math.abs(haut) < 0.01f && Math.abs(bas) < 0.01f && Math.abs(cote) < 0.01f && Math.abs(dy) + Math.abs(dz) < 0.01f) return true;
        Matrix4f buste = os[Os.BUSTE.ordinal()];
        float ceinture = ArmureForme.CEINTURE / 16, genou = ArmureForme.GENOU / 16;
        // la cuisse avancée sort devant la ceinture (course) : le pan part du haut de la cuisse au lieu de s'en écarter peu à peu
        float saillie = pan < Pan.HANCHE_DROITE.ordinal() ? Math.min(1, Math.abs(dz) * 8) : 0;
        for (int i = 0; i < ArmureForme.PAN_CRANS; i++) {
            float w = Math.min(1, i / 3f), g = Math.max(0, i - 3) / 2f;
            // le bord du haut reste à la ceinture (ou remonte dessous), tout le reste part avec la hanche : le premier pixel fait le lien
            Matrix4f m = CRANS[i].set(buste).translate(0, i == 0 ? Math.min(dy, 0) : dy, i == 0 ? 0 : dz);
            if (i == 0) continue;
            w += (1 - w) * saillie;
            m.translate(0, ceinture, 0).rotateX(-haut * w).rotateZ(-cote * w);   // dans cet ordre, un pan levé reste à plat sur la cuisse
            if (g > 0) m.translate(0, genou, 0).rotateX((haut - bas) * g).translate(0, -genou, 0);
            m.translate(0, -ceinture - saillie / 16, 0);
        }
        return false;
    }

    /** Pose les crans d'une épaulière ; vrai si le bras est presque le long du corps. */
    private boolean cransEpaule(int i) {
        Matrix4f buste = os[Os.BUSTE.ordinal()];
        float x = (i == 0 ? -5 : 5) / 16f, y = 2 / 16f;
        Vector3f e = epaule[i];
        float relief = manche[i] ? 0.35f / 16 : 0, dehors = i == 0 ? -relief : relief;
        for (int c = 0; c < ArmureForme.EPAULE_CRANS; c++) {
            float w = c / (ArmureForme.EPAULE_CRANS - 1f);
            Matrix4f m = CRANS[c].set(buste);
            float pb = pli[Os.BUSTE.ordinal()];
            if (pb != 0) Pliure.tourner(m, pb, 6 / 16f);
            float suit = 0.5f + 0.5f * w;
            m.translate(x + dehors + (e.x - x) * suit, y - relief + (e.y - y) * suit - souleve[i] * (1 - w), e.z * suit)
                .rotate(dessus[i].slerp(bras[i], w, Q)).translate(-x, -y, 0);
        }
        return Math.abs(bras[i].w) > Math.cos(RAIDE / 2);
    }

    private static float normale(Matrix4f m) {
        return 1f / (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02());
    }

    /** Une pièce d'un seul tenant. */
    static void raide(Maillage piece, float seuil, Matrix4f m, float dos, VertexConsumer t, int lumiere, int surcouche, int couleur) {
        float a0 = m.m00(), a1 = m.m01(), a2 = m.m02(), b0 = m.m10(), b1 = m.m11(), b2 = m.m12();
        float c0 = m.m20(), c1 = m.m21(), c2 = m.m22(), d0 = m.m30(), d1 = m.m31(), d2 = m.m32(), n = normale(m);
        float[] f = piece.faces;
        for (int k = 0, fin = piece.combien(seuil); k < fin; k += Maillage.FACE) {
            float x = f[k], y = f[k + 1], z = f[k + 2];
            float nx = (a0 * x + b0 * y + c0 * z) * n, ny = (a1 * x + b1 * y + c1 * z) * n, nz = (a2 * x + b2 * y + c2 * z) * n;
            for (int s = k + 4; s < k + Maillage.FACE; s += 6) {
                x = f[s];
                y = f[s + 1];
                z = f[s + 2];
                float px = a0 * x + b0 * y + c0 * z + d0, py = a1 * x + b1 * y + c1 * z + d1, pz = a2 * x + b2 * y + c2 * z + d2;
                if (s == k + 4 && px * nx + py * ny + pz * nz > dos) break;
                t.addVertex(px, py, pz, couleur, f[s + 3], f[s + 4], surcouche, lumiere, nx, ny, nz);
            }
        }
    }

    /** Une pièce pliée avec le coude, le genou ou le buste. */
    private static void plie(Maillage piece, float seuil, Matrix4f m, float pli, int o, float dos, VertexConsumer t, int lumiere, int surcouche, int couleur) {
        boolean buste = o == Os.BUSTE.ordinal();
        PLIURE.regler(pli, (Os.TOUS[o].bras() ? 4 : 6) / 16f, !buste);
        float a0 = m.m00(), a1 = m.m01(), a2 = m.m02(), b0 = m.m10(), b1 = m.m11(), b2 = m.m12();
        float c0 = m.m20(), c1 = m.m21(), c2 = m.m22(), d0 = m.m30(), d1 = m.m31(), d2 = m.m32(), n = normale(m);
        float[] f = piece.faces;
        for (int k = 0, fin = piece.combien(seuil); k < fin; k += Maillage.FACE) {
            float x = f[k], y = f[k + 1], z = f[k + 2];
            if (f[k + 3] != 0) {
                boolean coude = f[k + 3] == ArmureForme.COUDE;
                if (coude && !PLIURE.ouvert(f[k + 6])) continue;
                float ty = PLIURE.normaleY(y, z), tz = PLIURE.normaleZ(y, z), part = coude ? 0.5f / PLIURE.demiCos() : 1;
                y = coude ? (y + ty) * part : ty;
                z = coude ? (z + tz) * part : tz;
            }
            float nx = (a0 * x + b0 * y + c0 * z) * n, ny = (a1 * x + b1 * y + c1 * z) * n, nz = (a2 * x + b2 * y + c2 * z) * n;
            for (int s = k + 4; s < k + Maillage.FACE; s += 6) {
                PLIURE.plier(f[s + 1], f[s + 2], f[s + 5] != 0);
                x = f[s];
                y = PLIURE.y;
                z = PLIURE.z;
                float px = a0 * x + b0 * y + c0 * z + d0, py = a1 * x + b1 * y + c1 * z + d1, pz = a2 * x + b2 * y + c2 * z + d2;
                if (s == k + 4 && px * nx + py * ny + pz * nz > dos) break;
                t.addVertex(px, py, pz, couleur, f[s + 3], f[s + 4], surcouche, lumiere, nx, ny, nz);
            }
        }
    }

    /** Une pièce courbe : chaque sommet est entre deux crans de {@link #CRANS}. */
    private static void courbe(Maillage piece, float seuil, int crans, float dos, VertexConsumer t, int lumiere, int surcouche, int couleur) {
        float n = normale(CRANS[0]);
        float[] f = piece.faces;
        for (int k = 0, fin = piece.combien(seuil); k < fin; k += Maillage.FACE) {
            Matrix4f m = CRANS[Math.round(f[k + 3])];
            float x = f[k], y = f[k + 1], z = f[k + 2];
            float nx = (m.m00() * x + m.m10() * y + m.m20() * z) * n, ny = (m.m01() * x + m.m11() * y + m.m21() * z) * n;
            float nz = (m.m02() * x + m.m12() * y + m.m22() * z) * n;
            for (int s = k + 4; s < k + Maillage.FACE; s += 6) {
                x = f[s];
                y = f[s + 1];
                z = f[s + 2];
                int i = Math.min((int) f[s + 5], crans - 1);
                float w = f[s + 5] - i;
                m = CRANS[i];
                float px = m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), py = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
                float pz = m.m02() * x + m.m12() * y + m.m22() * z + m.m32();
                if (w > 0.001f) {
                    m = CRANS[i + 1];
                    px += w * (m.m00() * x + m.m10() * y + m.m20() * z + m.m30() - px);
                    py += w * (m.m01() * x + m.m11() * y + m.m21() * z + m.m31() - py);
                    pz += w * (m.m02() * x + m.m12() * y + m.m22() * z + m.m32() - pz);
                }
                // la normale d'une pièce courbe n'est qu'approchée : plus de marge avant de la retirer
                if (s == k + 4 && px * nx + py * ny + pz * nz > dos + 0.35f) break;
                t.addVertex(px, py, pz, couleur, f[s + 3], f[s + 4], surcouche, lumiere, nx, ny, nz);
            }
        }
    }

    /** Mémoire des pans d'un joueur : poussés, ils partent tout de suite ; relâchés, ils retombent en douceur. */
    static final class Retard {
        private static final float RETOMBE = 11;
        private final float[] avant = new float[Pan.NOMBRE * PAN];
        long vu;
        private boolean neuf = true;

        void passer(float[] pans) { passer(pans, System.nanoTime()); }

        void passer(float[] pans, long maintenant) {
            float dt = (maintenant - vu) / 1e9f;
            vu = maintenant;
            if (neuf || dt > 0.4f || dt < 0) {
                neuf = false;
                System.arraycopy(pans, 0, avant, 0, pans.length);
                return;
            }
            float part = 1 - (float) Math.exp(-dt * RETOMBE);
            for (Pan p : Pan.values()) {
                int k = p.ordinal() * PAN;
                // +1 : la jambe pousse vers l'avant ; −1 : vers l'arrière ; 0 : pend sur le côté, suit dans les deux sens
                int pousse = p.ordinal() < Pan.ARRIERE.ordinal() ? 1 : p.ordinal() < Pan.HANCHE_DROITE.ordinal() ? -1 : 0;
                for (int j = HAUT; j <= BAS; j++) {
                    float cible = pans[k + j], ici = avant[k + j];
                    if ((cible - ici) * pousse <= 0) cible = ici + (cible - ici) * part;
                    pans[k + j] = avant[k + j] = cible;
                }
            }
        }
    }
}
