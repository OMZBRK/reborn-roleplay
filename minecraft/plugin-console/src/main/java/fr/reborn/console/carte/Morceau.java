package fr.reborn.console.carte;

import java.util.Comparator;

/** Un terrain de 16 × 16 blocs, par ses coordonnées de terrain. */
record Morceau(String monde, int x, int z) {

    /** Tuile par tuile, et le nord d'abord : le relief d'un morceau se lit sur son voisin du nord, déjà dessiné. */
    static final Comparator<Morceau> ORDRE = Comparator.comparing(Morceau::monde)
            .thenComparingInt(m -> m.z >> 4).thenComparingInt(m -> m.x >> 4)
            .thenComparingInt(Morceau::z).thenComparingInt(Morceau::x);

    /** Le décalage arrondit vers le bas, coordonnées négatives comprises : le terrain -1 est dans la tuile -1. */
    Tuile.Cle tuile() {
        return new Tuile.Cle(monde, x >> 4, z >> 4);
    }

    Morceau nord() {
        return new Morceau(monde, x, z - 1);
    }
}
