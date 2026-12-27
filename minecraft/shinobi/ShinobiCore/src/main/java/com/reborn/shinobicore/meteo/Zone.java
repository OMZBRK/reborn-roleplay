package com.reborn.shinobicore.meteo;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;

/**
 * Zone ronde (plan horizontal) avec sa météo. Le monde est gardé par son nom : une zone attend un monde pas encore chargé.
 *
 * @param nom donné depuis le panel, ou null
 */
record Zone(int id, String nom, String monde, double x, double z, double rayon, Meteo meteo, String auteur) {

    static final int RAYON_MIN = 8, RAYON_MAX = 2000;

    /** Posée depuis le panel : gardée sur le disque, et {@code /meteo tous} ne l'efface pas. */
    boolean panel() { return meteo.panel(); }

    double distance(double px, double pz) {
        double dx = px - x, dz = pz - z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    String titre() { return "Zone n°" + id + (nom == null ? "" : " « " + nom + " »"); }

    /** La même forme dans le fichier et dans le détail envoyé au panel. */
    JsonObject json() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("nom", nom);
        o.addProperty("monde", monde);
        o.addProperty("x", (int) Math.floor(x));
        o.addProperty("z", (int) Math.floor(z));
        o.addProperty("rayon", Math.round(rayon));
        meteo.dans(o);
        o.addProperty("source", panel() ? "panel" : "jeu");
        o.addProperty("auteur", auteur);
        return o;
    }

    /** Une zone du fichier : seules celles du panel y sont. */
    static Zone lire(JsonObject o) {
        return new Zone(Champs.entier(o, "id", 1, Integer.MAX_VALUE), Champs.nom(o), Champs.monde(o),
                Champs.coordonnee(o, "x"), Champs.coordonnee(o, "z"), rayon(o),
                new Meteo(type(o), Meteo.intensite(o), Meteo.fin(o), true), Champs.auteur(Champs.texte(o, "auteur", 0, 64)));
    }

    static int rayon(JsonObject o) { return Champs.entier(o, "rayon", RAYON_MIN, RAYON_MAX); }

    /** Jamais « clair » : une zone sans météo cacherait celle du monde. */
    static byte type(JsonObject o) { return Meteo.type(o, Meteo.PLUIE); }
}
