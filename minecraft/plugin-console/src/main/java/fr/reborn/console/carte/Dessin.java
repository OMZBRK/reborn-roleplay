package fr.reborn.console.carte;

/** Un morceau vu du ciel : la couleur du bloc le plus haut, éclaircie ou assombrie par le relief, comme les cartes du jeu. */
final class Dessin {

    /** Ce que le dessin lit d'un terrain. {@code x} et {@code z} de 0 à 15 ; {@code haut} exclu. */
    interface Colonnes {
        int bas();

        int haut();

        /** Hauteur du bloc plein ou liquide le plus haut ; plus bas que {@link #bas()} si la colonne est vide. */
        int sommet(int x, int z);

        /** Couleur de carte, RVB ; 0 pour un bloc qui ne s'y voit pas (air, verre). */
        int couleur(int x, int y, int z);
    }

    static final int COTE = 16;
    static final int EAU = 0x4040FF;
    /** Fleurs, neige fine et canne à sucre dépassent du « sommet », qui ne compte que ce qui arrête un joueur. */
    private static final int PLANTES = 4;
    /** Au-delà, l'eau est à son plus sombre. */
    private static final int FOND = 15;

    // Les trois clartés des cartes du jeu, sur 255.
    private static final int MONTE = 255;
    private static final int PLAT = 220;
    private static final int DESCEND = 180;

    private Dessin() {}

    /**
     * Pixels ARVB, rangée par rangée, le nord en haut. Une colonne vide reste transparente.
     *
     * @param nord  hauteurs de la dernière rangée du morceau au nord ({@link #bordSud}), ou null si on ne les a pas
     * @param avant pixels actuels de la première rangée ; lus seulement sans {@code nord}
     */
    static int[] pixels(Colonnes c, int[] nord, int[] avant) {
        int[] pixels = new int[COTE * COTE];
        for (int z = 0; z < COTE; z++) {
            for (int x = 0; x < COTE; x++) {
                int sommet = c.sommet(x, z);
                int y = Math.min(sommet + PLANTES, c.haut() - 1);
                int couleur = 0;
                while (y >= c.bas() && (couleur = c.couleur(x, y, z)) == 0) y--;
                if (couleur == 0) continue;
                // Voisin inconnu : la pente continue. Le croire plat tracerait une ligne à chaque bord.
                int voisin = z > 0 ? c.sommet(x, z - 1) : nord != null ? nord[x] : 2 * sommet - c.sommet(x, 1);
                int clarte = couleur == EAU ? MONTE - 8 * profondeur(c, x, y, z)
                        : sommet > voisin ? MONTE : sommet < voisin ? DESCEND : PLAT;
                // Le relief déjà dessiné vaut mieux qu'une supposition : le terrain n'a pas changé, sa tuile non plus.
                pixels[z * COTE + x] = z == 0 && nord == null && memeBloc(avant[x], couleur) ? avant[x]
                        : teinter(couleur, clarte);
            }
        }
        return pixels;
    }

    static int[] bordSud(Colonnes c) {
        int[] bord = new int[COTE];
        for (int x = 0; x < COTE; x++) bord[x] = c.sommet(x, COTE - 1);
        return bord;
    }

    private static int profondeur(Colonnes c, int x, int surface, int z) {
        int n = 1;
        while (n < FOND && surface - n >= c.bas() && c.couleur(x, surface - n, z) == EAU) n++;
        return n;
    }

    /** Vrai si ce pixel montre déjà ce bloc, à l'une des trois clartés du relief. */
    private static boolean memeBloc(int pixel, int couleur) {
        return pixel == teinter(couleur, MONTE) || pixel == teinter(couleur, PLAT) || pixel == teinter(couleur, DESCEND);
    }

    private static int teinter(int couleur, int clarte) {
        int r = (couleur >> 16 & 0xFF) * clarte / 255;
        int v = (couleur >> 8 & 0xFF) * clarte / 255;
        int b = (couleur & 0xFF) * clarte / 255;
        return 0xFF000000 | r << 16 | v << 8 | b;
    }
}
