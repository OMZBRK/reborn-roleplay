package fr.reborn.console.carte;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** Une image de 256 × 256 blocs, un pixel par bloc, complétée morceau par morceau. */
final class Tuile {

    /** {@code tx} et {@code tz} : coordonnées de bloc divisées par 256, arrondies vers le bas. */
    record Cle(String monde, int tx, int tz) {}

    static final int COTE = 256;

    private final int[] pixels = new int[COTE * COTE];
    /** Des pixels ne sont pas encore sur le disque. */
    boolean modifiee;

    /** @return vrai si l'image a changé */
    boolean poser(Morceau m, int[] morceau) {
        int coin = coin(m);
        boolean change = false;
        for (int de = 0; de < morceau.length; de += Dessin.COTE) {
            int vers = coin + de / Dessin.COTE * COTE;
            if (Arrays.equals(pixels, vers, vers + Dessin.COTE, morceau, de, de + Dessin.COTE)) continue;
            System.arraycopy(morceau, de, pixels, vers, Dessin.COTE);
            change = true;
        }
        modifiee |= change;
        return change;
    }

    /** Première rangée, au nord, de ce morceau. */
    int[] rangee(Morceau m) {
        int coin = coin(m);
        return Arrays.copyOfRange(pixels, coin, coin + Dessin.COTE);
    }

    private static int coin(Morceau m) {
        return (m.z() & 15) * Dessin.COTE * COTE + (m.x() & 15) * Dessin.COTE;
    }

    int pixel(int x, int z) {
        return pixels[z * COTE + x];
    }

    byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(COTE, COTE, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, COTE, COTE, pixels, 0, COTE);
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        // En mémoire : par défaut, ImageIO passe par un fichier temporaire.
        try (MemoryCacheImageOutputStream flux = new MemoryCacheImageOutputStream(octets)) {
            ImageIO.write(image, "png", flux);
        }
        return octets.toByteArray();
    }

    /** Un fichier abîmé donne une tuile vide : elle se complétera de nouveau. */
    static Tuile lire(byte[] png) {
        Tuile t = new Tuile();
        try {
            BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(png)));
            if (image != null && image.getWidth() == COTE && image.getHeight() == COTE) {
                image.getRGB(0, 0, COTE, COTE, t.pixels, 0, COTE);
            }
        } catch (IOException | RuntimeException e) {
            // Rien à sauver.
        }
        return t;
    }
}
