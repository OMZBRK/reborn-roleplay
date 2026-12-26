package fr.reborn.hud.creature;

/** Une animation d'espèce : des clés linéaires par os, déjà en radians. Rien n'est créé pendant la lecture. */
final class CreatureAnimation {

    /** Noms reconnus dans le JSON ; un autre nom est ignoré. */
    enum Nom { REPOS, MARCHE, COURSE, AVERTISSEMENT, ATTAQUE, PREPARATION, CHARGE, BOND, ETOURDI, MORT }

    enum Mode { BOUCLE, UNE_FOIS, FIGE }

    /** @param valeurs x, y, z de chaque instant, à la suite */
    record Piste(int os, boolean rotation, float[] instants, float[] valeurs) {

        /** Ajoute la valeur à l'instant {@code t} dans {@code cible}, à la place de l'os. */
        void ajouter(float t, float[] cible) {
            int n = instants.length, k = 0;
            while (k < n && instants[k] <= t) k++;
            int ou = os * 3;
            if (k == 0 || k == n) {   // avant la première clé, après la dernière : la valeur tient
                int de = (k == 0 ? 0 : n - 1) * 3;
                for (int i = 0; i < 3; i++) cible[ou + i] += valeurs[de + i];
                return;
            }
            float part = (t - instants[k - 1]) / (instants[k] - instants[k - 1]);
            for (int i = 0; i < 3; i++) {
                float a = valeurs[(k - 1) * 3 + i];
                cible[ou + i] += a + (valeurs[k * 3 + i] - a) * part;
            }
        }
    }

    final float duree;
    final Mode mode;
    final Piste[] pistes;

    CreatureAnimation(float duree, Mode mode, Piste[] pistes) {
        this.duree = duree;
        this.mode = mode;
        this.pistes = pistes;
    }

    /** Instant à montrer après {@code secondes} : la boucle recommence, les autres tiennent leur dernière image. */
    float instant(double secondes) {
        if (secondes <= 0) return 0;
        return (float) (mode == Mode.BOUCLE ? secondes % duree : Math.min(secondes, duree));
    }

    /** Jouée une fois et terminée : la créature reprend sa marche ou son repos. */
    boolean finie(double secondes) { return mode == Mode.UNE_FOIS && secondes >= duree; }
}
