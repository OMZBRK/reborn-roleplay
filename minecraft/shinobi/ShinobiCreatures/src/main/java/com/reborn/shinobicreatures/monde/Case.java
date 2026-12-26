package com.reborn.shinobicreatures.monde;

/** Un carré de 64 × 64 blocs d'un monde : l'unité du comptage, du réveil et du repeuplement. */
public record Case(String monde, int x, int z) {

    public static final int COTE = 64;

    public static int coord(double bloc) { return (int) Math.floor(bloc) >> 6; }

    public static Case de(String monde, double x, double z) { return new Case(monde, coord(x), coord(z)); }
}
