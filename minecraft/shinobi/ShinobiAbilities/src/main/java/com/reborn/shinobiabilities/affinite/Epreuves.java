package com.reborn.shinobiabilities.affinite;

import com.reborn.shinobiabilities.affinite.Regles.Jugement;
import com.reborn.shinobiabilities.affinite.Regles.Note;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.reborn.shinobiabilities.affinite.Regles.FAUTES;
import static com.reborn.shinobiabilities.affinite.Regles.PAS;

/**
 * L'épreuve de chaque élément, sans affichage ni serveur ; la flamme du Katon est dans {@link Regles}. Fichier identique dans le mod et
 * dans le plugin. Les lieux sont en blocs, dans un plan debout devant l'élève : x vers la droite de son écran, y au-dessus du sol.
 */
public final class Epreuves {

    /** Les gestes : Espace, les quatre directions, le point visé à la souris, le clic. */
    public static final int LACHE = 0, TIENT = 1, HAUT = 2, GAUCHE = 3, BAS = 4, DROITE = 5, POINT = 6, PREND = 7, POSE = 8;

    private static final double DT = PAS / 1000.0;

    private Epreuves() {}

    public static Epreuve creer(String element, int rang, long graine) {
        return switch (element) {
            case "suiton" -> new Eau(rang, graine);
            case "raiton" -> new Foudre(rang, graine);
            case "doton" -> new Terre(rang, graine);
            case "futon" -> new Vent(rang, graine);
            default -> new Regles.Flamme(rang, graine);
        };
    }

    /** Une suite d'étapes jugées une à une ; trop de fautes et tout s'échappe. */
    public abstract static class Epreuve {

        public final int rang;
        public final List<Jugement> jugements = new ArrayList<>();
        public int suivant, fautes;
        public boolean tenu;
        /** 1 réussi, -1 manqué, 0 en cours. */
        public int fin;
        public long t;
        /** Le point visé ; {@code vise} : la souris a déjà parlé. */
        public double x, y;
        public boolean vise;

        protected Epreuve(int rang) { this.rang = rang; }

        public abstract int nombre();

        /** L'étape en cours a-t-elle commencé ? */
        public abstract boolean lancee();

        abstract void pas();

        void recevoir(int g, long quand) {}

        public final void avancer(long jusqua) {
            while (fin == 0 && t + PAS <= jusqua) {
                t += PAS;
                pas();
            }
        }

        public final void geste(long quand, int g, double px, double py) {
            avancer(quand);
            if (fin != 0) return;
            if (g == POINT) {
                x = px;
                y = py;
                vise = true;
            } else recevoir(g, quand);
            if (g == LACHE || g == TIENT) tenu = g == TIENT;
        }

        /** De 1, pleine, à 0, perdue. */
        public final double stabilite() { return Math.max(0, 1 - fautes / (double) (FAUTES[rang] + 1)); }

        /** Part de l'épreuve accomplie. */
        public final double avancement() { return suivant / (double) nombre(); }

        final void juger(Note n, long quand) {
            jugements.add(new Jugement(suivant++, n, quand));
            if (n.faute()) fautes++;
            if (fautes > FAUTES[rang]) fin = -1;
            else if (suivant == nombre()) fin = 1;
        }
    }

    private static double vers(double de, double a, double vite) { return de + (a - de) * (1 - Math.exp(-vite * DT)); }

    /* ================================================================ Suiton : rester sur la crête */

    /** Une crête blanche court autour d'une sphère d'eau : la souris l'accompagne. Dès le rang B le courant se retourne. */
    public static final class Eau extends Epreuve {

        /** Le centre de la sphère, et où passe la crête. */
        public static final double CX = 0, CY = 1.12, RAYON = 0.28;
        public static final long NAISSANCE = 3200;
        private static final int[] NOMBRE = {8, 10, 12, 14, 16}, DUREE = {2200, 2000, 1900, 1750, 1600}, TOURNE = {0, 0, 4, 3, 2};
        private static final double[] VITESSE = {1.6, 2.1, 2.6, 3.0, 3.4}, MARGE = {0.18, 0.155, 0.135, 0.12, 0.11};

        private final double[] courant;
        public double angle, elan;
        /** De 0 à 1 : à quel point il tient la crête. */
        public double tenue;
        private long bon, dans;

        public Eau(int rang, long graine) {
            super(rang);
            Random h = new Random(graine ^ 0x5A17);
            courant = new double[NOMBRE[rang]];
            angle = h.nextDouble() * Math.PI * 2;
            double sens = h.nextBoolean() ? 1 : -1;
            for (int i = 0, depuis = 0; i < courant.length; i++, depuis++) {
                if (TOURNE[rang] > 0 && depuis > 0 && (depuis >= TOURNE[rang] || i > 1 && h.nextInt(3) == 0)) {
                    sens = -sens;
                    depuis = 0;
                }
                courant[i] = sens * VITESSE[rang] * (rang < 3 ? 1 : h.nextDouble(0.78, 1.2));
            }
        }

