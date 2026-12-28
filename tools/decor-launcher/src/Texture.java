import java.awt.image.BufferedImage;

/** Une texture carrée en lumière linéaire, avec ses versions réduites (mipmaps). Première image seulement si elle est animée. */
final class Texture {
    final String nom;
    final int cote;
    final float[][] rvb;   // par niveau : 3 valeurs par pixel
    final float[][] alpha; // par niveau
    final boolean opaque;  // aucun pixel transparent
    final boolean translucide; // au moins un pixel à moitié transparent

    Texture(String nom, BufferedImage img) {
        this.nom = nom;
        int c = Math.min(img.getWidth(), img.getHeight());
        cote = c;
        int niveaux = 1;
        for (int k = c; k > 1; k >>= 1) niveaux++;
        rvb = new float[niveaux][];
        alpha = new float[niveaux][];
        rvb[0] = new float[c * c * 3];
        alpha[0] = new float[c * c];
        boolean op = true, tr = false;
        for (int y = 0; y < c; y++) for (int x = 0; x < c; x++) {
            int p = img.getRGB(x, y);
            int a = p >>> 24, i = y * c + x;
            alpha[0][i] = a / 255f;
            if (a < 250) op = false;
            if (a > 25 && a < 230) tr = true;
            rvb[0][i * 3] = lineaire(p >> 16 & 255);
            rvb[0][i * 3 + 1] = lineaire(p >> 8 & 255);
            rvb[0][i * 3 + 2] = lineaire(p & 255);
        }
        opaque = op; translucide = tr;
        for (int n = 1; n < niveaux; n++) {
            int d = c >> n, e = d * 2;
            rvb[n] = new float[d * d * 3];
            alpha[n] = new float[d * d];
            for (int y = 0; y < d; y++) for (int x = 0; x < d; x++) {
                float sa = 0, r = 0, v = 0, b = 0;
                for (int k = 0; k < 4; k++) {
                    int i = (y * 2 + (k >> 1)) * e + x * 2 + (k & 1);
                    float a = alpha[n - 1][i];
                    sa += a;
                    r += a * rvb[n - 1][i * 3]; v += a * rvb[n - 1][i * 3 + 1]; b += a * rvb[n - 1][i * 3 + 2];
                }
                int i = y * d + x;
                alpha[n][i] = sa / 4;
                if (sa > 0) { rvb[n][i * 3] = r / sa; rvb[n][i * 3 + 1] = v / sa; rvb[n][i * 3 + 2] = b / sa; }
            }
        }
    }

    static float lineaire(int c) {
        float s = c / 255f;
        return s <= 0.04045f ? s / 12.92f : (float) Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
