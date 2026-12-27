package com.reborn.shinobicore.panel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.reborn.shinobicore.character.repository.FichiersPersonnages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Un petit fichier JSON d'éléments numérotés : {@code { version, prochain, <liste>: [] }}. Lu au démarrage, réécrit en
 * entier à chaque changement, jamais sur le fil principal.
 */
public final class FichierJson {

    private static final Gson JOLI = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();

    /** @param prochain premier numéro jamais donné : une page restée ouverte ne doit pas viser un autre élément */
    public record Lu<T>(int prochain, List<T> elements) {}

    private final Path chemin;
    private final Executor disque;
    private final Consumer<String> avis;
    /** Fichier abîmé qu'on n'a pas pu copier à côté : on ne l'écrase pas. */
    private volatile boolean bloque;
    private volatile String surDisque;

    /** @param disque un seul fil, pour que les écritures restent dans l'ordre */
    public FichierJson(Path chemin, Executor disque, Consumer<String> avis) {
        this.chemin = chemin;
        this.disque = disque;
        this.avis = avis;
    }

    /** Ne lève jamais. Un élément illisible ne perd pas les autres ; le fichier d'origine est alors copié à côté. */
    public <T> Lu<T> lire(String liste, Function<JsonObject, T> lecteur) {
        List<T> elements = new ArrayList<>();
        int prochain = 1;
        if (!Files.exists(chemin)) return new Lu<>(prochain, elements);
        String abime = null;
        try {
            String texte = Files.readString(chemin);
            JsonObject o = Champs.objet(JsonParser.parseString(texte), "fichier");
            for (JsonElement e : Champs.liste(o, liste)) {
                try {
                    elements.add(lecteur.apply(Champs.objet(e, liste)));
                } catch (Champs.Invalide i) {
                    abime = i.getMessage();
                }
            }
            prochain = Champs.entier(o, "prochain", 1, Integer.MAX_VALUE);
            surDisque = texte;
        } catch (IOException | JsonParseException | Champs.Invalide e) {
            abime = e.getMessage();
        }
        if (abime != null) garderACote(abime);
        return new Lu<>(prochain, elements);
    }

    private void garderACote(String raison) {
        Path copie = chemin.resolveSibling(chemin.getFileName() + ".corrompu-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        try {
            Files.copy(chemin, copie, StandardCopyOption.REPLACE_EXISTING);
            avis.accept(chemin.getFileName() + " abîmé (" + raison + "), gardé sous le nom " + copie.getFileName() + ".");
        } catch (IOException e) {
            bloque = true;
            avis.accept(chemin.getFileName() + " abîmé (" + raison + ") et impossible à copier : il ne sera pas réécrit.");
        }
    }

    /** Vrai une fois le contenu sur le disque. */
    public CompletableFuture<Boolean> ecrire(String liste, int prochain, Stream<JsonObject> elements) {
        JsonObject o = new JsonObject();
        o.addProperty("version", 1);
        o.addProperty("prochain", prochain);
        JsonArray a = new JsonArray();
        elements.forEach(a::add);
        o.add(liste, a);
        String texte = JOLI.toJson(o);
        return CompletableFuture.supplyAsync(() -> {
            if (bloque) return false;
            if (texte.equals(surDisque)) return true;
            try {
                FichiersPersonnages.ecritureAtomique(chemin, texte);
                surDisque = texte;
                return true;
            } catch (IOException e) {
                avis.accept(chemin.getFileName() + " : écriture impossible (" + e + ").");
                return false;
            }
        }, disque);
    }
}
