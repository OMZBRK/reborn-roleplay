package fr.reborn.console.carte;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import fr.reborn.console.carte.Tuile.Cle;

import java.util.ArrayList;
import java.util.List;

/** Le carré demandé par l'ordre {@code dessiner} : {@code rayon} blocs de chaque côté du centre. */
record Zone(String monde, int x, int z, int rayon) {

    static final int RAYON_MIN = 64;
    static final int RAYON_MAX = 1024;
    private static final int BORD_DU_MONDE = 30_000_000;

    /** Rien n'est cru : chaque champ est contrôlé. La phrase de l'exception est montrée au staff. */
    static Zone lire(JsonObject d) {
        if (!(d.get("monde") instanceof JsonPrimitive monde) || !monde.isString()) {
            throw new IllegalArgumentException("monde : texte attendu.");
        }
        return new Zone(monde.getAsString(), entier(d, "x", -BORD_DU_MONDE, BORD_DU_MONDE),
                entier(d, "z", -BORD_DU_MONDE, BORD_DU_MONDE), entier(d, "rayon", RAYON_MIN, RAYON_MAX));
    }

    private static int entier(JsonObject d, String nom, int min, int max) {
        if (d.get(nom) instanceof JsonPrimitive p && p.isNumber()) {
            double v = p.getAsDouble();
            if (v == Math.rint(v) && v >= min && v <= max) return (int) v;
        }
        throw new IllegalArgumentException(nom + " : nombre entier de " + min + " à " + max + ".");
    }

    /** Nombre de terrains. */
    int total() {
        return ((x + rayon >> 4) - (x - rayon >> 4) + 1) * ((z + rayon >> 4) - (z - rayon >> 4) + 1);
    }

    /** 81 au plus, dans l'ordre du dessin. @param nom le vrai nom du monde : le serveur le trouve aussi en majuscules */
    List<Cle> tuiles(String nom) {
        List<Cle> liste = new ArrayList<>();
        for (int tz = z - rayon >> 8; tz <= z + rayon >> 8; tz++) {
            for (int tx = x - rayon >> 8; tx <= x + rayon >> 8; tx++) liste.add(new Cle(nom, tx, tz));
        }
        return liste;
    }

    /** Les terrains de la zone dans cette tuile, dans l'ordre du dessin. Les 16 641 d'un coup se verraient sur un tic. */
    List<Morceau> morceaux(Cle t) {
        List<Morceau> liste = new ArrayList<>();
        for (int cz = Math.max(z - rayon >> 4, t.tz() << 4); cz <= Math.min(z + rayon >> 4, (t.tz() << 4) + 15); cz++) {
            for (int cx = Math.max(x - rayon >> 4, t.tx() << 4); cx <= Math.min(x + rayon >> 4, (t.tx() << 4) + 15); cx++) {
                liste.add(new Morceau(t.monde(), cx, cz));
            }
        }
        return liste;
    }
}
