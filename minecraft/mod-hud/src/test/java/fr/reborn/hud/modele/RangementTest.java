package fr.reborn.hud.modele;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** L'image rangée montre exactement les mêmes points que le fichier, et ne mélange jamais deux morceaux en se réduisant. */
class RangementTest {

    private static Cube cube(float[]... faces) {
        float[][] six = new float[6][];
        System.arraycopy(faces, 0, six, 0, faces.length);
        return new Cube(new float[3], new float[]{1, 1, 1}, new float[3], new float[3], 0, six);
    }

    /** Des morceaux serrés dans une image de 64 × 48, certains retournés, un partagé, deux qui se recouvrent. */
    private static List<Cube> cubes() {
        return List.of(cube(new float[]{0, 0, 13, 9, 0}, new float[]{27, 0, 14, 9, 1}, new float[]{28, 9, 41, 0, 2}, new float[]{0, 10, 1, 40, 0}),
            cube(new float[]{0, 0, 13, 9, 0}, new float[]{2, 10, 3, 11, 0}, new float[]{4, 10, 24, 30, 0}, new float[]{20, 25, 40, 47, 0}));
    }

    private static int[] image(int l, int h, long graine) {
        return new Random(graine).ints(l * h).toArray();
    }

    @Test
    void memesPoints() {
        List<Cube> cubes = cubes();
        List<float[]> avant = new ArrayList<>();
        for (Cube c : cubes) for (float[] f : c.faces()) if (f != null) avant.add(f.clone());
        int images = 3;
        Rangement r = Rangement.faire(cubes, 64, 48, images);
        assertEquals(0, r.largeur % Rangement.CASE);
        assertEquals(0, r.hauteur % Rangement.CASE);
        int[] p = image(64, 48 * images, 5), q = r.ranger(p, 64, 48 * images);
        assertEquals(r.largeur * r.hauteur * images, q.length);
        int n = 0;
        for (Cube c : cubes) {
            for (float[] f : c.faces()) {
                if (f == null) continue;
                float[] a = avant.get(n++);
                assertEquals(a[4], f[4], "la rotation ne change pas");
                for (int i = 0; i < images; i++) {
                    for (float s = 0.01f; s < 1; s += 0.049f) {
                        for (float t = 0.01f; t < 1; t += 0.049f) {
                            float au = a[0] + (a[2] - a[0]) * s, av = a[1] + (a[3] - a[1]) * t;
                            if (Math.abs(au - Math.round(au)) < 0.05f || Math.abs(av - Math.round(av)) < 0.05f) continue;   // entre deux points
                            int u = (int) (f[0] + (f[2] - f[0]) * s), v = (int) (f[1] + (f[3] - f[1]) * t);
                            assertEquals(p[((int) av + 48 * i) * 64 + (int) au], q[(v + r.hauteur * i) * r.largeur + u], "face " + (n - 1) + " en " + s + ", " + t);
                        }
                    }
                }
            }
        }
    }

    @Test
    void chacunSesCases() {
        List<Cube> cubes = cubes();
        Rangement r = Rangement.faire(cubes, 64, 48, 1);
        // chaque morceau d'une seule couleur : toute case de 8 × 8 lue par une face doit être unie
        int[] p = new int[64 * 48];
        for (int y = 0; y < 48; y++) for (int x = 0; x < 64; x++) p[y * 64 + x] = y < 10 ? x < 13 ? 1 : x < 27 ? 2 : 3 : x < 1 ? 4 : x < 4 ? 5 : 6;
        int[] q = r.ranger(p, 64, 48);
        for (Cube c : cubes) {
            for (float[] f : c.faces()) {
                if (f == null) continue;
                int x0 = (int) Math.min(f[0], f[2]) / 8, x1 = (int) Math.max(f[0], f[2]) / 8, y0 = (int) Math.min(f[1], f[3]) / 8, y1 = (int) Math.max(f[1], f[3]) / 8;
                for (int cy = y0; cy <= y1; cy++) {
                    for (int cx = x0; cx <= x1; cx++) {
                        int attendu = q[cy * 8 * r.largeur + cx * 8];
                        for (int k = 0; k < 64; k++) assertEquals(attendu, q[(cy * 8 + k / 8) * r.largeur + cx * 8 + k % 8]);
                    }
                }
            }
        }
    }

    @Test
    void imageDUneAutreTaille() {
        List<Cube> cubes = cubes();
        Rangement r = Rangement.faire(cubes, 64, 48, 1);
        int[] p = image(128, 96, 9), q = r.ranger(p, 128, 96);
        float[] f = cubes.get(1).faces()[1];   // un point du fichier : (2, 10), soit (4..5, 20..21) dans l'image double
        assertEquals(p[21 * 128 + 5], q[(int) f[1] * r.largeur + (int) f[0]]);
        assertEquals(Rangement.faire(cubes(), 64, 48, 1), Rangement.faire(cubes(), 64, 48, 1), "deux formes au même dépliage partagent leurs textures");
        assertNotEquals(Rangement.faire(cubes(), 64, 48, 1), Rangement.faire(cubes(), 64, 48, 2));
    }
}
