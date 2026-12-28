package fr.reborn.hud.audit;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Repères du banc de la lumière : un pilier noir tous les 4 blocs, jusqu'à 48, pour savoir jusqu'où l'on voit dans une
 * tempête et le comparer d'une lumière à l'autre. Sans rien du jeu ({@code LumiereReperesTest}).
 */
final class LumiereReperes {

    /**
     * Part de noir sous laquelle un pilier est perdu dans le brouillard. Assez haut pour que les flocons et les gouttes qui
     * passent devant ne comptent pas pour un pilier.
     */
    static final double SEUIL = 0.10;
    /** Écart de distance accepté entre deux lumières, en pour cent (équité entre joueurs). */
    static final double ECART_MAX = 15.0;

    /** Sens du regard de chaque pilier, en degrés : les plus proches, larges à l'image, sur les bords ; les lointains au centre. */
    private static final double[] ANGLES = {-40, 31, -24, 19, -16, 13, -10, 7.5, -6.2, 4.5, -2.6, 1.2};

    /** Distances des mannequins de l'épreuve {@code equite} : de tout près au bord du brouillard de pluie. */
    static final int[] MANNEQUINS = {8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40, 44};
    /** Écart de clarté du sol proche accepté face à la Normale, en pour cent de ce que l'écran montre. */
    static final double ECART_SOL = 30.0;

    /** Sens du regard d'un mannequin, en degrés : un tous les 6 degrés, dans le désordre, pour qu'aucun n'en cache un autre. */
    static double angleMannequin(int i) { return -39 + 6 * (i % 2 == 0 ? i / 2 : i / 2 + 7); }

    private LumiereReperes() {}

    /** @param dx blocs devant la caméra (vers l'est) ; {@code dz} blocs vers sa droite */
    record Repere(int distance, int dx, int dz) {}

    static final List<Repere> TOUS = IntStream.range(0, ANGLES.length).mapToObj(i -> {
        int d = 4 * (i + 1);
        double a = Math.toRadians(ANGLES[i]);
        return new Repere(d, (int) Math.round(d * Math.cos(a)), (int) Math.round(d * Math.sin(a)));
    }).toList();

    /** Part de noir qui reste au pilier face au brouillard juste à côté : 1 bien visible, 0 confondu (0 aussi sur fond noir). */
    static double contraste(double pilier, double fond) {
        return fond <= 0 ? 0 : Math.max(0, 1 - pilier / fond);
    }

    /**
     * Distance où un pilier disparaît : entre le dernier encore visible et le premier perdu.
     *
     * @param contrastes un par repère de {@link #TOUS} ; NaN : pas mesuré (hors de l'image)
     * @return NaN si le premier pilier mesuré est déjà perdu ; la distance du dernier s'ils se voient tous
     */
    static double vue(double[] contrastes) {
        double d0 = Double.NaN, c0 = 0;
        for (int i = 0; i < contrastes.length; i++) {
            double c = contrastes[i], d = TOUS.get(i).distance();
            if (Double.isNaN(c)) continue;
            if (c < SEUIL) return Double.isNaN(d0) ? Double.NaN : d0 + (d - d0) * (c0 - SEUIL) / (c0 - c);
            d0 = d;
            c0 = c;
        }
        return d0;
    }
}
