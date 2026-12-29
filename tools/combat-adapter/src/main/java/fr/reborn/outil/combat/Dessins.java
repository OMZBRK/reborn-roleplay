package fr.reborn.outil.combat;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Images réduites ou redessinées au passage. Les signes sont les nôtres : des points et des barres, aucun caractère. */
final class Dessins {

    private static final double TOUR = 2 * Math.PI;

    private Dessins() { }

    /**
     * Le signe du sol des 64 Poings, à la place des caractères : huit points autour d'un centre. Il y en a huit autour du
     * champ, soit les soixante-quatre points visés. Même signature que la fonction du développeur ({@code q} de 0 à 1).
     */
    static final String SIGNE = """
            float glyphe(int k, vec2 q) {                                    // huit points autour d'un centre
                vec2 c = abs(q - 0.5); float r = length(c);
                if (c.y > c.x) c = c.yx;
                return max(smoothstep(0.090, 0.060, length(c - vec2(0.342, 0.142))), smoothstep(0.135, 0.105, r));
            }
            """;

    /**
     * Moitié en largeur et en hauteur. Chaque canal est une donnée du shader, l'opacité comprise : ils sont moyennés
     * séparément, sans pondérer la couleur par l'opacité.
     */
    static byte[] moitie(byte[] png) throws IOException {
        BufferedImage im = lire(png);
        int l = im.getWidth(), h = im.getHeight(), c = im.getRaster().getNumBands();
        if (l % 2 != 0 || h % 2 != 0 || c != 4) throw new IOException("image " + l + " x " + h + ", " + c + " canaux");
        BufferedImage r = new BufferedImage(l / 2, h / 2, BufferedImage.TYPE_4BYTE_ABGR);
        WritableRaster sortie = r.getRaster();
        int[] deux = new int[l * 2 * c], ligne = new int[l / 2 * c];
        for (int y = 0; y < h; y += 2) {
            im.getRaster().getPixels(0, y, l, 2, deux);
            for (int x = 0; x < l / 2; x++) for (int k = 0; k < c; k++) {
                int a = (2 * x) * c + k, b = a + l * c;
                ligne[x * c + k] = (deux[a] + deux[a + c] + deux[b] + deux[b + c] + 2) / 4;
            }
            sortie.setPixels(0, y / 2, l / 2, 1, ligne);
        }
        return ecrire(r);
    }

    /** La même chose pour la texture d'un objet : la couleur ne compte que là où il y a de la matière, et le contour reste franc. */
    static byte[] moitieObjet(byte[] png) throws IOException {
        BufferedImage im = lire(png), r = new BufferedImage(im.getWidth() / 2, im.getHeight() / 2, BufferedImage.TYPE_4BYTE_ABGR);
        for (int y = 0; y < r.getHeight(); y++) for (int x = 0; x < r.getWidth(); x++) {
            int[] s = new int[4];
            boolean franc = true;
            for (int k = 0; k < 4; k++) {
                int c = im.getRGB(2 * x + k % 2, 2 * y + k / 2), a = c >>> 24;
                franc &= a == 0 || a == 255;
                s[3] += a;
                for (int q = 0; q < 3; q++) s[q] += (c >> 8 * q & 255) * a;
            }
            int a = franc ? s[3] >= 2 * 255 ? 255 : 0 : (s[3] + 2) / 4, argb = a << 24;
            if (a > 0) for (int q = 0; q < 3; q++) argb |= (s[q] + s[3] / 2) / s[3] << 8 * q;
            r.setRGB(x, y, argb);
        }
        return ecrire(r);
    }

    /** Largeur lue dans l'en-tête du PNG, sans décoder l'image. */
    static int largeur(byte[] png) { return java.nio.ByteBuffer.wrap(png).getInt(16); }

    static BufferedImage lire(byte[] png) throws IOException {
        ImageIO.setUseCache(false);
        BufferedImage im = ImageIO.read(new ByteArrayInputStream(png));
        if (im == null) throw new IOException("image illisible");
        return im;
    }

    private static byte[] ecrire(BufferedImage im) throws IOException {
        ImageWriter w = ImageIO.getImageWritersByFormatName("png").next();
        ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(0);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (var s = ImageIO.createImageOutputStream(o)) {
            w.setOutput(s);
            w.write(null, new IIOImage(im, null, null), p);
        } finally {
            w.dispose();
        }
        return o.toByteArray();
    }

