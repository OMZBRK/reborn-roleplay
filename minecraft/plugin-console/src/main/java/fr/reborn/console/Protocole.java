package fr.reborn.console;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Corps JSON des échanges avec l'API (PANEL_V3 §6.1 ; pont : CREATURES.md §4), sans réseau. */
final class Protocole {

    static final int VERSION = 1;
    static final int LIGNES_MAX = 200;
    static final int RESULTATS_MAX = 50;
    static final int ORDRES_MAX = 20;
    /** Sous les 256 Ko du contrat, avec un peu d'air. */
    static final int CORPS_MAX = 250_000;

    private static final long ATTENTE_MIN_MS = 1000;
    private static final long ATTENTE_MAX_MS = 60_000;
    /** Vie d'une commande côté API : jamais plus, quoi que dise la réponse. */
    private static final long VIE_MAX_MS = 30_000;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    /**
     * Réponse de l'API. {@code depuis} : dernière ligne qu'elle connaît pour cette session. {@code pont} : null si elle
     * n'en propose pas, ou s'il est illisible.
     */
    record Reponse(List<Commande> commandes, boolean ecoute, long depuis, long prochainMs, Pont.Demande pont) {

        long attenteMs() {
            return Math.clamp(prochainMs, ATTENTE_MIN_MS, ATTENTE_MAX_MS);
        }
    }

    /** La réponse telle qu'elle arrive. {@code expireA} et {@code maintenant} : ms Unix, à l'heure de l'API. */
    private record Recue(List<CommandeRecue> commandes, Long maintenant, boolean ecoute, long depuis,
                         long prochainMs, JsonElement pont) {}

    private record CommandeRecue(String id, String commande, String acteur, boolean proprietaire, long expireA) {}

    private record OrdreRecu(String id, String module, String action, JsonElement donnees, String acteur,
                             long expireA) {}

    private Protocole() {}

    /**
     * Les lignes les plus anciennes d'abord ; celles qui ne tiennent pas partiront à l'échange suivant.
     *
     * @param pont null si l'API ne l'a pas proposé : une API plus ancienne refuserait tout l'échange
     */
    static byte[] corps(String session, Etat etat, List<Ligne> lignes, List<Resultat> resultats, JsonObject pont) {
        JsonArray retenues = new JsonArray();
        JsonObject corps = new JsonObject();
        corps.addProperty("protocole", VERSION);
        corps.addProperty("session", session);
        corps.add("etat", GSON.toJsonTree(etat));
        corps.add("lignes", retenues);
        corps.add("resultats", json(resultats));
        if (pont != null) corps.add("pont", pont);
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
                .map(c -> new Commande(c.id(), c.commande(), c.acteur(), c.proprietaire(),
                        fin(c.expireA(), maintenant, envoyeNs)))
                .toList();
        return new Reponse(commandes, r.ecoute(), r.depuis(), r.prochainMs(), lirePont(r.pont(), maintenant, envoyeNs));
    }

    /** Un pont illisible vaut un pont absent : la console, elle, continue. Un ordre illisible est écarté seul. */
    private static Pont.Demande lirePont(JsonElement brut, long maintenant, long envoyeNs) {
        try {
            if (!(brut instanceof JsonObject pont) || pont.get("version").getAsInt() != Pont.VERSION) return null;
            Map<String, String> suivis = new HashMap<>();
            for (JsonElement e : liste(pont, "suivis")) {
                JsonObject suivi = e.getAsJsonObject();
                JsonElement empreinte = suivi.get("empreinte");
                suivis.put(suivi.get("module").getAsString(),
                        empreinte == null || empreinte.isJsonNull() ? null : empreinte.getAsString());
            }
            List<Ordre> ordres = new ArrayList<>();
            for (JsonElement e : liste(pont, "ordres")) {
                if (ordres.size() == ORDRES_MAX) break;
                Ordre o = lireOrdre(e, maintenant, envoyeNs);
                if (o != null) ordres.add(o);
            }
            return new Pont.Demande(suivis, ordres);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Ordre lireOrdre(JsonElement brut, long maintenant, long envoyeNs) {
        try {
            OrdreRecu o = GSON.fromJson(brut, OrdreRecu.class);
            if (o == null || o.id() == null || o.id().isBlank()) return null;
            return new Ordre(o.id(), o.module(), o.action(),
                    o.donnees() instanceof JsonObject donnees ? donnees : new JsonObject(), o.acteur(),
                    fin(o.expireA(), maintenant, envoyeNs));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static JsonArray liste(JsonObject json, String champ) {
        return json.get(champ) instanceof JsonArray liste ? liste : new JsonArray();
    }

    /** Fin de vie, en {@link System#nanoTime()}, d'une commande ou d'un ordre. */
    private static long fin(long expireA, long maintenant, long envoyeNs) {
        return envoyeNs + TimeUnit.MILLISECONDS.toNanos(Math.clamp(expireA - maintenant, 0, VIE_MAX_MS));
    }

    static JsonElement json(Object objet) {
        return GSON.toJsonTree(objet);
    }

    static byte[] octets(JsonElement json) {
        return GSON.toJson(json).getBytes(StandardCharsets.UTF_8);
    }
}
