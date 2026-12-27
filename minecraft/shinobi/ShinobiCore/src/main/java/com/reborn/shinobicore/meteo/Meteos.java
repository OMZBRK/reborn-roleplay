package com.reborn.shinobicore.meteo;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.FichierJson;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Tout ce qui est posé, et ce qui en résulte à un endroit. Sans rien du serveur : les lieux et l'heure sont donnés. */
final class Meteos {

    private static final String LISTE = "zones";
    /** Distingue dans la liste une météo globale ou de monde d'une zone. */
    private static final String PORTEE = "portee", GLOBALE = "globale", MONDE = "monde";

    private Meteo globale = Meteo.CLAIRE;
    private final Map<String, Meteo> mondes = new HashMap<>();
    /** Dans l'ordre de pose : la dernière posée l'emporte. */
    private final List<Zone> zones = new ArrayList<>();
    private final Map<UUID, Meteo> individuelles = new HashMap<>();
    private int prochain = 1;
    /** Augmente à chaque changement de ce que voit le panel (globale, mondes, zones), échéance comprise. */
    private int revision;

    Meteo globale() { return globale; }

    Map<String, Meteo> mondes() { return Collections.unmodifiableMap(mondes); }

    List<Zone> zones() { return Collections.unmodifiableList(zones); }

    Map<UUID, Meteo> individuelles() { return Collections.unmodifiableMap(individuelles); }

    int revision() { return revision; }

    /* ------------------------------------------------------------------ pose */

    /** Météo globale : efface tout le reste, sauf les zones du panel, posées pour durer. */
    void tous(Meteo m) {
        globale = m;
        mondes.clear();
        individuelles.clear();
        zones.removeIf(z -> !z.panel());
        noter(true);
    }

    /** @param m null = retirer celle de ce monde */
    void monde(String monde, Meteo m) {
        if (m == null) mondes.remove(monde);
        else mondes.put(monde, m);
        noter(true);
    }

    /** @param m null = retirer celle de ce joueur */
    void joueur(UUID joueur, Meteo m) {
        if (m == null) individuelles.remove(joueur);
        else individuelles.put(joueur, m);
    }

    Zone ajouter(String nom, String monde, double x, double z, double rayon, Meteo m, String auteur) {
        Zone zone = new Zone(prochain++, nom, monde, x, z, rayon, m, auteur);
        zones.add(zone);
        noter(true);
        return zone;
    }

    Zone zone(int id) { return zones.stream().filter(z -> z.id() == id).findFirst().orElse(null); }

    /** Garde sa place dans l'ordre de pose. */
    void remplacer(Zone zone) {
        zones.replaceAll(z -> z.id() == zone.id() ? zone : z);
        noter(true);
    }

    void retirer(int id) { noter(zones.removeIf(z -> z.id() == id)); }

    /** Retire les zones où l'on se trouve. */
    int retirerIci(String monde, double x, double z) {
        int avant = zones.size();
        noter(zones.removeIf(o -> o.monde().equals(monde) && o.distance(x, z) <= o.rayon()));
        return avant - zones.size();
    }

    /** @return vrai si une météo est arrivée à son terme, hors celles des joueurs */
    boolean expirer(long now) {
        individuelles.values().removeIf(m -> m.expiree(now));
        boolean finie = globale.expiree(now);
        if (finie) globale = Meteo.CLAIRE;
        finie |= mondes.values().removeIf(m -> m.expiree(now));
        finie |= zones.removeIf(z -> z.meteo().expiree(now));
        return noter(finie);
    }

    private boolean noter(boolean change) {
        if (change) revision++;
        return change;
    }

    /* ------------------------------------------------------------------ fichier */

    void lire(FichierJson fichier) {
        FichierJson.Lu<Runnable> lu = fichier.lire(LISTE, this::lireUne);
        lu.elements().forEach(Runnable::run);
        prochain = Math.max(lu.prochain(), zones.stream().mapToInt(Zone::id).max().orElse(0) + 1);
    }

    /** @return ce qui remet en place cet élément du fichier */
    private Runnable lireUne(JsonObject o) {
        if (!o.has(PORTEE)) {
            Zone zone = Zone.lire(o);
            return () -> zones.add(zone);
        }
        Meteo m = Meteo.large(o, Meteo.fin(o));
        switch (Champs.texte(o, PORTEE, 1, 20)) {
            case GLOBALE -> { return () -> globale = m; }
            case MONDE -> {
                String monde = Champs.monde(o);
                return () -> mondes.put(monde, m);
            }
            default -> throw new Champs.Invalide(PORTEE + " : " + GLOBALE + " ou " + MONDE + ".");
        }
    }

    /** Seulement ce qui vient du panel. */
    CompletableFuture<Boolean> ecrire(FichierJson fichier) {
        List<JsonObject> gardes = new ArrayList<>();
        if (globale.panel()) gardes.add(globale.dans(portee(GLOBALE)));
        mondes.forEach((monde, m) -> {
            if (!m.panel()) return;
            JsonObject o = portee(MONDE);
            o.addProperty("monde", monde);
            gardes.add(m.dans(o));
        });
        for (Zone zone : zones) if (zone.panel()) gardes.add(zone.json());
        return fichier.ecrire(LISTE, prochain, gardes.stream());
    }

    private static JsonObject portee(String portee) {
        JsonObject o = new JsonObject();
        o.addProperty(PORTEE, portee);
        return o;
    }

    /* ------------------------------------------------------------------ résolution */

    /** Météo effective d'un joueur : {type, intensité}. Joueur &gt; zone &gt; monde &gt; globale. */
    float[] effective(UUID joueur, String monde, double x, double z, double bord) {
        Meteo ind = individuelles.get(joueur);
        if (ind != null) return new float[]{ind.type(), ind.intensite()};
        return auLieu(monde, x, z, bord);
    }

    /** Météo de tout le monde à cet endroit : {type, intensité}. {@code bord} : part du rayon où la zone se fond. */
    float[] auLieu(String monde, double x, double z, double bord) {
        Zone meilleure = null;
        float facteur = 0f;
        for (Zone zone : zones) {
            if (!zone.monde().equals(monde)) continue;
            double d = zone.distance(x, z);
            if (d > zone.rayon()) continue;
            // dernière posée = prioritaire
            meilleure = zone;
            double u = (zone.rayon() - d) / (zone.rayon() * bord);           // 0 au bord, 1 à l'intérieur
            u = Math.max(0, Math.min(1, u));
            facteur = (float) (u * u * (3 - 2 * u));
        }
        if (meilleure != null && facteur > 0.02f) {
            return new float[]{meilleure.meteo().type(), meilleure.meteo().intensite() * facteur};
        }
        Meteo m = mondes.getOrDefault(monde, globale);
        return new float[]{m.type(), m.intensite()};
    }
}
