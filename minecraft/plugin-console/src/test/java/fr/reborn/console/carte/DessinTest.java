package fr.reborn.console.carte;

import org.junit.jupiter.api.Test;

import java.util.function.IntBinaryOperator;

import static fr.reborn.console.carte.Dessin.EAU;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Couleur et relief d'un morceau, sans serveur. */
class DessinTest {

    static final int HERBE = 0x7FB238;
    private static final int FLEUR = 0x007C00;
    /** Rien n'est encore dessiné sur la première rangée. */
    private static final int[] VIDE = new int[16];

    /** Un sol d'herbe à la hauteur donnée, de l'air au-dessus. Chaque essai change ce qui l'intéresse. */
    static class Sol implements Dessin.Colonnes {
        private final IntBinaryOperator hauteur;

        Sol(IntBinaryOperator hauteur) {
            this.hauteur = hauteur;
        }

        @Override
        public int bas() {
            return -64;
        }

        @Override
        public int haut() {
            return 320;
        }

        @Override
        public int sommet(int x, int z) {
            return hauteur.applyAsInt(x, z);
        }

        @Override
        public int couleur(int x, int y, int z) {
            assertTrue(y >= bas() && y < haut(), "lecture hors du monde : " + y);
            return y <= sommet(x, z) ? HERBE : 0;
        }
    }

    private static int clair(int couleur, int clarte) {
        return 0xFF << 24 | (couleur >> 16 & 255) * clarte / 255 << 16 | (couleur >> 8 & 255) * clarte / 255 << 8
                | (couleur & 255) * clarte / 255;
    }

    private static int pixel(int[] pixels, int x, int z) {
        return pixels[z * 16 + x];
    }

    @Test
    void leReliefSeLitSurLeVoisinDuNord() {
        // Plat, une marche qui monte en z = 5, une qui descend en z = 9.
        int[] p = Dessin.pixels(new Sol((x, z) -> z < 5 ? 70 : z < 9 ? 71 : 60), null, VIDE);
        assertEquals(clair(HERBE, 220), pixel(p, 3, 4));
        assertEquals(clair(HERBE, 255), pixel(p, 3, 5));
        assertEquals(clair(HERBE, 220), pixel(p, 3, 6));
        assertEquals(clair(HERBE, 180), pixel(p, 3, 9));
    }

    @Test
    void premiereRangeeSelonLeMorceauDuNord() {
        Sol plat = new Sol((x, z) -> 70);
        int[] nord = Dessin.bordSud(new Sol((x, z) -> z < 15 ? 0 : x < 8 ? 75 : 65));
        int[] p = Dessin.pixels(plat, nord, VIDE);
        assertEquals(clair(HERBE, 180), pixel(p, 0, 0));
        assertEquals(clair(HERBE, 255), pixel(p, 8, 0));
        assertEquals(clair(HERBE, 220), pixel(p, 8, 1));
        // Voisin inconnu : la pente continue, sans ligne au bord.
        assertEquals(clair(HERBE, 220), pixel(Dessin.pixels(plat, null, VIDE), 0, 0));
        assertEquals(clair(HERBE, 255), pixel(Dessin.pixels(new Sol((x, z) -> 70 + z), null, VIDE), 0, 0));
    }

    @Test
    void premiereRangeeGardeeSansLeMorceauDuNord() {
        // Montée connue en x = 0, herbe devenue fleur en x = 1.
        int[] avant = new int[16];
        avant[0] = clair(HERBE, 255);
        avant[1] = clair(HERBE, 255);
        Sol sol = new Sol((x, z) -> 70) {
            @Override
            public int couleur(int x, int y, int z) {
                return x == 1 && y == 71 ? FLEUR : super.couleur(x, y, z);
            }
        };
        int[] p = Dessin.pixels(sol, null, avant);
        assertEquals(clair(HERBE, 255), pixel(p, 0, 0), "le vrai relief reste");
        assertEquals(clair(FLEUR, 220), pixel(p, 1, 0), "un bloc changé se voit");
        assertEquals(clair(HERBE, 220), pixel(p, 0, 1));
        assertEquals(clair(HERBE, 220), pixel(Dessin.pixels(sol, Dessin.bordSud(sol), avant), 0, 0), "voisin connu : recalculé");
    }

    @Test
    void lEauSAssombritAvecLaProfondeur() {
        // Profondeur : 1 en x = 0, 2 en x = 1… ; sans fond ou presque en x = 15.
        int[] p = Dessin.pixels(new Sol((x, z) -> 62) {
            @Override
            public int couleur(int x, int y, int z) {
                return y > 62 ? 0 : y > 62 - (x == 15 ? 100 : x + 1) ? EAU : HERBE;
            }
        }, null, VIDE);
        assertEquals(clair(EAU, 247), pixel(p, 0, 7));
        for (int x = 1; x < 15; x++) {
            assertTrue((pixel(p, x, 7) & 255) < (pixel(p, x - 1, 7) & 255), "profondeur " + (x + 1));
        }
        assertEquals(clair(EAU, 135), pixel(p, 15, 7));
    }

    @Test
    void leVerreNeCacheRienEtUneFleurSeVoit() {
        int[] p = Dessin.pixels(new Sol((x, z) -> x == 0 ? 90 : 70) {
            @Override
            public int couleur(int x, int y, int z) {
                if (x == 0) return y > 70 ? 0 : HERBE;
                return x == 1 && y == 71 ? FLEUR : super.couleur(x, y, z);
            }
        }, null, VIDE);
        assertEquals(clair(HERBE, 220), pixel(p, 0, 3));
        assertEquals(clair(FLEUR, 220), pixel(p, 1, 3));
    }

    @Test
    void colonneVideTransparenteEtSommetDuMonde() {
        int[] p = Dessin.pixels(new Sol((x, z) -> x == 0 ? -65 : 319), null, VIDE);
        assertEquals(0, pixel(p, 0, 3));
        assertEquals(clair(HERBE, 220), pixel(p, 1, 3));
        assertArrayEquals(new int[256], Dessin.pixels(new Sol((x, z) -> -65), null, VIDE));
    }
}
