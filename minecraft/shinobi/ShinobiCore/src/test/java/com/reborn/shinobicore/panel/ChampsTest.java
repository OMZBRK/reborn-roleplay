package com.reborn.shinobicore.panel;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChampsTest {

    private static JsonObject o(String valeur) { return JsonParser.parseString("{\"v\":" + valeur + "}").getAsJsonObject(); }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"3\"", "true", "[3]", "{}", "1.5", "0", "16", "1e300", "-1e999"})
    void unEntierMalEcrit(String valeur) {
        assertEquals("v : de 1 à 15.", assertThrows(Champs.Invalide.class, () -> Champs.entier(o(valeur), "v", 1, 15)).getMessage());
    }

    @Test
    void lesNoms() {
        assertEquals("Porte d'Été", Champs.nom("  Porte d’Été "));
        assertNull(Champs.nom("   "));
        assertEquals("é".repeat(32), Champs.nom("é".repeat(32)));
        for (String refuse : List.of("é".repeat(33), "§cRouge", "Feu 🔥", "a\nb", "忍")) {
            assertThrows(Champs.Invalide.class, () -> Champs.nom(refuse), refuse);
        }
    }

    @Test
    void lesNumeros() {
        assertEquals(List.of(3, 4), List.copyOf(Champs.ids(o("[3, 4, 3]"), "v", 5)));
        for (String refuse : List.of("[]", "[1,2,3,4,5,6]", "[0]", "[\"3\"]", "3", "null", "[null]")) {
            assertThrows(Champs.Invalide.class, () -> Champs.ids(o(refuse), "v", 5), refuse);
        }
    }

    @Test
    void lAuteurNApporteNiCouleurNiPave() {
        assertEquals("cPseudo", Champs.auteur("§cPseudo\n"));
        assertEquals(16, Champs.auteur("a".repeat(40)).length());
        assertEquals("", Champs.auteur(null));
    }
}