        @Override public int nombre() { return courant.length; }
        @Override public boolean lancee() { return t > NAISSANCE; }

        public double marge() { return MARGE[rang]; }
        public double crete(boolean enX) { return enX ? CX + RAYON * Math.cos(angle) : CY + RAYON * Math.sin(angle); }
        public boolean dessus() { return vise && Math.hypot(x - crete(true), y - crete(false)) <= MARGE[rang]; }

        @Override
        void pas() {
            elan = vers(elan, courant[suivant] * (t < 1200 ? 0.3 : 1), 4.5);
            angle += elan * DT;
            boolean d = dessus();
            tenue = vers(tenue, d ? 1 : 0, 4);
            if (t <= NAISSANCE) return;
            dans += PAS;
            if (d) bon += PAS;
            if (dans < DUREE[rang]) return;
            double part = bon / (double) dans;
            bon = dans = 0;
            juger(part >= 0.88 ? Note.PARFAIT : part >= 0.55 ? Note.JUSTE : Note.TARD, t);
        }
    }

    /* ================================================================ Raiton : retenir les décharges */

    /** Une décharge part d'un côté ; {@code autre} : une deuxième en même temps, {@code feinte} : le côté qu'elle montre d'abord. -1 si aucune. */
    public record Coup(int cote, int autre, int feinte, long debut, long fin) {

        /** Quand une feinte montre son vrai côté. */
        public long bascule() { return feinte < 0 ? debut : debut + (fin - debut) * 42 / 100; }

        public int montre(long quand) { return feinte >= 0 && quand < bascule() ? feinte : cote; }
    }

    /** La charge cherche à fuir en haut, en bas, à gauche ou à droite : la touche de ce côté la rattrape. */
    public static final class Foudre extends Epreuve {

        public static final long NAISSANCE = 2600;
        private static final int[] NOMBRE = {8, 10, 12, 14, 16}, DUREE = {1700, 1400, 1200, 1100, 980}, DOUBLES = {0, 0, 0, 4, 4}, FEINTES = {0, 0, 0, 0, 4};

        public final List<Coup> coups = new ArrayList<>();
        /** De la double décharge en cours, le côté déjà rattrapé, ou -1. */
        public int pris = -1;

        public Foudre(int rang, long graine) {
            super(rang);
            Random h = new Random(graine ^ 0xF0D3);
            int n = NOMBRE[rang];
            int[] sorte = new int[n];
            for (int x = 1; x < 3; x++) for (int k = (x == 1 ? DOUBLES : FEINTES)[rang]; k > 0; ) {
                int i = 2 + h.nextInt(n - 2);
                if (sorte[i] != 0) continue;
                sorte[i] = x;
                k--;
            }
            long q = NAISSANCE;
            for (int i = 0, avant = -1; i < n; i++) {
                int c = HAUT + h.nextInt(4);
                if (c == avant) c = HAUT + (c - HAUT + 1 + h.nextInt(3)) % 4;
                int d = HAUT + (c - HAUT + 1 + h.nextInt(3)) % 4;
                long duree = DUREE[rang] * (sorte[i] == 0 ? 100 : sorte[i] == 1 ? 135 : 160) / 100;
                coups.add(new Coup(c, sorte[i] == 1 ? d : -1, sorte[i] == 2 ? d : -1, q, q + duree));
                q += duree + 420 + h.nextInt(420);
                avant = c;
            }
        }

        @Override public int nombre() { return coups.size(); }
        @Override public boolean lancee() { return enCours() != null; }

        /** La décharge que l'on voit, ou nul. */
        public Coup enCours() { return suivant < coups.size() && t >= coups.get(suivant).debut ? coups.get(suivant) : null; }

        @Override
        void recevoir(int g, long quand) {
            if (g < HAUT || g > DROITE || suivant >= coups.size()) return;
            Coup c = coups.get(suivant);
            // Trop tôt pour l'avoir vue : c'est la fin du geste d'avant.
            if (quand < c.debut + 90 || g == pris) return;
            if (quand < c.bascule() || g != c.cote && g != c.autre) {
                pris = -1;
                juger(Note.TOT, quand);
            } else if (c.autre >= 0 && pris < 0) pris = g;
            else {
                pris = -1;
                juger(quand - c.bascule() <= (c.fin - c.bascule()) * 0.55 ? Note.PARFAIT : Note.JUSTE, quand);
            }
        }

        @Override
        void pas() {
            if (t <= coups.get(suivant).fin) return;
            pris = -1;
            juger(Note.TARD, t);
        }
    }

    /* ================================================================ Doton : porter les pierres */

