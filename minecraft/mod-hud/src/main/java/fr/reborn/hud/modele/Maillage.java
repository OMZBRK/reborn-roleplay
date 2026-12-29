package fr.reborn.hud.modele;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Des faces calculées une fois au chargement, en blocs, rangées de la plus grosse pièce à la plus petite : de loin, on
 * s'arrête quand les suivantes feraient moins d'un pixel ({@link #combien}).
 *
 * <p>Une face tient en {@value #FACE} nombres : la normale, un réglage de face, puis quatre sommets {@code x, y, z, u, v, s}.
 * Le réglage de face est la lumière propre (objet), la moitié tournée d'un membre plié, ou la hauteur sur un pan.
 */
final class Maillage {

    static final int FACE = 28;
    static final Maillage VIDE = new Maillage(new float[0], new float[0]);

    final float[] faces;
    private final float[] tailles;

    private Maillage(float[] faces, float[] tailles) {
        this.faces = faces;
        this.tailles = tailles;
    }

    int nombre() { return tailles.length; }

    /** Longueur utile de {@link #faces} quand tout ce qui est plus petit que {@code seuil} blocs ne se voit pas. */
    int combien(float seuil) {
        int bas = 0, haut = tailles.length;
        if (haut == 0 || tailles[haut - 1] >= seuil) return faces.length;
        while (bas < haut) {
            int m = bas + haut >>> 1;
            if (tailles[m] >= seuil) bas = m + 1;
            else haut = m;
        }
        return bas * FACE;
    }

    /** Assemble les faces, puis les trie. */
    static final class Atelier {
        private record Une(float taille, float[] face) {}

        private final List<Une> tout = new ArrayList<>();

        void ajouter(float taille, float[] face) { tout.add(new Une(taille, face)); }

        boolean vide() { return tout.isEmpty(); }

        Maillage finir() {
            if (tout.isEmpty()) return VIDE;
            tout.sort(Comparator.comparingDouble(u -> -u.taille));   // tri stable : l'ordre du fichier reste à taille égale
            float[] faces = new float[tout.size() * FACE], tailles = new float[tout.size()];
            for (int i = 0; i < tailles.length; i++) {
                System.arraycopy(tout.get(i).face, 0, faces, i * FACE, FACE);
                tailles[i] = tout.get(i).taille;
            }
            return new Maillage(faces, tailles);
        }
    }

    /** Normale d'un quadrilatère plan ; null si la face est réduite à un trait. */
    static Vector3f normale(float[] p, int pas) {
        Vector3f a = new Vector3f(p[2 * pas] - p[0], p[2 * pas + 1] - p[1], p[2 * pas + 2] - p[2]);
        Vector3f b = new Vector3f(p[3 * pas] - p[pas], p[3 * pas + 1] - p[pas + 1], p[3 * pas + 2] - p[pas + 2]);
        Vector3f n = a.cross(b);
        float l = n.length();
        return l < 1e-7f ? null : n.div(l);
    }

    /** L'axe le plus proche : c'est lui que le jeu donne à la lumière pour une face d'objet. */
    static Vector3f axe(Vector3f n) {
        float x = Math.abs(n.x), y = Math.abs(n.y), z = Math.abs(n.z);
        if (y >= x && y >= z) return new Vector3f(0, Math.signum(n.y), 0);
        return z >= x ? new Vector3f(0, 0, Math.signum(n.z)) : new Vector3f(Math.signum(n.x), 0, 0);
    }

    /** Toutes les faces d'une forme, comme un objet ordinaire : espace du jeu, un bloc = 16 unités. */
    static Maillage objet(List<Cube> cubes, float uvL, float uvH) {
        Atelier t = new Atelier();
        for (Cube c : cubes) {
            Matrix4f m = c.matrice();
            for (int f = 0; f < 6; f++) {
                if (c.faces()[f] == null) continue;
                float[] p = c.coins(f, m);
                Vector3f n = normale(p, 5);
                if (n == null) continue;
                n = axe(n);
                float[] face = new float[FACE];
                face[0] = n.x;
                face[1] = n.y;
                face[2] = n.z;
                face[3] = c.lumiere();
                for (int s = 0; s < 4; s++) sommet(face, s, p[s * 5] / 16, p[s * 5 + 1] / 16, p[s * 5 + 2] / 16, p[s * 5 + 3] / uvL, p[s * 5 + 4] / uvH, 0);
                t.ajouter(c.taille() / 16, face);
            }
        }
        return t.finir();
    }

    static void sommet(float[] face, int i, float x, float y, float z, float u, float v, float s) {
        int k = 4 + i * 6;
        face[k] = x;
        face[k + 1] = y;
        face[k + 2] = z;
        face[k + 3] = u;
        face[k + 4] = v;
        face[k + 5] = s;
    }
}
