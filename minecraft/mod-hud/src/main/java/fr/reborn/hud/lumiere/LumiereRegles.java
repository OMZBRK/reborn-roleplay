package fr.reborn.hud.lumiere;

import fr.reborn.hud.meteo.MeteoClient;

/** Petits calculs de l'entente avec Reborn Light, sans rien du jeu (testés à part, {@code LumiereReglesTest}). */
public final class LumiereRegles {

    private LumiereRegles() {}

    /**
     * Voile posé sur le soleil par notre météo, 0 (plein soleil) à 1 (ni soleil direct ni ombres au sol). Le blizzard et
     * la tempête de sable sont des murs : plus de soleil dès la moitié de leur force. La pluie et le vent de sable
     * laissent un reste de jour, la brume presque rien.
     *
     * @param type      une des constantes de {@link MeteoClient}
     * @param intensite 0 à 1, fondus compris ({@link MeteoClient#intensite()})
     */
    public static float voile(byte type, float intensite) {
        return switch (type) {
            case MeteoClient.PLUIE -> monte(intensite, 0.85f, 0.8f);
            case MeteoClient.SABLE -> monte(intensite, 0.7f, 0.9f);
            case MeteoClient.BRUME -> monte(intensite, 0.9f, 0.7f);
            case MeteoClient.BLIZZARD, MeteoClient.TEMPETE -> monte(intensite, 1f, 0.5f);
            default -> 0f;
        };
    }

    /** Monte tout droit de 0 jusqu'à {@code plafond}, atteint quand l'intensité vaut {@code plein}. */
    private static float monte(float intensite, float plafond, float plein) {
        if (!(intensite > 0f)) return 0f;   // zéro, négatif ou NaN
        return plafond * Math.min(1f, intensite / plein);
    }

    /** Hauteur du soleil une fois le ciel penché : {@code haut} est sa hauteur sans pencher (cosinus de son angle). */
    public static float hautPenche(float haut, float degres) {
        return (float) (haut * Math.cos(Math.toRadians(degres)));
    }

    /** Écart du soleil penché vers le sud (+Z). */
    public static float sudPenche(float haut, float degres) {
        return (float) (haut * Math.sin(Math.toRadians(degres)));
    }
}
