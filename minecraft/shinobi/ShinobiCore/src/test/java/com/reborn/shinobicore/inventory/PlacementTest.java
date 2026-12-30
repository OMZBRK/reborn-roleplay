package com.reborn.shinobicore.inventory;

import com.google.gson.JsonParser;
import com.reborn.shinobicore.inventory.PlacementsServeur.Entree;
import com.reborn.shinobicore.inventory.PlacementsServeur.Ordre;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Placements par défaut du serveur : lecture des ordres, bornes, aller-retour du fichier. */
class PlacementTest {

    private static final String BON = "{\"anchor\":\"TORSO\",\"posX\":0.1,\"posY\":-4,\"posZ\":0.12345678,\"rotX\":0,\"rotY\":270,\"rotZ\":45,\"scale\":0.9}";

    @Test void lireUnOrdre() {
        Ordre o = PlacementsServeur.lireOrdre("placement:defaut:nexo:lance_marlin:" + BON);
        assertEquals("nexo:lance_marlin", o.modele());
        assertEquals(new Placement("TORSO", 0.1, -4, 0.1235, 0, -90, 45, 0.9), o.placement());
        assertEquals("masque", PlacementsServeur.lireOrdre("placement:defaut:masque:" + BON).modele());
        assertEquals("nexo:lance_marlin", PlacementsServeur.lireOrdre("placement:oublier:nexo:lance_marlin").modele());
        assertNull(PlacementsServeur.lireOrdre("placement:oublier:nexo:lance_marlin").placement());
    }

    /** Le même masque a deux placements : au visage ({@code @tete}) et sur le corps. */
    @Test void cleDeLaTete() {
        assertEquals("reborn:masque_hibou@tete", PlacementsServeur.lireOrdre("placement:defaut:reborn:masque_hibou@tete:" + BON).modele());
        assertEquals("reborn:masque_hibou@tete", PlacementsServeur.lireOrdre("placement:oublier:reborn:masque_hibou@tete").modele());
        for (String s : new String[] {"@tete", "reborn:a@tete@tete", "reborn:a@dos", "@staff"}) assertFalse(Placement.cle(s), s);
        assertFalse(Placement.modele("reborn:a@tete"), "les placements du joueur gardent leur clé d'avant");
    }

    /** Ce qui n'est pas compris est signalé : sans cela, le prochain enregistrement l'effacerait sans copie. */
    @Test void fichierMalRetouche() throws Exception {
        for (String s : new String[] {"", "placement:\n  - {modele: a}\n", "placements: {a: 1}\n", "placements:\n", "placements: [bonjour]\n"}) {
            List<String> refuses = new ArrayList<>();
            assertTrue(PlacementsServeur.lire(s, refuses).isEmpty(), s);
            assertEquals(1, refuses.size(), s);
        }
        List<String> refuses = new ArrayList<>();
        assertTrue(PlacementsServeur.lire("placements: []\n", refuses).isEmpty());
        assertTrue(refuses.isEmpty(), "liste vide : tout a été oublié en jeu");
    }

    @Test void refuserLeReste() {
        for (String s : new String[] {
            "placement:defaut:" + BON, "placement:defaut::" + BON, "placement:defaut:nexo:a", "placement:defaut:nexo:A b:" + BON,
            "placement:defaut:@staff:" + BON, "placement:defaut:../../x:y:" + BON, "placement:oublier:", "placement:autre:x",
            "placement:defaut:nexo:a:{", "placement:defaut:nexo:a:{}", "placement:defaut:nexo:a:{\"anchor\":\"TORSO\"}",
            "placement:defaut:nexo:a:" + BON.replace("TORSO", "GENOU"),
            "placement:defaut:nexo:a:" + BON.replace("-4", "4.1"),
            "placement:defaut:nexo:a:" + BON.replace("-4", "NaN"),
            "placement:defaut:nexo:a:" + BON.replace("270", "1e999"),
            "placement:defaut:nexo:a:" + BON.replace("0.9", "1000"),
            "placement:defaut:nexo:a:" + BON.replace("0.9", "0"),
            "placement:defaut:nexo:a:" + BON.replace("0.9", "\"grand\""),
            "placement:defaut:nexo:a:" + BON.replace("\"posX\"", "\"x\":\"" + "y".repeat(600) + "\",\"posX\"")}) {
            assertNull(PlacementsServeur.lireOrdre(s), s);
        }
    }

    @Test void formatCompactDuJoueur() {
        assertEquals("PELVIS,0.3,0.0,0.1,0.0,90.0,-12.0,0.85", Placement.lireCompact("PELVIS,0.3,0,0.1,0,90,-12,0.85").compact());
        assertNull(Placement.lireCompact("PELVIS,0.3,0,0.1,0,90,-12"));
        assertNull(Placement.lireCompact("PELVIS,0,0,0,0,0,0,1000"));
        assertNull(Placement.lireCompact("PELVIS,0,0,0,0,0,0,1\",\"x\":\"y"));
        assertNull(Placement.lireCompact(null));
    }

    @Test void angles() {
        assertEquals(-180, Placement.de("HEAD", 0, 0, 0, 180, 0, 0, 1).rx());
        assertEquals("0.0", "" + Placement.de("HEAD", 0, 0, 0, -360, 0, 0, 1).rx());
        assertEquals(-12, Placement.de("HEAD", 0, 0, 0, -732, 0, 0, 1).rx(), 1e-9);
    }

    @Test void fichierAllerRetour() throws Exception {
        Map<String, Entree> t = new TreeMap<>();
        t.put("nexo:lance.marlin", new Entree(Placement.lireJson(BON), "Essai", "2026-12-29 21:00"));
        t.put("masque", new Entree(Placement.lireCompact("HEAD,0,0,0,0,180,0,1"), "", ""));
        List<String> refuses = new ArrayList<>();
        assertEquals(t, new TreeMap<>(PlacementsServeur.lire(PlacementsServeur.ecrire(t), refuses)));
        assertTrue(refuses.isEmpty());
    }

    @Test void fichierRetoucheALaMain() throws Exception {
        List<String> refuses = new ArrayList<>();
        var t = PlacementsServeur.lire("""
            placements:
              - {modele: "nexo:bon", ancre: torso, position: [0, 0.1, 0], rotation: [0, 0, 0], taille: 1}
              - {modele: "nexo:geant", ancre: TORSO, position: [0, 0, 0], rotation: [0, 0, 0], taille: 90}
              - {modele: "nexo:troue", ancre: TORSO, taille: 1}
              - {ancre: TORSO, position: [0, 0, 0], rotation: [0, 0, 0], taille: 1}
            """, refuses);
        assertEquals(List.of("nexo:bon"), List.copyOf(t.keySet()));
        assertEquals(List.of("nexo:geant", "nexo:troue", "entrée sans modèle"), refuses);
    }

    @Test void jsonPourLeMod() {
        Map<String, Entree> t = Map.of("nexo:a", new Entree(Placement.lireJson(BON), "Essai", ""));
        var o = JsonParser.parseString(PlacementsServeur.json(t, true)).getAsJsonObject();
        assertTrue(o.get("@staff").getAsBoolean());
        assertEquals(Placement.lireJson(BON), Placement.lireJson(o.get("nexo:a").toString()));
        assertFalse(o.toString().contains("Essai"), "l'auteur ne part pas chez les joueurs");
        assertFalse(PlacementsServeur.json(t, false).contains("@staff"));
        assertNotNull(JsonParser.parseString(PlacementsServeur.json(Map.of(), false)));
    }
}
