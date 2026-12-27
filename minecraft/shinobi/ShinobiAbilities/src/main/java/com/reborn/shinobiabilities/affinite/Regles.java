package com.reborn.shinobiabilities.affinite;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Les règles des épreuves, sans affichage ni serveur. Fichier identique dans le mod et dans le plugin : à partir de la même graine et
 * des mêmes appuis, les deux trouvent la même chose. Le mod s'en sert pour dessiner, le plugin pour juger.
 */
public final class Regles {

    public enum Phase { CHAKRA, PARCHEMIN, MUDRAS, EPREUVE, BILAN }

    public static final String RANGS = "DCBAS";
    /** Un pas de calcul, en millisecondes. */
    public static final int PAS = 20;
    /** Fautes permises pendant l'épreuve de l'élément, par rang. */
    public static final int[] FAUTES = {3, 3, 2, 2, 1};
    public static final int[] SIGNES = {2, 4, 4, 6, 6};
    /** Temps par signe, sans la marge de ShinobiCore : ses trois difficultés d'apprentissage. */
    public static final long[] PAR_SIGNE = {3000, 2000, 2000, 1500, 1500};

    private Regles() {}

    /** Le temps de lire la suite sur le parchemin. */
    public static long lecture(int rang) { return 2200 + 900L * SIGNES[rang]; }

    /* ================================================================ 1. canaliser */

    /** Le flux de chakra : il monte tant que l'on tient, redescend sinon, et ne se laisse pas faire. */
    public static final class Flux {

        /** Largeur de la zone juste, secondes à y tenir, secondes permises dehors, force du remous : la concentration existante. */
        static final double[] ZONE = {0.40, 0.30, 0.22, 0.16, 0.12}, TENIR = {8, 12, 14, 16, 18}, DEHORS = {3, 2.5, 2.2, 2, 2}, REMOUS = {0.95, 1.10, 1.20, 1.25, 1.35};
        /** Le temps de le faire monter la première fois, sans rien perdre. */
        private static final int ELAN = 4000;

        public final int rang;
        private final double a, b, c, large;
        private final long coup;
        public double flux = 0.06, vitesse, acquis, dehors;
        public boolean tenu;
        /** 1 réussi, -1 manqué, 0 en cours. */
        public int fin;
        public long t;

        public Flux(int rang, long graine) { this(rang, graine, false); }

        /** {@code aide} : un maître est là, la zone est plus large d'un quart. */
        public Flux(int rang, long graine, boolean aide) {
            this.rang = rang;
            large = aide ? 1.25 : 1;
            Random h = new Random(graine);
            a = h.nextDouble() * 6.28;
            b = h.nextDouble() * 6.28;
            c = h.nextDouble() * 6.28;
            coup = h.nextInt(900);
        }

        public double zone() { return ZONE[rang] * large; }

        /** Le milieu de la zone : il se déplace aux rangs A et S. */
        public double milieu() { return rang < 3 ? 0.5 : 0.5 + 0.17 * Math.sin(Math.max(0, t - ELAN) / 1000.0 * (rang == 3 ? 0.55 : 0.75)); }

        /** Écart à la zone : entre -1 et 1 dedans, au-delà dehors. */
        public double ecart() { return (flux - milieu()) / (zone() / 2); }

        public double permis() { return DEHORS[rang]; }

        public void appuyer(long quand, boolean bas) {
            avancer(quand);
            tenu = bas;
        }

        public void avancer(long jusqua) {
            while (fin == 0 && t + PAS <= jusqua) pas();
        }

        private void pas() {
            t += PAS;
            double s = t / 1000.0, dt = PAS / 1000.0;
            double remous = REMOUS[rang] * (0.30 * Math.sin(1.3 * s + a) + 0.22 * Math.sin(2.9 * s + b) + 0.12 * Math.sin(5.3 * s + c));
            // Dès le rang B, des à-coups : une poussée brève, d'un côté puis de l'autre.
            long k = (t + coup) / 3600, dans = (t + coup) % 3600;
            if (rang >= 2 && t > ELAN && dans < 260) remous += (k % 2 == 0 ? 1 : -1) * (1.5 + 0.3 * rang);
            vitesse += ((tenu ? 1.45 : -1.45) + remous) * dt;
            vitesse *= Math.exp(-3.2 * dt);
            flux += vitesse * dt;
            if (flux < 0.02 || flux > 0.98) {
                flux = Math.clamp(flux, 0.02, 0.98);
                vitesse = 0;
            }
            if (Math.abs(ecart()) <= 1) {
                acquis += dt / TENIR[rang];
                dehors = Math.max(0, dehors - dt);
            } else if (t > ELAN) {
                acquis = Math.max(0, acquis - 0.25 * dt / TENIR[rang]);
                dehors += dt;
            }
            if (acquis >= 1) fin = 1;
            else if (dehors > DEHORS[rang]) fin = -1;
        }
    }

    /* ================================================================ 3. le souffle de la flamme */

    /** BRAISE : une braise monte et retombe dans la paume. FEINTE : elle repart avant de retomber. RAFALE : le vent, tenir pour abriter la flamme. */
    public enum Genre { BRAISE, FEINTE, RAFALE }

    /** De quand à quand, en millisecondes ; {@code cote} : de quel côté elle s'envole, ou d'où vient le vent. */
    public record Temps(Genre genre, long debut, long fin, int cote) {}

