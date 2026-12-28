package fr.reborn.hud.audit;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LumiereReperesTest {

    private static double angle(LumiereReperes.Repere r) { return Math.toDegrees(Math.atan2(r.dz(), r.dx())); }

    private static double reelle(LumiereReperes.Repere r) { return Math.hypot(r.dx(), r.dz()); }

    /** Demi-largeur à l'image d'un pilier d'un bloc, vu au pire par sa diagonale. */
    private static double demi(LumiereReperes.Repere r) { return Math.toDegrees(Math.atan(Math.sqrt(0.5) / reelle(r))); }

    @Test
    void aucunMannequinNEnCacheUnAutre() {
        int[] d = LumiereReperes.MANNEQUINS;
        for (int i = 0; i < d.length; i++) {
            double a = LumiereReperes.angleMannequin(i);
            assertTrue(Math.abs(a) <= 39, "dans l'image");
            for (int j = 0; j < i; j++) assertTrue(Math.abs(a - LumiereReperes.angleMannequin(j)) >= 6, d[i] + " et " + d[j]);
            assertTrue(Math.toDegrees(Math.atan(0.3 / d[i])) < 2.5, "le fond se lit à 3 degrés, hors du corps");
        }
    }

    @Test
    void unPilierTousLesQuatreBlocsALaBonneDistance() {
        List<LumiereReperes.Repere> t = LumiereReperes.TOUS;
        assertEquals(12, t.size());
        for (int i = 0; i < t.size(); i++) {
            assertEquals(4 * (i + 1), t.get(i).distance());
            assertEquals(t.get(i).distance(), reelle(t.get(i)), 0.7);
        }
    }

    @Test
    void aucunPilierNEnCacheUnAutre() {
        List<LumiereReperes.Repere> t = LumiereReperes.TOUS;
        for (LumiereReperes.Repere a : t) {
            assertTrue(Math.abs(angle(a)) < 48, "dans l'image (102° de large en 16:9)");
            for (LumiereReperes.Repere b : t) {
                if (a == b) continue;
                assertTrue(Math.abs(angle(a) - angle(b)) > demi(a) + demi(b), a + " et " + b);
            }
        }
    }

    @Test
    void laRangeeTientSurLaBandeLibreDuPlateau() {
        for (LumiereReperes.Repere r : LumiereReperes.TOUS) assertTrue(Math.abs(r.dz()) <= 7, r.toString());
    }

    @Test
    void leContrasteEstLaPartDeNoir() {
        assertEquals(1, LumiereReperes.contraste(0, 0.5), 1e-9);
        assertEquals(0.5, LumiereReperes.contraste(0.25, 0.5), 1e-9);
        assertEquals(0, LumiereReperes.contraste(0.5, 0.5), 1e-9);
        assertEquals(0, LumiereReperes.contraste(0.6, 0.5), 1e-9, "pilier plus clair que le fond : bruit");
        assertEquals(0, LumiereReperes.contraste(0, 0), 1e-9, "tout est noir : rien ne se voit");
    }

    @Test
    void laVueSArreteEntreLeDernierVuEtLePremierPerdu() {
        double[] c = new double[12];
        Arrays.fill(c, 0);
        c[0] = 0.8;
        c[1] = 0.5;
        c[2] = 0.2;
        assertEquals(12 + 4 * 0.5, LumiereReperes.vue(c), 1e-9);
        c[1] = Double.NaN;
        assertEquals(14, LumiereReperes.vue(c), 1e-9, "un pilier pas mesuré ne compte pas");
        Arrays.fill(c, 0);
        assertTrue(Double.isNaN(LumiereReperes.vue(c)));
        Arrays.fill(c, 0.6);
        assertEquals(48, LumiereReperes.vue(c), 1e-9);
    }
}
