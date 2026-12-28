package fr.reborn.hud.meteo;

/**
 * Distances de notre brouillard selon la météo, sans rien du jeu (testées à part, {@code MeteoCourbesTest}). Lues par
 * {@code FogRendererMeteoMixin}, qui le pose, et par {@code lumiere/LumiereLien}, qui les dit à Reborn Light : on voit aussi
 * loin dans toutes les lumières.
 */
public final class MeteoCourbes {

    /** Fin du brouillard de l'air dans le jeu par temps clair (attribut {@code visual/fog_end_distance}). */
    public static final float AIR = 1024f;

    private MeteoCourbes() {}

    /**
     * Visibilité (blocs) du blizzard et de la tempête de sable selon l'intensité — <b>même courbe que le plugin</b>
     * ({@code MeteoCommand.visibilite}) : 100 % → 6 blocs, 90 % → ~8, 75 % → 12, 55 % → ~21, 25 % → ~48.
     */
    public static float visibilite(float i) {
        return (float) (6.0 * Math.exp(4.0 * Math.log(2.0) * (1.0 - Math.max(0f, Math.min(1f, i)))));
    }

    /**
     * Distance où notre brouillard est plein (plus rien ne se voit au-delà), fondue depuis celle du jeu.
     *
     * @param type  une des constantes de {@link MeteoClient}, sauf {@link MeteoClient#CLAIR}
     * @param i     0 à 1, fondus compris ({@link MeteoClient#intensite()})
     * @param air   fin du brouillard de l'air du jeu
     * @param rendu fin du voile de la distance de rendu (la pluie part de lui)
     */
    public static float fin(byte type, float i, float air, float rendu) {
        return switch (type) {
            // mur de neige / de sable : la visibilité suit l'intensité (courbe partagée avec le plugin)
            case MeteoClient.BLIZZARD, MeteoClient.TEMPETE -> lerpDistance(air, visibilite(i) * 1.15f, Math.min(1f, i * 3f));
            // petit vent (~25 %) : ~100 blocs, vent moyen (~55 %) : ~48, grosse tempête (~90 %) : ~17, 100 % : 12
            case MeteoClient.SABLE ->
                lerpDistance(air, (float) (140f * Math.pow(12f / 140f, Math.pow(i, 1.4))), Math.min(1f, i * 4f));
            case MeteoClient.PLUIE -> lerpDistance(rendu, 40f, i * i * (3f - 2f * i));
            // brume : fondu depuis le brouillard normal (pas de saut)
            default -> lerpDistance(air, (float) (72f * Math.pow(5f / 72f, i)), Math.min(1f, i * 4f));
        };
    }

    /** Fondu entre deux distances en densité (1/d) : le brouillard s'épaissit dès le début du fondu. */
    private static float lerpDistance(float a, float b, float t) {
        float da = 1f / Math.max(a, 0.01f), db = 1f / Math.max(b, 0.01f);
        return 1f / (da + (db - da) * t);
    }
}
