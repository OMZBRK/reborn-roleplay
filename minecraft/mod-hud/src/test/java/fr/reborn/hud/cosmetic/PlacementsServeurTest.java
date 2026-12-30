package fr.reborn.hud.cosmetic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lecture de la table envoyée par ShinobiCore (format écrit par {@code PlacementsServeur} du plugin). */
class PlacementsServeurTest {

    @Test void lireLaTable() {
        var t = PlacementsServeur.lire("{\"@staff\":true,\"@futur\":{},\"reborn:lance_marlin\":{\"anchor\":\"TORSO\",\"posX\":0.1,\"posY\":-4.0,"
            + "\"posZ\":0.1235,\"rotX\":0.0,\"rotY\":-90.0,\"rotZ\":45.0,\"scale\":0.9},\"reborn:ancre\":{\"anchor\":\"GENOU\",\"scale\":1},"
            + "\"reborn:texte\":\"non\"}");
        assertTrue(t.staff());
        assertEquals(1, t.parModele().size());
        assertEquals("TORSO,0.1,-4.0,0.1235,0.0,-90.0,45.0,0.9", t.parModele().get("reborn:lance_marlin").serialize());
    }

    /** Un fichier du serveur mal réglé ne doit pas cacher le monde à tous. */
    @Test void horsDesBornes() {
        String bon = "{\"anchor\":\"HEAD\",\"posX\":0,\"posY\":0,\"posZ\":0,\"rotX\":0,\"rotY\":0,\"rotZ\":0,\"scale\":1}";
        assertEquals(1, PlacementsServeur.lire("{\"reborn:masque@tete\":" + bon + "}").parModele().size());
        for (String faux : new String[] {bon.replace("\"scale\":1", "\"scale\":1000"), bon.replace("\"scale\":1", "\"scale\":0"),
            bon.replace("\"posX\":0", "\"posX\":4.1"), bon.replace("\"rotY\":0", "\"rotY\":1e60"), bon.replace("\"posZ\":0", "\"posZ\":\"NaN\"")}) {
            assertTrue(PlacementsServeur.lire("{\"reborn:masque\":" + faux + "}").parModele().isEmpty(), faux);
        }
    }

    @Test void illisibleOuVide() {
        assertNull(PlacementsServeur.lire("{"));
        assertNull(PlacementsServeur.lire("[]"));
        assertFalse(PlacementsServeur.lire("{}").staff());
        assertNull(PlacementsServeur.get("reborn:lance_marlin"));
        assertNull(PlacementsServeur.get(null));
    }
}
