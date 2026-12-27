package fr.reborn.console.carte;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** L'état montré au panel chaque seconde. RebornConsole jette un état de plus de 16 Ko : les listes s'arrêtent avant. */
final class EtatCarte {

    static final int JOUEURS_MAX = 100;
    private static final int OCTETS_MONDES = 4 * 1024;
    /** Mondes et joueurs ensemble ; le reste de l'état tient dans la marge. */
    private static final int OCTETS_LISTES = 15 * 1024;

    record Joueur(UUID uuid, String pseudo, String monde, int x, int y, int z) {}

    /** Le dessin demandé par le panel. {@code fait} et {@code total} : en morceaux de 16 × 16 blocs. */
    record Avancee(String monde, int fait, int total) {}

    private EtatCarte() {}

    /**
     * @param mondes  nom → dessinable
     * @param travail null si aucun dessin n'est en cours
     */
    static JsonObject json(Map<String, Boolean> mondes, List<Joueur> joueurs, Avancee travail, int attente) {
        JsonObject etat = new JsonObject();
        int pris = joindre(etat, "mondes", OCTETS_MONDES, mondes.entrySet().stream().map(m -> {
            JsonObject o = new JsonObject();
            o.addProperty("nom", m.getKey());
            o.addProperty("dessinable", m.getValue());
            return o;
        }).toList());
        joindre(etat, "joueurs", OCTETS_LISTES - pris, joueurs.stream().limit(JOUEURS_MAX).map(j -> {
            JsonObject o = new JsonObject();
            o.addProperty("uuid", j.uuid().toString());
            o.addProperty("pseudo", j.pseudo());
            o.addProperty("monde", j.monde());
            o.addProperty("x", j.x());
            o.addProperty("y", j.y());
            o.addProperty("z", j.z());
            return o;
        }).toList());
        JsonObject avancee = null;
        if (travail != null) {
            avancee = new JsonObject();
            avancee.addProperty("monde", travail.monde());
            avancee.addProperty("fait", travail.fait());
            avancee.addProperty("total", travail.total());
        }
        etat.add("travail", avancee);
        etat.addProperty("attente", attente);
        return etat;
    }

    /** Joint ce qui tient ; rend la place prise. */
    private static int joindre(JsonObject etat, String champ, int place, List<JsonObject> elements) {
        JsonArray liste = new JsonArray();
        etat.add(champ, liste);
        int pris = 0;
        for (JsonObject o : elements) {
            int taille = o.toString().getBytes(StandardCharsets.UTF_8).length + 1;
            if (pris + taille > place) break;
            pris += taille;
            liste.add(o);
        }
        return pris;
    }
}