    /** Des pierres lourdes, à saisir au clic et à porter une à une à leur place. Quand le sol tremble, Espace les retient toutes. */
    public static final class Terre extends Epreuve {

        public static final long NAISSANCE = 2400, LEVEE = 650, ANNONCE = 900, SECOUSSE = 1700;
        /** À quelle hauteur une pierre touche terre, et jusqu'où la main la saisit. */
        public static final double SOL = 0.14, SAISIE = 0.30;
        private static final int[] PIERRES = {5, 6, 7, 8, 9}, SECOUSSES = {0, 1, 1, 2, 3}, LIMITE = {6500, 4600, 3500, 2800, 2350};
        private static final double[] MARGE = {0.17, 0.15, 0.13, 0.11, 0.10}, RESSORT = {46, 40, 34, 30, 27};
        /** À quelle vitesse une pierre lâchée retombe, en blocs par seconde : on a le temps de la saisir aux premiers rangs. */
        private static final double[] CHUTE = {0.075, 0.11, 0.14, 0.17, 0.17};

        /** Pour chaque étape, la pierre à porter, ou -1 pour une secousse. */
        public final int[] ordre;
        /** Départ et place de chaque pierre. */
        public final double[][] sol, place;
        public final boolean[] posee;
        /** La pierre portée. */
        public double px, py, vx, vy;
        public boolean prise;
        /** Le début de l'étape. */
        public long depuis = NAISSANCE;
        private boolean serre;
        private long cale, tient;

        public Terre(int rang, long graine) {
            super(rang);
            Random h = new Random(graine ^ 0xD070);
            int n = PIERRES[rang];
            sol = new double[n][];
            place = new double[n][];
            posee = new boolean[n];
            // Leurs places font une arche autour de lui ; l'ordre va d'un côté puis de l'autre.
            for (int i = 0; i < n; i++) {
                int k = i % 2 == 0 ? i / 2 : n - 1 - i / 2;
                double a = Math.toRadians(-14 + 208.0 * k / (n - 1));
                place[i] = new double[]{1.10 * Math.cos(a), 1.28 + 0.92 * Math.sin(a)};
                double cote = (rang < 2 ? 1 : -1) * (Math.abs(place[i][0]) < 0.2 ? (i % 2 == 0 ? 1 : -1) : Math.signum(place[i][0]));
                sol[i] = new double[]{cote * h.nextDouble(0.50, 1.25), SOL};
            }
            ordre = new int[n + SECOUSSES[rang]];
            boolean[] s = new boolean[ordre.length];
            for (int k = SECOUSSES[rang]; k > 0; ) {
                int i = 2 + h.nextInt(ordre.length - 2);
                if (s[i] || s[i - 1] || i + 1 < s.length && s[i + 1]) continue;
                s[i] = true;
                k--;
            }
            for (int i = 0, p = 0; i < ordre.length; i++) ordre[i] = s[i] ? -1 : p++;
            commencer(NAISSANCE);
        }

        @Override public int nombre() { return ordre.length; }
        @Override public boolean lancee() { return t > depuis; }

        public double marge() { return MARGE[rang]; }
        public long limite() { return LIMITE[rang]; }

        /** La pierre de l'étape en cours, ou -1. */
        public int pierre() { return suivant < ordre.length ? ordre[suivant] : -1; }

        /** L'instant de la secousse en cours, négatif pendant qu'elle s'annonce ; un très petit nombre s'il n'y en a pas. */
        public long secousse(long quand) { return suivant < ordre.length && ordre[suivant] < 0 ? quand - depuis - ANNONCE : Long.MIN_VALUE; }

        private void commencer(long quand) {
            depuis = quand;
            prise = false;
            cale = tient = 0;
            vx = vy = 0;
            int p = pierre();
            if (p >= 0) {
                px = sol[p][0];
                py = sol[p][1];
            }
        }

        @Override
        void recevoir(int g, long quand) {
            if (g == PREND) serre = true;
            else if (g == POSE) serre = prise = false;
        }

        private void clore(Note n) {
            if (pierre() >= 0) posee[pierre()] = !n.faute();
            juger(n, t);
            if (fin == 0) commencer(t + 350);
        }

