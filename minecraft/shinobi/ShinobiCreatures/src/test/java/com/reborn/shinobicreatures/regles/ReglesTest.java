package com.reborn.shinobicreatures.regles;

import com.google.gson.JsonParser;
import com.reborn.shinobicreatures.ValeurInvalide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReglesTest {

    /** Copié de docs/technique/CREATURES.md §3.3. */
    private static final String CONTRAT = """
            {
              "schema": 1,
              "version": 1,
              "modifieA": 0,
              "modifiePar": "",
              "pause": true,
              "plafonds": { "joueur": 6, "serveur": 60 },
              "mondes": [],
              "zonesInterdites": [],
              "groupes": [
                {
                  "id": "forets",
                  "apparitions": [
                    { "espece": "sanglier", "quantite": 1, "habitat": "surface", "groupeMin": 1, "groupeMax": 3, "repeuplementMin": 10 }
                  ]
                },
                {
                  "id": "taigas",
                  "apparitions": [
                    { "espece": "loup_blanc", "quantite": 0.2, "habitat": "surface", "groupeMin": 2, "groupeMax": 4, "repeuplementMin": 20 }
                  ]
                },
                {
                  "id": "neige",
                  "apparitions": [
                    { "espece": "loup_blanc", "quantite": 0.2, "habitat": "surface", "groupeMin": 2, "groupeMax": 4, "repeuplementMin": 20 }
                  ]
                }
              ]
            }
            """;

    static Regles pleines() {
        Map<GroupeBiomes, List<Apparition>> g = new EnumMap<>(GroupeBiomes.class);
        for (GroupeBiomes b : GroupeBiomes.values()) {
            List<Apparition> l = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                l.add(new Apparition("e".repeat(31) + i, 10, Apparition.Habitat.SOUTERRAIN, 1, 8, 1440));
            }
            g.put(b, l);
        }
        List<String> mondes = new ArrayList<>();
        for (int i = 0; i < 20; i++) mondes.add("monde" + i);
        List<ZoneInterdite> zones = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            zones.add(new ZoneInterdite("Zone été " + i, "monde0", -30_000_000, -30_000_000, 30_000_000, 30_000_000));
        }
        return new Regles(12, 1798286000000L, "Pseudo", false, 15, 120, mondes, zones, g);
    }

    @Test
    void leContenuDOrigineEstCeluiDuContrat() {
        assertEquals(Regles.origine(), FormatRegles.lire(CONTRAT));
        assertTrue(Regles.origine().pause());
        assertTrue(Regles.origine().mondes().isEmpty());
        assertEquals(JsonParser.parseString(CONTRAT).getAsJsonObject().keySet(),
                JsonParser.parseString(FormatRegles.ecrire(Regles.origine())).getAsJsonObject().keySet());
    }

    @Test
    void ecrirePuisRelireNeChangeRien() {
        assertEquals(pleines(), FormatRegles.lire(FormatRegles.ecrire(pleines())));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"joueur\": 6             | \"joueur\": 16",
            "\"joueur\": 6             | \"joueur\": -1",
            "\"joueur\": 6             | \"joueur\": \"6\"",
            "\"joueur\": 6             | \"joueur\": 6.5",
            "\"serveur\": 60           | \"serveur\": 121",
            "\"schema\": 1             | \"schema\": 2",
            "\"version\": 1            | \"version\": 0",
            "\"pause\": true           | \"pause\": \"non\"",
            "\"mondes\": []            | \"mondes\": [3]",
            "\"mondes\": []            | \"mondes\": \"world\"",
            "\"zonesInterdites\": []   | \"zonesInterdites\": [{}]",
            "\"id\": \"forets\"        | \"id\": \"foret\"",
            "\"id\": \"forets\"        | \"id\": \"neige\"",
            "\"espece\": \"sanglier\"  | \"espece\": \"../secret\"",
            "\"espece\": \"sanglier\"  | \"espece\": \"Sanglier\"",
            "\"quantite\": 1,          | \"quantite\": 0,",
            "\"quantite\": 1,          | \"quantite\": 10.5,",
            "\"quantite\": 1,          | \"quantite\": 1e999,",
            "\"habitat\": \"surface\"  | \"habitat\": \"ciel\"",
            "\"groupeMax\": 3          | \"groupeMax\": 9",
            "\"groupeMin\": 1          | \"groupeMin\": 5",
            "\"repeuplementMin\": 10   | \"repeuplementMin\": 0",
            "\"repeuplementMin\": 10   | \"repeuplementMin\": 1441",
    })
    void chaqueBorneEstTenue(String avant, String apres) {
        assertTrue(CONTRAT.contains(avant), avant);
        ValeurInvalide e = assertThrows(ValeurInvalide.class, () -> FormatRegles.lire(CONTRAT.replace(avant, apres)));
        assertFalse(e.getMessage().isBlank());
    }

    @ParameterizedTest
    @CsvSource({"''", "'null'", "'[]'", "'{'", "'{\"schema\":1'", "'coucou'"})
    void unFichierCoupeEstRefuse(String texte) {
        assertThrows(ValeurInvalide.class, () -> FormatRegles.lire(texte));
    }

    @Test
    void lesListesOntUneFin() {
        String zone = "{\"nom\":\"a\",\"monde\":\"w\",\"x1\":0,\"z1\":0,\"x2\":1,\"z2\":1}";
        assertThrows(ValeurInvalide.class, () -> FormatRegles.lire(CONTRAT.replace("\"zonesInterdites\": []",
                "\"zonesInterdites\": [" + (zone + ",").repeat(50) + zone + "]")));
        assertThrows(ValeurInvalide.class, () -> FormatRegles.lire(CONTRAT.replace("\"mondes\": []",
                "\"mondes\": [" + "\"w\",".repeat(20) + "\"w\"]")));
        ValeurInvalide e = assertThrows(ValeurInvalide.class,
                () -> FormatRegles.lire(CONTRAT.replace("\"joueur\": 6", "\"joueur\": 16")));
        assertEquals("joueur : de 0 à 15.", e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "nether_wastes, NETHER", "crimson_forest, NETHER", "soul_sand_valley, NETHER", "basalt_deltas, NETHER",
            "the_end, END", "end_highlands, END", "small_end_islands, END", "lush_caves, GROTTES", "deep_dark, GROTTES",
            "dripstone_caves, GROTTES", "deep_frozen_ocean, OCEANS", "warm_ocean, OCEANS", "frozen_river, RIVIERES",
            "snowy_beach, RIVIERES", "stony_shore, RIVIERES", "savanna_plateau, SAVANES", "windswept_savanna, SAVANES",
            "bamboo_jungle, JUNGLES", "desert, DESERTS", "wooded_badlands, DESERTS", "mangrove_swamp, MARAIS",
            "frozen_peaks, MONTAGNES", "snowy_slopes, MONTAGNES", "windswept_hills, MONTAGNES", "meadow, MONTAGNES",
            "cherry_grove, MONTAGNES", "snowy_taiga, TAIGAS", "old_growth_pine_taiga, TAIGAS", "snowy_plains, NEIGE",
            "ice_spikes, NEIGE", "forest, FORETS", "dark_forest, FORETS", "pale_garden, FORETS", "plains, PLAINES",
            "sunflower_plains, PLAINES", "mushroom_fields, AUTRES", "the_void, AUTRES",
    })
    void groupesDeBiomes(String biome, GroupeBiomes groupe) {
        assertEquals(groupe, GroupeBiomes.de(biome));
        assertEquals(groupe, GroupeBiomes.de("minecraft:" + biome));
    }

    @Test
    void quinzeGroupesDansLOrdreDuContrat() {
        List<String> ids = new ArrayList<>();
        for (GroupeBiomes g : GroupeBiomes.values()) ids.add(g.id());
        assertEquals(List.of("nether", "end", "grottes", "oceans", "rivieres", "savanes", "jungles", "deserts", "marais",
                "montagnes", "taigas", "neige", "forets", "plaines", "autres"), ids);
    }

    @Test
    void zoneInterditeDansLesDeuxSens() {
        Regles r = Regles.origine().avecMondes(List.of("world"), List.of(new ZoneInterdite("V", "world", 10, 20, -10, -20)));
        assertTrue(r.interdit("world", 0, 0));
        assertTrue(r.interdit("world", 10.9, 20.9));   // le dernier bloc compte en entier
        assertFalse(r.interdit("world", 11, 0));
        assertFalse(r.interdit("autre", 0, 0));
    }

    @Test
    void laSortieLaPlusCourteDUneZone() {
        Regles r = Regles.origine().avecMondes(List.of("world"), List.of(new ZoneInterdite("V", "world", 100, 100, 0, 0)));
        assertArrayEquals(new double[] {-1, 50}, r.sortie("world", 3, 50));
        assertArrayEquals(new double[] {102, 50}, r.sortie("world", 100.9, 50));
        assertArrayEquals(new double[] {50, -1}, r.sortie("world", 50, 2));
        assertArrayEquals(new double[] {50, 102}, r.sortie("world", 50, 99));
        assertArrayEquals(new double[] {-5, 50}, r.sortie("world", -5, 50));   // déjà dehors
        assertArrayEquals(new double[] {3, 50}, r.sortie("autre", 3, 50));
        // Une zone collée à l'ouest : ce côté devient le plus long.
        Regles deux = r.avecMondes(List.of("world"), List.of(new ZoneInterdite("V", "world", 0, 0, 100, 100),
                new ZoneInterdite("Annexe", "world", -200, 0, -1, 100)));
        assertArrayEquals(new double[] {3, -1}, deux.sortie("world", 3, 40));
        assertFalse(deux.interdit("world", 3, -1));
    }
}
