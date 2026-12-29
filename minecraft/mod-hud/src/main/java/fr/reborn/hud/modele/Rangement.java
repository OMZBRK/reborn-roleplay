package fr.reborn.hud.modele;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Où vont les morceaux d'une image, pour qu'elle reste propre de loin. Dans les fichiers reçus, les morceaux se touchent
 * presque : réduite, l'image mélangerait un morceau et son voisin, et des traits apparaîtraient sur les arêtes. Ici chacun a ses
 * propres cases de {@value #CASE} px, son bord étiré jusqu'au bout de la dernière : réduite huit fois, l'image ne mélange
 * toujours rien. La place prise est la même, les trous du fichier compensent.
 *
 * <p>Calculé une fois par forme ; ses couleurs et ses images d'animation le partagent.
 */
final class Rangement {

    static final int CASE = 8;
    /** Une face s'arrête un rien avant le bord de son morceau : l'arrondi de la carte graphique ne lit jamais le voisin. */
    private static final float RETRAIT = 1 / 32f;
    private static final int M = 6;

    /** Taille d'une image rangée, et images empilées. */
    final int largeur, hauteur, images;
    /** Taille annoncée par la forme pour une image du fichier. */
    private final int uvL, uvH;
    /** Par morceau : coin et taille dans le fichier, puis coin dans l'image rangée. */
    private final int[] morceaux;

    private Rangement(int uvL, int uvH, int images, int largeur, int hauteur, int[] morceaux) {
        this.uvL = uvL;
        this.uvH = uvH;
        this.images = images;
        this.largeur = largeur;
        this.hauteur = hauteur;
        this.morceaux = morceaux;
    }

    @Override
    public boolean equals(Object o) {
        return o == this || o instanceof Rangement r && r.uvL == uvL && r.uvH == uvH && r.images == images && Arrays.equals(r.morceaux, morceaux);
    }

    @Override
    public int hashCode() { return morceaux.length * 31 + largeur * 7 + hauteur; }

    /** Range les morceaux de ces cubes et réécrit leurs UV, désormais en pixels de l'image rangée. */
    static Rangement faire(List<Cube> cubes, int uvL, int uvH, int images) {
        List<int[]> rects = morceaux(cubes);
        long aire = 0;
        int large = CASE;
        for (int[] r : rects) {
            aire += (long) cases(r[2] - r[0]) * cases(r[3] - r[1]);
            large = Math.max(large, cases(r[2] - r[0]));
        }
        large = Math.max(large, cases((int) Math.ceil(Math.sqrt(aire * (double) images))));   // pile d'images à peu près carrée
        rects.sort(Comparator.<int[]>comparingInt(r -> r[1] - r[3]).thenComparingInt(r -> r[0] - r[2]).thenComparingInt(r -> r[1]).thenComparingInt(r -> r[0]));
        int[] m = new int[rects.size() * M];
        int x = 0, y = 0, rang = 0;
        for (int i = 0; i < rects.size(); i++) {
            int[] r = rects.get(i);
            int l = cases(r[2] - r[0]), h = cases(r[3] - r[1]);
            if (x + l > large) {
                x = 0;
                y += rang;
                rang = 0;
            }
            rang = Math.max(rang, h);
            System.arraycopy(new int[]{r[0], r[1], r[2] - r[0], r[3] - r[1], x, y}, 0, m, i * M, M);
            x += l;
        }
        Rangement tout = new Rangement(uvL, uvH, images, large, y + rang, m);
        for (Cube c : cubes) for (float[] f : c.faces()) if (f != null) tout.replacer(f);
        return tout;
    }

    private static int cases(int v) { return (v + CASE - 1) / CASE * CASE; }

    /** Les rectangles d'image utilisés, sans doublon ; deux qui se recouvrent n'en font qu'un. */
    private static List<int[]> morceaux(List<Cube> cubes) {
        Set<List<Integer>> vus = new HashSet<>();
        List<int[]> rects = new ArrayList<>();
        for (Cube c : cubes) {
            for (float[] f : c.faces()) {
                if (f == null) continue;
                int[] r = rectangle(f);
                if (vus.add(List.of(r[0], r[1], r[2], r[3]))) rects.add(r);
            }
        }
        for (boolean change = true; change; ) {
            change = false;
            List<int[]> suite = new ArrayList<>(rects.size());
            for (int[] r : rects) {
                int[] touche = null;
                for (int[] s : suite) {
                    if (r[0] < s[2] && s[0] < r[2] && r[1] < s[3] && s[1] < r[3]) {
                        touche = s;
                        break;
                    }
                }
                if (touche == null) {
                    suite.add(r.clone());
                    continue;
                }
                touche[0] = Math.min(touche[0], r[0]);
                touche[1] = Math.min(touche[1], r[1]);
                touche[2] = Math.max(touche[2], r[2]);
                touche[3] = Math.max(touche[3], r[3]);
                change = true;
            }
            rects = suite;
        }
        return rects;
    }

    private static int[] rectangle(float[] f) {
        int x0 = (int) Math.floor(Math.min(f[0], f[2]) + 1e-3f), y0 = (int) Math.floor(Math.min(f[1], f[3]) + 1e-3f);
        return new int[]{x0, y0, Math.max(x0 + 1, (int) Math.ceil(Math.max(f[0], f[2]) - 1e-3f)), Math.max(y0 + 1, (int) Math.ceil(Math.max(f[1], f[3]) - 1e-3f))};
    }

    private void replacer(float[] f) {
        int[] r = rectangle(f);
        for (int i = 0; i < morceaux.length; i += M) {
            int x = morceaux[i], y = morceaux[i + 1];
            if (r[0] < x || r[1] < y || r[2] > x + morceaux[i + 2] || r[3] > y + morceaux[i + 3]) continue;
            for (int k = 0; k < 2; k++) {
                float a = f[k] - morceaux[i + k] + morceaux[i + 4 + k], b = f[k + 2] - morceaux[i + k] + morceaux[i + 4 + k];
                float retrait = Math.min(RETRAIT, Math.abs(b - a) / 4) * Math.signum(b - a);
                f[k] = a + retrait;
                f[k + 2] = b - retrait;
            }
            return;
        }
    }

    /**
     * L'image rangée : {@code largeur} × {@code hauteur * images} points.
     *
     * @param p image du fichier. Si elle n'a pas la taille annoncée, elle y est ramenée au point le plus proche.
     */
    int[] ranger(int[] p, int l, int h) {
        int[] r = new int[largeur * hauteur * images];
        int hImage = h / images;
        for (int n = 0; n < images; n++) {
            for (int i = 0; i < morceaux.length; i += M) {
                int ml = morceaux[i + 2], mh = morceaux[i + 3], cl = cases(ml), ch = cases(mh);
                for (int y = 0; y < ch; y++) {
                    int de = lire(morceaux[i + 1] + Math.min(y, mh - 1), hImage, uvH) + n * hImage;
                    int vers = (n * hauteur + morceaux[i + 5] + y) * largeur + morceaux[i + 4];
                    for (int x = 0; x < cl; x++) r[vers + x] = p[de * l + lire(morceaux[i] + Math.min(x, ml - 1), l, uvL)];
                }
            }
        }
        return r;
    }

    private static int lire(int v, int vrai, int annonce) {
        return Math.clamp(vrai == annonce ? v : (long) ((v + 0.5) * vrai / annonce), 0, vrai - 1);
    }
}
