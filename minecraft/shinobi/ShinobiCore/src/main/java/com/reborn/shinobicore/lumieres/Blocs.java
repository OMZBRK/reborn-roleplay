package com.reborn.shinobicore.lumieres;

import java.util.concurrent.CompletionStage;

/** Ce que les lumières demandent au monde, séparé de Bukkit pour être essayé sans serveur. Fil principal. */
interface Blocs {

    enum Genre { AIR, LUMIERE, LIQUIDE, BLOC }

    /** Le nom exact d'un monde chargé (le serveur ignore les majuscules, nos listes non), ou null. */
    String monde(String nom);

    /** Charge le terrain, sans jamais le générer. Faux s'il n'existe pas ; répond sur le fil principal, terrain chargé. */
    CompletionStage<Boolean> charger(String monde, int x, int z);

    /** Hauteur du bloc le plus haut, ou null au-dessus du vide. */
    Integer sol(String monde, int x, int z);

    boolean dansLeMonde(Endroit e);

    Genre lire(Endroit e);

    /** Pose le bloc lumière, ou règle le niveau de celui qui s'y trouve. */
    void poser(Endroit e, int niveau);

    void enlever(Endroit e);
}
