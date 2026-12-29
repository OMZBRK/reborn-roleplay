package fr.reborn.hud.modele;

import org.joml.Matrix4f;

/**
 * Pliure d'un coude, d'un genou ou du buste : la même déformation que celle de Bendable Cuboids 2.2.0 sur le cube du joueur
 * ({@code BendUtil.getBend}), sommet par sommet, sans rien créer. Comme elle, les côtés sont découpés en colonnes
 * ({@link #COLONNES}) : au-delà de 90° le coin du coude est carré, et la peau y dépasserait d'une face tendue de biais. Les pièces d'armure sont plus loin de l'os que la peau :
 * dehors, l'angle s'écarte d'autant ; dedans, elles s'arrêtent sur le même plan que lui. {@code PliureTest} compare les deux.
 *
 * <p>Repère de l'os, en blocs. Une instance sert à toutes les armures, sur le fil de rendu.
 */
final class Pliure {

    /** Un membre et le buste font 12 px de haut, 4 d'épaisseur ; la bibliothèque plie sur 2 px de part et d'autre. */
    static final float JOINT = 2 / 16f, DEMI_HAUTEUR = 6 / 16f, DEMI_EPAISSEUR = 2 / 16f;
    static final float[] COLONNES = {-DEMI_EPAISSEUR, -DEMI_EPAISSEUR / 2, 0, DEMI_EPAISSEUR / 2, DEMI_EPAISSEUR};
    private static final float RIEN = 0.001f / 16;

    /** Résultat de {@link #plier}. */
    float y, z;

    private float pivotY, sens, dehors, tan, sin, cos, tourneSin, tourneCos, coin, bordCoin, glisse;
    private boolean carre;

    /**
     * @param pli    angle, en radians (celui du cube du joueur)
     * @param pivotY milieu du cube
     * @param membre vrai pour un bras ou une jambe (le bas tourne), faux pour le buste (le haut tourne)
     */
    void regler(float pli, float pivotY, boolean membre) {
        this.pivotY = pivotY;
        double tour = pli - 2 * Math.PI * Math.floor((pli + Math.PI) / (2 * Math.PI));
        double angle = Math.abs(tour);
        tan = (float) Math.tan(angle / 2);
        sin = (float) Math.sin(angle);
        cos = (float) Math.cos(angle);
        tourneSin = (float) Math.sin(pli);
        tourneCos = (float) Math.cos(pli);
        carre = angle > Math.PI / 2;
        coin = carre ? DEMI_EPAISSEUR * sin : tan * DEMI_EPAISSEUR;
        bordCoin = carre ? coin / tan : DEMI_EPAISSEUR * (float) (0.5 + angle / Math.PI);
        float avance = (float) Math.clamp((angle - Math.PI / 2) / (Math.PI / 6), 0.0, 1.0);
        glisse = avance * avance * (3 - 2 * avance);
        sens = membre ? 1 : -1;
        dehors = (tour < 0 ? -1 : 1) * sens;
    }

    /** Coin extérieur d'un point à {@code loin} de l'axe : celui de la peau, plus ce qui dépasse. */
    private float coin(float loin) {
        if (loin <= DEMI_EPAISSEUR) return Math.min(tan * loin, coin);
        return carre ? coin + loin - DEMI_EPAISSEUR : tan * loin;
    }

    /** @param tourne ce sommet est du côté qui tourne ; au milieu, les deux côtés ont chacun leur sommet */
    void plier(float y, float z, boolean tourne) {
        float along = sens * (y - pivotY), nz = z;
        if (Math.abs(along) < JOINT - RIEN) {
            float depth = dehors * z, onglet = tan * depth;
            if (depth > 0 && (tourne ? along < onglet : along > -onglet)) {   // dedans : tout s'arrête sur le plan du milieu
                float replie = Math.min(depth, JOINT / tan);
                y = pivotY + sens * tan * replie * (tourne ? 1 : -1);
                nz = dehors * replie;
            } else if (depth <= 0 && (tourne ? along < 0.02f / 16 : along > -RIEN)) {   // dehors : le coin
                float loin = -depth, demi = DEMI_EPAISSEUR / 2;
                if (loin > RIEN && loin < DEMI_EPAISSEUR - RIEN) {   // la colonne du milieu se place au début du coin
                    loin = loin < demi ? loin * bordCoin / demi : bordCoin + (loin - demi) * (DEMI_EPAISSEUR - bordCoin) / demi;
                    nz = -dehors * loin;
                }
                if (!tourne) {
                    y = pivotY + sens * coin(loin);
                } else {
                    float bout = -tan * loin;
                    float fin = carre ? Math.max(bout, ((loin <= DEMI_EPAISSEUR ? coin : coin(loin)) - loin * sin) / cos) : bout;
                    y = pivotY + sens * (glisse * fin + (1 - glisse) * bout);
                }
            }
        }
        if (tourne) {
            float dy = y - pivotY;
            this.y = pivotY + dy * tourneCos - nz * tourneSin;
            this.z = dy * tourneSin + nz * tourneCos;
        } else {
            this.y = y;
            this.z = nz;
        }
    }

    /** Plié au-delà de 90°, le côté du dehors s'ouvre entre les deux moitiés. */
    boolean ouvert(float z) { return carre && dehors * z < 0; }

    /** Cosinus de la moitié de l'angle : la longueur de la moyenne d'une normale et de sa tournée. */
    float demiCos() { return Math.max(0.1f, (float) Math.sqrt((1 + tourneCos) / 2)); }

    float normaleY(float y, float z) { return y * tourneCos - z * tourneSin; }

    float normaleZ(float y, float z) { return y * tourneSin + z * tourneCos; }

    /** Ajoute à {@code m} la rotation de la moitié qui tourne. */
    static Matrix4f tourner(Matrix4f m, float pli, float pivotY) {
        return m.translate(0, pivotY, 0).rotateX(pli).translate(0, -pivotY, 0);
    }
}
