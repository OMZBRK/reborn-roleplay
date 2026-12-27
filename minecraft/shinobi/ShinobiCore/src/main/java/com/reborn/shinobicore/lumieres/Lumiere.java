package com.reborn.shinobicore.lumieres;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;

/**
 * Une lumière posée.
 *
 * @param nom     donné par le staff, ou null
 * @param allumee ce que le staff veut : le bloc peut manquer quand même (cassé, recouvert), voir {@link Lumieres#verifier}
 */
record Lumiere(int id, String nom, Endroit ou, int niveau, boolean allumee, String auteur, long poseeA) {

    static final int NIVEAU_MAX = 15;

    Lumiere avec(String nom, int niveau, boolean allumee) {
        return new Lumiere(id, nom, ou, niveau, allumee, auteur, poseeA);
    }

    String titre() { return "Lumière n°" + id + (nom == null ? "" : " « " + nom + " »"); }

    /** Distance au centre du bloc. */
    double distance(double x, double y, double z) {
        double dx = ou.x() + 0.5 - x, dy = ou.y() + 0.5 - y, dz = ou.z() + 0.5 - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** La même forme dans le fichier et dans le détail envoyé au panel. */
    JsonObject json() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("nom", nom);
        o.addProperty("monde", ou.monde());
        o.addProperty("x", ou.x());
        o.addProperty("y", ou.y());
        o.addProperty("z", ou.z());
        o.addProperty("niveau", niveau);
        o.addProperty("allumee", allumee);
        o.addProperty("auteur", auteur);
        o.addProperty("poseeA", poseeA);
        return o;
    }

    static Lumiere lire(JsonObject o) {
        return new Lumiere(Champs.entier(o, "id", 1, Integer.MAX_VALUE), Champs.nom(o),
                new Endroit(Champs.monde(o), Champs.coordonnee(o, "x"), hauteur(o), Champs.coordonnee(o, "z")), niveau(o),
                Champs.booleen(o, "allumee"), Champs.auteur(Champs.texte(o, "auteur", 0, 64)), Champs.instant(o, "poseeA"));
    }

    static int niveau(JsonObject o) { return Champs.entier(o, "niveau", 1, NIVEAU_MAX); }

    static int hauteur(JsonObject o) { return Champs.entier(o, "y", -2048, 2048); }
}
