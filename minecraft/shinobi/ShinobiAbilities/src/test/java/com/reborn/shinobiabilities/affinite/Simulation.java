package com.reborn.shinobiabilities.affinite;

import java.util.Random;

/** La difficulté par rang pour des joueurs supposés. Ce sont des hypothèses, pas des mesures : temps de réaction et précision du rythme. */
final class Simulation {

    /** Joue le flux avec une main en retard de {@code retard} ms ; renvoie la fin. */
    static int flux(int rang, long graine, int retard, double bruit, Random h) {
        Regles.Flux f = new Regles.Flux(rang, graine);
        double[] vus = new double[64];
        double[] vit = new double[64];
        double erreur = 0;
        for (int n = 0; f.fin == 0 && n < 6000; n++) {
            vus[n & 63] = f.flux - f.milieu();
            vit[n & 63] = f.vitesse;
            int k = Math.max(0, n - retard / Regles.PAS) & 63;
            erreur = erreur * 0.97 + bruit * 0.24 * h.nextGaussian();
            // Il corrige ce qu'il a vu, en devinant un peu la suite.
            boolean bas = vus[k] + vit[k] * 0.28 + erreur < 0;
            if (bas != f.tenu) f.appuyer(f.t, bas);
            f.avancer(f.t + Regles.PAS);
        }
        return f.fin;
    }

    static int flamme(int rang, long graine, double retard, double bruit, double pieges, Random h) {
        Regles.Flamme f = new Regles.Flamme(rang, graine);
        for (Regles.Temps t : f.temps) {
            if (f.fin != 0) break;
            if (t.genre() == Regles.Genre.RAFALE) {
                if (h.nextDouble() > pieges * 0.5) {
                    f.appuyer(Math.max(f.t, t.debut() - 100), true);
                    f.appuyer(t.fin(), false);
                } else f.avancer(t.fin() + 40);
                continue;
            }
            long q = t.genre() == Regles.Genre.FEINTE && h.nextDouble() < pieges ? t.debut() + (t.fin() - t.debut()) * 6 / 10 : t.fin() + Math.round(retard + bruit * h.nextGaussian());
            q = Math.max(q, f.t);
            f.appuyer(q, true);
            f.appuyer(q + 80, false);
        }
        f.avancer(200_000);
        return f.fin;
    }

    /** Une main qui joue n'importe quelle épreuve : retard des yeux, tremblement en blocs, vitesse de la souris, distraction. */
    static Epreuves.Epreuve main(String element, int rang, long graine, int retard, double tremble, double bras, double erreur, Random h) {
        Epreuves.Epreuve e = Epreuves.creer(element, rang, graine);
        double mx = 0, my = 1.2, bx = 0, by = 0;
        double[][] vus = new double[64][2];
        boolean clic = false, espace = false;
        int vu = -1;
        long reagit = 0;
        for (int n = 0; e.fin == 0 && n < 8000; n++) {
            long t = (long) n * Regles.PAS;
            int g = -1;
            double[] but = {mx, my};
            if (e instanceof Epreuves.Eau a) {
                // L'œil anticipe une rotation régulière, pas un retournement.
                double q = a.angle + a.elan * 0.7 * (retard * 0.00035 + 1 / bras);
                but = new double[]{Epreuves.Eau.CX + Epreuves.Eau.RAYON * Math.cos(q), Epreuves.Eau.CY + Epreuves.Eau.RAYON * Math.sin(q)};
            }
            else if (e instanceof Epreuves.Vent v) but = v.feuille(v.suivant, t);
            else if (e instanceof Epreuves.Terre r) {
                int p = r.pierre();
                if (p >= 0) {
                    but = r.prise ? r.place[p] : new double[]{r.px, r.py};
                    if (!clic) { g = Epreuves.PREND; clic = true; }
                }
                long s = r.secousse(t);
                boolean veut = s > retard - 200 && s < Epreuves.Terre.SECOUSSE - 40;
                if (veut != espace) { espace = veut; g = veut ? Epreuves.TIENT : Epreuves.LACHE; }
            } else if (e instanceof Epreuves.Foudre f && f.enCours() != null) {
                var c = f.enCours();
                int cle = f.suivant * 2 + (f.pris >= 0 ? 1 : 0);
                if (cle != vu) { vu = cle; reagit = (f.pris >= 0 ? t : c.bascule()) + Math.round((retard * 1.7 + 130) * (1 + 0.28 * h.nextGaussian())); }
                if (t >= reagit) {
                    g = f.pris >= 0 && c.autre() >= 0 ? f.pris == c.cote() ? c.autre() : c.cote() : c.cote();
                    if (h.nextDouble() < erreur) g = Epreuves.HAUT + h.nextInt(4);
                    reagit = Long.MAX_VALUE;
                }
            }
            vus[n & 63] = but;
            double[] w = vus[Math.max(0, n - (int) (retard * (e instanceof Epreuves.Eau ? 0.35 : 1)) / Regles.PAS) & 63];
            bx += -bx * 0.06 + tremble * 0.34 * h.nextGaussian();
            by += -by * 0.06 + tremble * 0.34 * h.nextGaussian();
            double k = 1 - Math.exp(-bras * Regles.PAS / 1000.0);
            mx += (w[0] + bx - mx) * k;
            my += (w[1] + by - my) * k;
            e.geste(t, Epreuves.POINT, Math.round(mx * 1000) / 1000.0, Math.round(my * 1000) / 1000.0);
            if (g >= 0) e.geste(t, g, 0, 0);
            e.avancer(t + Regles.PAS);
        }
        return e;
    }

    public static void main(String[] a) {
        String[] noms = {"debutant", "moyen", "bon"};
        int[] retard = {330, 240, 180};
        double[] tremble = {0.05, 0.03, 0.015}, avance = {45, 22, 8}, rythme = {105, 68, 42}, pieges = {0.7, 0.35, 0.12}, bras = {6.5, 9, 12}, erreur = {0.09, 0.04, 0.015};
        for (int j = 0; j < 3; j++) for (int r = 0; r < 5; r++) {
            int n = 250, x = 0, y = 0;
            Random h = new Random(3);
            for (int i = 0; i < n; i++) {
                if (flux(r, h.nextLong(), retard[j], tremble[j], h) > 0) x++;
                if (flamme(r, h.nextLong(), avance[j], rythme[j], pieges[j], h) > 0) y++;
            }
            StringBuilder l = new StringBuilder(String.format("%-9s %c  chakra %3d  katon %3d", noms[j], Regles.RANGS.charAt(r), 100 * x / n, 100 * y / n));
            for (String e : new String[]{"suiton", "raiton", "doton", "futon"}) {
                int z = 0;
                long duree = 0;
                double f = 0;
                for (int i = 0; i < n; i++) {
                    var p = main(e, r, h.nextLong(), retard[j], tremble[j], bras[j], erreur[j], h);
                    if (p.fin > 0) { z++; duree += p.t; }
                    f += p.fautes;
                }
                l.append(String.format("  %s %3d (%.1f f, %d s)", e, 100 * z / n, f / n, z == 0 ? 0 : duree / z / 1000));
            }
            System.out.println(l);
        }
    }
}
