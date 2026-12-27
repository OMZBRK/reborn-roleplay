package com.reborn.shinobicore.lumieres;

/** Un bloc, son monde par son nom. */
record Endroit(String monde, int x, int y, int z) {

    @Override
    public String toString() { return x + ", " + y + ", " + z + " (" + monde + ")"; }
}