        @Override
        void pas() {
            if (t <= depuis) return;
            long age = t - depuis;
            int p = pierre();
            if (p < 0) {
                long s = age - ANNONCE;
                if (tenu && s > 300 && s <= SECOUSSE - 150) tient += PAS;
                if (s > SECOUSSE) clore(tient >= 0.75 * (SECOUSSE - 450) ? Note.ABRITEE : Note.SOUFFLEE);
                return;
            }
            if (age <= LEVEE) {
                // Elle s'arrache du sol toute seule.
                double u = age / (double) LEVEE;
                py = SOL + 0.34 * u * u * (3 - 2 * u);
                return;
            }
            if (serre && !prise && vise && Math.hypot(x - px, y - py) <= SAISIE) prise = true;
            if (prise) {
                double k = RESSORT[rang], c = 1.7 * Math.sqrt(k);
                vx += ((x - px) * k - vx * c) * DT;
                vy += ((y - py) * k - vy * c) * DT;
            } else {
                vx = vers(vx, 0, 6);
                vy = vers(vy, -CHUTE[rang], 5);
            }
            px += vx * DT;
            py = Math.max(SOL, py + vy * DT);
            cale = Math.hypot(px - place[p][0], py - place[p][1]) <= MARGE[rang] && Math.hypot(vx, vy) < 0.75 ? cale + PAS : 0;
            if (cale >= 260) clore(age <= LIMITE[rang] * 0.5 ? Note.PARFAIT : Note.JUSTE);
            else if (age > LIMITE[rang] || !prise && py <= SOL) clore(Note.TARD);
        }
    }

    /* ================================================================ Fūton : mener le vent */

    /** Le vent suit la souris ; il faut l'emmener de feuille en feuille, ni trop lent ni trop brusque. */
    public static final class Vent extends Epreuve {

        public static final long NAISSANCE = 2800;
        private static final int[] NOMBRE = {12, 16, 20, 24, 28}, LIMITE = {2100, 1650, 1350, 1150, 1030};
        private static final double[] BRUSQUE = {10.5, 9.5, 8.5, 7.5, 6.8}, PRISE = {0.21, 0.19, 0.175, 0.16, 0.15}, DERIVE = {0, 0, 0.12, 0.18, 0.24};

        private final double[][] feuilles;
        /** La tête du vent, et sa vitesse en blocs par seconde. */
        public double tx, ty = 1.3, vitesse;
        public long depuis = NAISSANCE;
        private long calme, trop;
        private boolean parti;

        public Vent(int rang, long graine) {
            super(rang);
            Random h = new Random(graine ^ 0xF070);
            feuilles = new double[NOMBRE[rang]][];
            double a = h.nextDouble() * Math.PI * 2, fx = 0, fy = 1.3, sens = h.nextBoolean() ? 1 : -1;
            for (int i = 0; i < feuilles.length; i++) {
                // Le chemin tourne sans casser, et reste dans l'image.
                if (h.nextInt(4) == 0) sens = -sens;
                double x = 0, y = 0;
                for (int k = 0; k < 40; k++) {
                    double b = a + sens * h.nextDouble(0.35, 1.35) + k * 0.16 * sens, d = h.nextDouble(0.62, 0.95);
                    x = fx + d * Math.cos(b);
                    y = fy + d * Math.sin(b);
                    if (Math.pow(x / 1.25, 2) + Math.pow((y - 1.32) / 0.80, 2) <= 1) {
                        a = b;
                        break;
                    }
                }
                x = Math.clamp(x, -1.3, 1.3);
                y = Math.clamp(y, 0.5, 2.1);
                feuilles[i] = new double[]{fx = x, fy = y, h.nextDouble() * Math.PI * 2};
            }
        }

        @Override public int nombre() { return feuilles.length; }
        @Override public boolean lancee() { return t > depuis; }

        public long limite() { return LIMITE[rang]; }

        /** Où est cette feuille à cet instant : dès le rang B, elles dérivent. */
        public double[] feuille(int i, long quand) {
            double[] f = feuilles[i];
            double s = quand / 1000.0 * 1.25 + f[2], d = DERIVE[rang];
            return new double[]{f[0] + d * Math.cos(s), f[1] + d * 0.8 * Math.sin(s * 1.3)};
        }

        @Override
        void pas() {
            if (!vise) {
                if (t > depuis + LIMITE[rang]) clore(Note.TARD);
                return;
            }
            if (!parti) {
                parti = true;
                tx = x;
                ty = y;
            }
            double ax = tx, ay = ty;
            tx = vers(tx, x, 11);
            ty = vers(ty, y, 11);
            vitesse = vers(vitesse, Math.hypot(tx - ax, ty - ay) / DT, 30);
            if (t <= depuis) return;
            trop = vitesse > BRUSQUE[rang] ? trop + PAS : 0;
            if (trop >= 60 && t > calme) {
                calme = t + 800;
                clore(Note.TOT);
                return;
            }
            double[] f = feuille(suivant, t);
            if (Math.hypot(f[0] - tx, f[1] - ty) <= PRISE[rang]) clore(t - depuis <= LIMITE[rang] * 0.6 ? Note.PARFAIT : Note.JUSTE);
            else if (t - depuis > LIMITE[rang]) clore(Note.TARD);
        }

        private void clore(Note n) {
            juger(n, t);
            depuis = t;
        }
    }
}