    public enum Note { PARFAIT, JUSTE, TOT, TARD, ABRITEE, SOUFFLEE;

        public boolean faute() { return this == TOT || this == TARD || this == SOUFFLEE; } }

    /** Ce qui a été jugé, et quand. */
    public record Jugement(int rang, Note note, long quand) {}

    /** Le vent s'annonce ce temps avant de souffler. */
    public static final long ANNONCE = 900;
    /** La flamme naît d'abord toute seule. */
    public static final long NAISSANCE = 2600;

    public static final class Flamme extends Epreuves.Epreuve {

        private static final int[] NOMBRE = {8, 10, 12, 14, 16}, PERIODE = {1500, 1420, 1280, 1140, 1000}, VARIE = {0, 220, 260, 280, 260}, FEINTES = {0, 0, 0, 3, 3}, RAFALES = {0, 0, 2, 0, 2};
        /** De part et d'autre du bon moment. */
        static final long[] MARGE = {260, 215, 175, 145, 120};

        public final List<Temps> temps = new ArrayList<>();
        private long abri;

        public Flamme(int rang, long graine) {
            super(rang);
            Random h = new Random(graine ^ 0x5F1A);
            int n = NOMBRE[rang];
            Genre[] g = new Genre[n];
            java.util.Arrays.fill(g, Genre.BRAISE);
            for (Genre x : new Genre[]{Genre.RAFALE, Genre.FEINTE}) for (int k = (x == Genre.RAFALE ? RAFALES : FEINTES)[rang]; k > 0; ) {
                // Jamais au tout début, ni deux surprises de suite.
                int i = 2 + h.nextInt(n - 3);
                if (g[i] != Genre.BRAISE || g[i - 1] != Genre.BRAISE || g[i + 1] != Genre.BRAISE) continue;
                g[i] = x;
                k--;
            }
            long q = NAISSANCE;
            for (int i = 0; i < n; i++) {
                int duree = PERIODE[rang] + (VARIE[rang] == 0 ? 0 : h.nextInt(2 * VARIE[rang] + 1) - VARIE[rang]);
                int cote = i % 2 == 0 ? 1 : -1;
                switch (g[i]) {
                    case BRAISE -> { temps.add(new Temps(g[i], q, q + duree, cote)); q += duree + 180; }
                    case FEINTE -> { temps.add(new Temps(g[i], q, q + duree * 17 / 10, cote)); q += duree * 17 / 10 + 180; }
                    case RAFALE -> { temps.add(new Temps(g[i], q + ANNONCE, q + ANNONCE + 1700, cote)); q += ANNONCE + 1700 + 450; }
                }
            }
        }

        public long marge() { return MARGE[rang]; }

        @Override public int nombre() { return temps.size(); }

        @Override public boolean lancee() { return suivant < temps.size() && t >= temps.get(suivant).debut; }

        public void appuyer(long quand, boolean bas) { geste(quand, bas ? Epreuves.TIENT : Epreuves.LACHE, 0, 0); }

        @Override
        void recevoir(int g, long quand) {
            if (g != Epreuves.TIENT || tenu || suivant >= temps.size()) return;
            Temps x = temps.get(suivant);
            long d = quand - x.fin;
            // Appuyer avant même qu'elle s'envole ne compte pas : c'est la fin du geste d'avant.
            if (x.genre != Genre.RAFALE && quand > x.debut + 120) juger(Math.abs(d) <= MARGE[rang] ? Math.abs(d) <= MARGE[rang] * 0.4 ? Note.PARFAIT : Note.JUSTE : Note.TOT, quand);
        }

        @Override
        void pas() {
            Temps x = temps.get(suivant);
            if (x.genre == Genre.RAFALE) {
                // Un peu de temps pour réagir au début ; la fin se lâche quand on veut.
                if (tenu && t > x.debut + 300 && t <= x.fin - 150) abri += PAS;
                if (t > x.fin) {
                    juger(abri >= 0.75 * (x.fin - x.debut - 450) ? Note.ABRITEE : Note.SOUFFLEE, t);
                    abri = 0;
                }
            } else if (t > x.fin + MARGE[rang]) juger(Note.TARD, t);
        }

        /** Où est la braise de ce temps : hauteur au-dessus de la paume (1 au plus haut), écart de côté. */
        public static double[] braise(Temps x, long quand) {
            double u = Math.clamp((quand - x.debut) / (double) (x.fin - x.debut), 0, 1);
            if (x.genre == Genre.FEINTE) {
                // Elle retombe presque, un souffle chaud la relance, puis elle retombe pour de bon.
                double p = 0.27, c = 0.53, q = 0.75, bas = 0.24, encore = 0.66;
                double haut = u < p ? 1 - carre(1 - u / p) : u < c ? 1 - (1 - bas) * carre((u - p) / (c - p)) : u < q ? encore - (encore - bas) * carre((q - u) / (q - c)) : encore * (1 - carre((u - q) / (1 - q)));
                return new double[]{Math.max(0, haut), x.cote * Math.sin(u * Math.PI)};
            }
            return new double[]{arc(u), x.cote * Math.sin(u * Math.PI)};
        }

        private static double carre(double x) { return x * x; }

        private static double arc(double u) { return 4 * u * (1 - u); }
    }
}