    /** Icône des 64 Poings : le champ vu de biais, sur le fond sombre taché des autres icônes. En petit, moins de traits. */
    static byte[] champDes64(int taille) throws IOException {
        boolean petit = taille <= 64;
        int fin = 4;
        double[] trait = new double[taille * taille], blanc = new double[taille * taille], sol = new double[taille * taille];
        for (int y = 0; y < taille; y++) for (int x = 0; x < taille; x++) {
            for (int e = 0; e < fin * fin; e++) {
                double u = (x + (e % fin + 0.5) / fin) / taille * 2 - 1, v = (y + (e / fin + 0.5) / fin) / taille * 2 - 1;
                double loin = 1 + 0.20 * v, px = u / 0.97 / loin, py = (v - 0.03) / 0.74 / loin, r = Math.hypot(px, py + 0.20);
                double c = champ(px, py + 0.20, petit) / (fin * fin);
                trait[y * taille + x] += c;
                if (r < coeur(petit)) blanc[y * taille + x] += c;
                if (r < 1) sol[y * taille + x] += 1.0 / (fin * fin);
            }
        }
        double[] halo = flou(trait, taille, taille / 26.0);
        BufferedImage im = new BufferedImage(taille, taille, BufferedImage.TYPE_4BYTE_ABGR);
        for (int y = 0; y < taille; y++) for (int x = 0; x < taille; x++) {
            double u = (x + 0.5) / taille, v = (y + 0.5) / taille, t = trait[y * taille + x], h = Math.min(1, halo[y * taille + x] * 1.3);
            double tache = pas(0.40, 0.56, 0.6 * bruit(u * 5 + 3, v * 5 + 8) + 0.4 * bruit(u * 12 + 40, v * 12)) * pas(1.25, 0.55, Math.hypot(u * 2 - 1, v * 2 - 1));
            int argb = 0xFF;
            double[] fond = {13, 19, 24}, encre = {24, 104, 74}, nuit = {3, 16, 11}, lueur = {24, 170, 104}, clair = {72, 238, 150};
            for (int k = 0; k < 3; k++) {
                double c = fond[k] + (encre[k] - fond[k]) * tache;
                c += (nuit[k] - c) * sol[y * taille + x] * 0.9;
                c += (lueur[k] - c) * h * 0.5;
                c += (clair[k] + (240 - clair[k]) * Math.min(1, blanc[y * taille + x] / Math.max(t, 0.01)) - c) * t;
                argb = argb << 8 | (int) Math.round(Math.max(0, Math.min(255, c)));
            }
            im.setRGB(x, y, argb);
        }
        return ecrire(im);
    }

    private static double coeur(boolean petit) { return petit ? 0.36 : 0.25; }

    /** Présence d'un trait en un point du champ, de rayon 1 : cercles, deux moitiés au centre, barres et points autour. */
    private static double champ(double x, double y, boolean petit) {
        double r = Math.hypot(x, y), coeur = coeur(petit);
        if (r > 1.02) return 0;
        for (double cercle : petit ? new double[] {0.47, 0.95} : new double[] {0.305, 0.545, 0.83, 0.965}) {
            if (Math.abs(r - cercle) < (petit ? 0.035 : 0.014)) return 1;
        }
        if (r < coeur) return moities(x / coeur, y / coeur) ? 1 : 0;
        if (petit) return signe(x, y, 8, 0.71, 0.24, 0.16, false) ? 1 : 0;
        return signe(x, y, 8, 0.425, 0.080, 0.070, false) || signe(x, y, 16, 0.69, 0.105, 0.095, true) ? 1 : 0;
    }

    /** Un signe tous les {@code nb}es de tour, tourné vers le centre ; un sur deux est un rond de huit points si {@code points}. */
    private static boolean signe(double x, double y, int nb, double rayon, double large, double haut, boolean points) {
        double a = Math.atan2(x, -y), rang = Math.floor(a / TOUR * nb + 0.5), ecart = a - rang * TOUR / nb, r = Math.hypot(x, y);
        double u = Math.sin(ecart) * r / large, v = (rayon - Math.cos(ecart) * r) / haut;
        int k = Math.floorMod((int) rang, nb);
        if (points) {
            if (k % 2 == 1) {
                double q = Math.hypot(u, v), b = Math.atan2(v, u), d = b - TOUR / 8 * Math.floor(b / (TOUR / 8) + 0.5);
                return q < 0.30 || Math.hypot(Math.cos(d) * q - 0.86, Math.sin(d) * q) < 0.21;
            }
            k /= 2;
        }
        if (Math.abs(u) > 1 || Math.abs(v) >= 1) return false;
        int barre = (int) ((v + 1) * 1.5);
        boolean pleine = (k >> barre & 1) == 0;
        return Math.abs((v + 1) * 1.5 - barre - 0.5) < 0.30 && (pleine || Math.abs(u) > 0.16);
    }

    /** Un disque partagé en deux gouttes. */
    private static boolean moities(double x, double y) {
        double c = Math.cos(0.55), s = Math.sin(0.55), u = c * x - s * y, v = s * x + c * y;
        double haut = Math.hypot(u, v - 0.5), bas = Math.hypot(u, v + 0.5);
        if (haut < 0.16) return false;
        if (bas < 0.16) return true;
        return haut < 0.5 || bas >= 0.5 && u > 0;
    }

    private static double[] flou(double[] v, int n, double rayon) {
        int p = (int) Math.ceil(rayon * 3);
        double[] a = v, b = null;
        for (int sens = 0; sens < 2; sens++) {
            b = new double[n * n];
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                double s = 0, t = 0;
                for (int d = -p; d <= p; d++) {
                    int i = sens == 0 ? x + d : x, k = sens == 0 ? y : y + d;
                    double w = Math.exp(-d * d / (2 * rayon * rayon));
                    t += w;
                    if (i >= 0 && k >= 0 && i < n && k < n) s += w * a[k * n + i];
                }
                b[y * n + x] = s / t;
            }
            a = b;
        }
        return b;
    }

    private static double pas(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static double bruit(double x, double y) {
        double i = Math.floor(x), k = Math.floor(y), u = pas(0, 1, x - i), v = pas(0, 1, y - k);
        double h = hasard(i, k) + (hasard(i + 1, k) - hasard(i, k)) * u, b = hasard(i, k + 1) + (hasard(i + 1, k + 1) - hasard(i, k + 1)) * u;
        return h + (b - h) * v;
    }

    private static double hasard(double x, double y) {
        double s = Math.sin(x * 127.1 + y * 311.7) * 43758.5453;
        return s - Math.floor(s);
    }
}
