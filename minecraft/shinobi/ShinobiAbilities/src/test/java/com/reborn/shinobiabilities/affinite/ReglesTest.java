package com.reborn.shinobiabilities.affinite;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReglesTest {

    /** Une main sans défaut : elle anticipe un peu, elle réussit à tous les rangs. */
    @Test
    void leFluxSeTient() {
        for (int r = 0; r < 5; r++) for (long g = 0; g < 40; g++) assertEquals(1, Simulation.flux(r, g, 60, 0, new java.util.Random(g)), "rang " + r + " graine " + g);
    }

    @Test
    void neRienFaireOuToutTenirRate() {
        for (int r = 0; r < 5; r++) for (int m = 0; m < 2; m++) {
            Regles.Flux f = new Regles.Flux(r, 5);
            if (m == 1) f.appuyer(0, true);
            f.avancer(60_000);
            assertEquals(-1, f.fin);
        }
    }

    /** Interrompu après tant de fautes : la moitié de ce qui est permis suffit à perdre la séance, à tous les rangs. */
    @Test
    void seFaireInterrompreNeSauvePasUnEchec() {
        int[] seuil = {2, 2, 1, 1, 1};
        for (int r = 0; r < 5; r++) for (int f = 0; f <= Regles.FAUTES[r]; f++) assertEquals(f >= seuil[r], Affinites.perd(f, r), "rang " + r + ", " + f + " fautes");
    }

    @Test
    void auBonMomentLaFlammeTient() {
        for (int r = 0; r < 5; r++) for (long g = 0; g < 200; g++) {
            Regles.Flamme f = new Regles.Flamme(r, g);
            for (Regles.Temps t : f.temps) {
                boolean v = t.genre() == Regles.Genre.RAFALE;
                f.appuyer(v ? t.debut() - 200 : t.fin(), true);
                f.appuyer(v ? t.fin() : t.fin() + 90, false);
            }
            f.avancer(100_000);
            assertEquals(1, f.fin);
            assertEquals(0, f.fautes);
        }
    }

    @Test
    void martelerNeMarchePas() {
        for (int r = 0; r < 5; r++) for (long g = 0; g < 50; g++) {
            Regles.Flamme f = new Regles.Flamme(r, g);
            for (long t = 0; t < 60_000 && f.fin == 0; t += 200) {
                f.appuyer(t, true);
                f.appuyer(t + 100, false);
            }
            assertEquals(-1, f.fin);
        }
    }

    /** Le même jugement, que le calcul avance d'un coup ou par petits bouts. */
    @Test
    void lesDeuxCalculsSAccordent() {
        for (long g = 0; g < 30; g++) {
            Regles.Flux a = new Regles.Flux(4, g), b = new Regles.Flux(4, g);
            for (long t = 130; t < 9000; t += 370) {
                boolean bas = t / 370 % 2 == 0;
                a.appuyer(t, bas);
                for (long u = b.t; u < t; u += 7) b.avancer(u);
                b.appuyer(t, bas);
            }
            assertEquals(a.flux, b.flux);
            assertEquals(a.acquis, b.acquis);
        }
    }

    @Test
    void laBraiseRetombeDansLaPaume() {
        for (Regles.Genre g : new Regles.Genre[]{Regles.Genre.BRAISE, Regles.Genre.FEINTE}) {
            Regles.Temps t = new Regles.Temps(g, 1000, 2500, 1);
            assertEquals(0, Regles.Flamme.braise(t, 2500)[0], 1e-9);
            double avant = 0;
            for (long q = 1000; q <= 2500; q += 5) {
                double h = Regles.Flamme.braise(t, q)[0];
                assertTrue(Math.abs(h - avant) < 0.05 && h >= 0 && h <= 1.001, g + " " + q);
                avant = h;
            }
        }
    }

    private static final String[] AUTRES = {"suiton", "raiton", "doton", "futon"};

    /** Une main sûre réussit partout, sans faute ou presque. */
    @Test
    void uneMainSureReussitTout() {
        for (String e : AUTRES) for (int r = 0; r < 5; r++) for (long g = 0; g < 60; g++) {
            var p = Simulation.main(e, r, g, 60, 0, 15, 0, new java.util.Random(g));
            assertEquals(1, p.fin, e + " rang " + r + " graine " + g + " fautes " + p.fautes);
        }
    }

    @Test
    void neRienFaireRatePartout() {
        for (String e : AUTRES) for (int r = 0; r < 5; r++) {
            var p = Epreuves.creer(e, r, 5);
            p.avancer(200_000);
            assertEquals(-1, p.fin, e + " rang " + r);
        }
    }

    /** Taper toutes les touches, ou secouer la souris en tenant le clic, ne mène nulle part. */
    @Test
    void sagiterNeMarchePas() {
        for (String e : AUTRES) for (int r = 0; r < 5; r++) for (long g = 0, chance = 0; g < 100; g++) {
            var p = Epreuves.creer(e, r, g);
            var h = new java.util.Random(g);
            p.geste(0, Epreuves.PREND, 0, 0);
            for (long t = 0; t < 200_000 && p.fin == 0; t += 60) {
                p.geste(t, Epreuves.POINT, h.nextDouble(-1.4, 1.4), h.nextDouble(0.3, 2.2));
                p.geste(t, Epreuves.HAUT + h.nextInt(4), 0, 0);
            }
            // Au hasard des touches, quelques coups de chance au rang D.
            if (p.fin > 0) chance++;
            assertTrue(chance <= 8, e + " rang " + r);
        }
    }

    /** Le plugin et le mod trouvent la même chose, quelle que soit la taille des pas. */
    @Test
    void memesGestesMemeJugement() {
        for (String e : AUTRES) for (long g = 0; g < 20; g++) {
            var a = Epreuves.creer(e, 3, g);
            var b = Epreuves.creer(e, 3, g);
            var h = new java.util.Random(g);
            for (long t = 0; t < 20_000; t += 41) {
                double x = h.nextInt(-1400, 1400) / 1000.0, y = h.nextInt(300, 2200) / 1000.0;
                int q = h.nextInt(9);
                a.geste(t, q, x, y);
                for (long u = b.t; u < t; u += 9) b.avancer(u);
                b.geste(t, q, x, y);
            }
            assertEquals(a.jugements, b.jugements, e);
        }
    }

    /** Tout ce qu'il faut atteindre reste dans l'image. */
    @Test
    void toutTientDansLImage() {
        for (int r = 0; r < 5; r++) for (long g = 0; g < 200; g++) {
            var t = new Epreuves.Terre(r, g);
            for (double[] p : t.place) assertTrue(Math.abs(p[0]) <= 1.4 && p[1] > 0.6 && p[1] < 2.3);
            var v = new Epreuves.Vent(r, g);
            for (int i = 0; i < v.nombre(); i++) for (long q = 0; q < 30_000; q += 700) {
                double[] f = v.feuille(i, q);
                assertTrue(Math.abs(f[0]) <= 1.6 && f[1] > 0.25 && f[1] < 2.4, f[0] + " " + f[1]);
            }
        }
    }
}
