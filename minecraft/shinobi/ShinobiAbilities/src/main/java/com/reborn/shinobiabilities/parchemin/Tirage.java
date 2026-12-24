package com.reborn.shinobiabilities.parchemin;

/**
 * Ce qui sort des bibliothèques selon les emplacements de techniques. Allumés, on se bat avec les techniques du moteur de
 * combat : un rouleau d'{@code abilities.yml} n'apprendrait rien à poser. Éteints, c'est l'inverse : une technique du combat
 * se lance sans l'avoir apprise, son rouleau ne servirait à rien.
 */
public final class Tirage {

    private Tirage() {}

    /**
     * @param emplacements le système est allumé
     * @param duCombat     la technique vient du moteur de combat
     * @param anciennes    {@code parchemins.anciennes-techniques} : garder celles d'{@code abilities.yml} une fois allumé
     */
    public static boolean permis(boolean emplacements, boolean duCombat, boolean anciennes) {
        return emplacements ? duCombat || anciennes : !duCombat;
    }
}
