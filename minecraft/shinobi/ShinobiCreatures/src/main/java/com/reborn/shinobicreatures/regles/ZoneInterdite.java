package com.reborn.shinobicreatures.regles;

/** Rectangle où la faune n'apparaît pas et ne chasse pas toute seule (village, hôpital), sur toute la hauteur. */
public record ZoneInterdite(String nom, String monde, int x1, int z1, int x2, int z2) {

    public boolean contient(String monde, double x, double z) {
        return this.monde.equals(monde)
                && x >= Math.min(x1, x2) && x < Math.max(x1, x2) + 1.0
                && z >= Math.min(z1, z2) && z < Math.max(z1, z2) + 1.0;
    }

    /** Amène ce point un bloc au-delà du bord. {@code cote} : 0 ouest, 1 est, 2 nord, 3 sud. */
    void franchir(double[] p, int cote) {
        switch (cote) {
            case 0 -> p[0] = Math.min(x1, x2) - 1.0;
            case 1 -> p[0] = Math.max(x1, x2) + 2.0;
            case 2 -> p[1] = Math.min(z1, z2) - 1.0;
            default -> p[1] = Math.max(z1, z2) + 2.0;
        }
    }
}
