package fr.reborn.outil.combat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Une animation au format direct du mod ({@code ClipDirect}) : 60 images par seconde, 51 nombres par image. En blocs,
 * y vers le haut, −z devant. Rien n'y dépend d'un squelette.
 */
record Clip(boolean vertical, float[][] poses) {

    static final int LIGNE = 51, FPS = 60;
    /** Où commence chaque valeur : rotation puis position du corps entier, tronc, tête, onze points, déplacement. */
    static final int CORPS = 0, PLACE = 4, TRONC = 7, TETE = 11, TAILLE = 15, COUDE_D = 18, MAIN_D = 21, COUDE_G = 24, MAIN_G = 27,
            GENOU_D = 30, PIED_D = 33, GENOU_G = 36, PIED_G = 39, EPAULE_D = 42, EPAULE_G = 45, DEPLACEMENT = 48;

    static Clip lire(JsonObject o) {
        JsonArray l = o.getAsJsonArray("poses");
        float[][] p = new float[l.size()][LIGNE];
        for (int i = 0; i < p.length; i++) {
            JsonArray v = l.get(i).getAsJsonArray();
            if (v.size() != LIGNE) throw new IllegalArgumentException("image " + i + " : " + v.size() + " valeurs");
            for (int k = 0; k < LIGNE; k++) p[i][k] = v.get(k).getAsFloat();
        }
        return new Clip(o.has("vertical") && o.get("vertical").getAsBoolean(), p);
    }

    JsonObject json() {
        JsonArray l = new JsonArray();
        for (float[] p : poses) {
            JsonArray v = new JsonArray();
            for (float x : p) v.add(Math.round(x * 100000f) / 100000f);
            l.add(v);
        }
        JsonObject o = new JsonObject();
        o.addProperty("vertical", vertical);
        o.add("traits", new JsonArray());
        o.add("poses", l);
        return o;
    }

    float duree() { return (poses.length - 1) / (float) FPS; }

    /** Pose au temps t, bornée aux deux bouts : points mêlés en ligne droite, rotations par le plus court chemin. */
    float[] a(float t) {
        float f = Math.max(0, Math.min(poses.length - 1, t * FPS));
        int i = (int) f, n = Math.min(i + 1, poses.length - 1);
        return meler(poses[i], poses[n], f - i);
    }

    static float[] meler(float[] a, float[] b, float part) {
        float[] r = new float[LIGNE];
        for (int k = 0; k < LIGNE; k++) r[k] = a[k] + (b[k] - a[k]) * part;
        for (int k : new int[] {CORPS, TRONC, TETE}) poser(r, k, rotation(a, k).slerp(rotation(b, k), part));
        return r;
    }

    static Quaternionf rotation(float[] p, int k) { return new Quaternionf(p[k], p[k + 1], p[k + 2], p[k + 3]); }

    static Vector3f point(float[] p, int k) { return new Vector3f(p[k], p[k + 1], p[k + 2]); }

    static void poser(float[] p, int k, Quaternionf q) {
        p[k] = q.x;
        p[k + 1] = q.y;
        p[k + 2] = q.z;
        p[k + 3] = q.w;
    }

    static void poser(float[] p, int k, Vector3f v) {
        p[k] = v.x;
        p[k + 1] = v.y;
        p[k + 2] = v.z;
    }
}
