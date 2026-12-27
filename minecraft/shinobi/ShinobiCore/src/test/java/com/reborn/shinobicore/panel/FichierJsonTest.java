package com.reborn.shinobicore.panel;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FichierJsonTest {

    @TempDir
    Path dossier;
    private final List<String> avis = new ArrayList<>();

    private FichierJson fichier(String nom) { return new FichierJson(dossier.resolve(nom), Runnable::run, avis::add); }

    private static JsonObject element(int id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        return o;
    }

    private static FichierJson.Lu<Integer> lire(FichierJson f) {
        return f.lire("choses", o -> Champs.entier(o, "id", 1, 100));
    }

    private List<Path> copies() throws IOException {
        try (Stream<Path> s = Files.list(dossier)) {
            return s.filter(p -> p.getFileName().toString().contains(".corrompu-")).toList();
        }
    }

    @Test
    void ecritPuisRelit() throws IOException {
        assertEquals(new FichierJson.Lu<>(1, List.of()), lire(fichier("a.json")), "pas encore de fichier");
        assertTrue(fichier("a.json").ecrire("choses", 7, Stream.of(element(3), element(5))).join());
        assertEquals(new FichierJson.Lu<>(7, List.of(3, 5)), lire(fichier("a.json")));
        assertEquals(List.of(), avis);
        assertEquals(List.of(), copies());
    }

    @Test
    void unFichierCoupeEstMisDeCoteEtLaSuiteMarche() throws IOException {
        for (String abime : List.of("{ \"version\": 1, \"choses\": [ { \"id\": 3", "", "bonjour", "[]", "{\"choses\": 4}")) {
            Files.writeString(dossier.resolve("a.json"), abime);
            FichierJson f = fichier("a.json");
            assertEquals(new FichierJson.Lu<>(1, List.of()), lire(f), abime);
            assertEquals(1, copies().size(), abime);
            assertEquals(abime, Files.readString(copies().getFirst()));
            assertTrue(f.ecrire("choses", 1, Stream.of(element(1))).join());
            assertEquals(List.of(1), lire(fichier("a.json")).elements());
            Files.delete(copies().getFirst());
        }
        assertEquals(5, avis.size());
    }

    @Test
    void unElementAbimeNePerdPasLesAutres() throws IOException {
        Files.writeString(dossier.resolve("a.json"), "{\"prochain\": 9, \"choses\": [{\"id\": 3}, {\"id\": \"x\"}, 4, {\"id\": 5}]}");
        assertEquals(new FichierJson.Lu<>(9, List.of(3, 5)), lire(fichier("a.json")));
        assertEquals(1, copies().size(), "l'original reste, avec ce qui n'a pas été compris");
    }

    @Test
    void disqueQuiRefuse() throws IOException {
        Files.writeString(dossier.resolve("bouchon"), "un fichier à la place du dossier");
        assertFalse(fichier("bouchon/a.json").ecrire("choses", 1, Stream.of()).join());
        assertEquals(1, avis.size());
    }
}
