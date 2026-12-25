package fr.reborn.console;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Corps JSON des échanges avec l'API (PANEL_V3 §6.1), sans réseau. */
final class Protocole {

    static final int VERSION = 1;
    static final int LIGNES_MAX = 200;
    static final int RESULTATS_MAX = 50;
    /** Sous les 256 Ko du contrat, avec un peu d'air. */
    static final int CORPS_MAX = 250_000;

    private static final long ATTENTE_MIN_MS = 1000;
    private static final long ATTENTE_MAX_MS = 60_000;
    /** Vie d'une commande côté API : jamais plus, quoi que dise la réponse. */
    private static final long VIE_MAX_MS = 30_000;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    /** Réponse de l'API. {@code depuis} : dernière ligne qu'elle connaît pour cette session. */
    record Reponse(List<Commande> commandes, boolean ecoute, long depuis, long prochainMs) {

        long attenteMs() {
            return Math.clamp(prochainMs, ATTENTE_MIN_MS, ATTENTE_MAX_MS);
        }
    }

    /** La réponse telle qu'elle arrive. {@code expireA} et {@code maintenant} : ms Unix, à l'heure de l'API. */
    private record Recue(List<CommandeRecue> commandes, Long maintenant, boolean ecoute, long depuis,
                         long prochainMs) {}

    private record CommandeRecue(String id, String commande, String acteur, boolean proprietaire, long expireA) {}

    private Protocole() {}

    /** Les lignes les plus anciennes d'abord ; celles qui ne tiennent pas partiront à l'échange suivant. */
    static byte[] corps(String session, Etat etat, List<Ligne> lignes, List<Resultat> resultats) {
        JsonArray retenues = new JsonArray();
        JsonObject corps = new JsonObject();
        corps.addProperty("protocole", VERSION);
        corps.addProperty("session", session);
        corps.add("etat", GSON.toJsonTree(etat));
        corps.add("lignes", retenues);
        corps.add("resultats", GSON.toJsonTree(resultats));
        int place = CORPS_MAX - octets(corps).length;
        for (Ligne ligne : lignes) {
            JsonElement json = GSON.toJsonTree(ligne);
            place -= octets(json).length + 1;
            if (place < 0) break;
            retenues.add(json);
        }
        return octets(corps);
    }

    /**
     * Lit une réponse dont la signature est déjà vérifiée. Exception si elle ne suit pas le contrat.
     *
     * <p>L'horloge du serveur ne sert jamais : le temps qui reste vient des deux heures de l'API, et se compte depuis
     * l'envoi de la requête. Une réponse lente raccourcit donc la vie d'une commande, sans jamais l'allonger.
     *
     * @param envoyeNs {@link System#nanoTime()} juste avant l'envoi de la requête
     */
    static Reponse lire(byte[] corps, long envoyeNs) {
        Recue r = GSON.fromJson(new String(corps, StandardCharsets.UTF_8), Recue.class);
        if (r == null) throw new IllegalArgumentException("réponse vide");
        if (r.maintenant() == null) throw new IllegalArgumentException("réponse sans heure");
        long maintenant = r.maintenant();
        List<Commande> commandes = r.commandes() == null ? List.of() : r.commandes().stream()
                .filter(Objects::nonNull).filter(c -> c.id() != null && !c.id().isBlank())
                .map(c -> new Commande(c.id(), c.commande(), c.acteur(), c.proprietaire(), envoyeNs
                        + TimeUnit.MILLISECONDS.toNanos(Math.clamp(c.expireA() - maintenant, 0, VIE_MAX_MS))))
                .toList();
        return new Reponse(commandes, r.ecoute(), r.depuis(), r.prochainMs());
    }

    private static byte[] octets(JsonElement json) {
        return GSON.toJson(json).getBytes(StandardCharsets.UTF_8);
    }
}
