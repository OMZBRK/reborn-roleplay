package fr.reborn.hud.modele;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Un cube d'une forme, tel que le fichier le donne (unités du modèle, 16 = un bloc). Sert seulement au chargement.
 *
 * @param faces six cases dans l'ordre de {@link #FACES} : {@code {u0, v0, u1, v1, quarts de tour}}, ou null si la face n'existe pas
 */
record Cube(float[] de, float[] a, float[] pivot, float[] rotation, int lumiere, float[][] faces) {

    static final String[] FACES = {"nord", "sud", "est", "ouest", "haut", "bas"};
    static final int NORD = 0, SUD = 1, EST = 2, OUEST = 3, HAUT = 4, BAS = 5;

    /** Pour chaque face et chaque coin : 1 = grand côté en x, y, z. Même ordre que {@code FaceInfo} du jeu. */
    private static final int[][] COINS = {
        {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0}, {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1}, {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0},
        {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1}, {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}};

    boolean tourne() { return rotation[0] != 0 || rotation[1] != 0 || rotation[2] != 0; }

    /** La rotation libre de Blockbench : autour du pivot, ordre ZYX. */
    Matrix4f matrice() {
        Matrix4f m = new Matrix4f();
        if (!tourne()) return m;
        return m.translation(pivot[0], pivot[1], pivot[2])
            .rotateZYX((float) Math.toRadians(rotation[2]), (float) Math.toRadians(rotation[1]), (float) Math.toRadians(rotation[0]))
            .translate(-pivot[0], -pivot[1], -pivot[2]);
    }

    /** Plus grande arête : ce qui reste visible de loin. */
    float taille() { return Math.max(a[0] - de[0], Math.max(a[1] - de[1], a[2] - de[2])); }

    Vector3f centre() {
        return matrice().transformPosition(new Vector3f((de[0] + a[0]) / 2, (de[1] + a[1]) / 2, (de[2] + a[2]) / 2));
    }

    /** Quatre coins {@code x, y, z, u, v}, dans le sens inverse des aiguilles d'une montre vu de dehors ; UV du fichier. */
    float[] coins(int face, Matrix4f m) {
        float[] uv = faces[face], r = new float[20];
        int[] c = COINS[face];
        Vector3f p = new Vector3f();
        for (int i = 0; i < 4; i++) {
            m.transformPosition(c[i * 3] == 1 ? a[0] : de[0], c[i * 3 + 1] == 1 ? a[1] : de[1], c[i * 3 + 2] == 1 ? a[2] : de[2], p);
            int k = i + (int) uv[4] & 3;
            r[i * 5] = p.x;
            r[i * 5 + 1] = p.y;
            r[i * 5 + 2] = p.z;
            r[i * 5 + 3] = k < 2 ? uv[0] : uv[2];
            r[i * 5 + 4] = k == 0 || k == 3 ? uv[1] : uv[3];
        }
        return r;
    }

    /** Vrai si le point est dans le cube agrandi de {@code marge}. */
    boolean contient(Vector3f p, Matrix4f inverse, float marge) {
        Vector3f q = inverse.transformPosition(p, new Vector3f());
        return q.x > de[0] - marge && q.x < a[0] + marge && q.y > de[1] - marge && q.y < a[1] + marge
            && q.z > de[2] - marge && q.z < a[2] + marge;
    }
}
