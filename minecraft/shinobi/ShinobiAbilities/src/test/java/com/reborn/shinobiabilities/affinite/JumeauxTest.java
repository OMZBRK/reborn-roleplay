package com.reborn.shinobiabilities.affinite;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Le mod dessine avec les mêmes règles que celles qui jugent ici : au premier écart, le joueur verrait autre chose que son verdict. */
class JumeauxTest {

    @Test
    void lesReglesSontLesMemesDesDeuxCotes() throws IOException {
        for (String nom : new String[]{"Regles.java", "Epreuves.java"}) {
            Path ici = Path.of("src/main/java/com/reborn/shinobiabilities/affinite", nom);
            Path mod = Path.of("../../mod-affinites/src/main/java/fr/reborn/affinite", nom);
            assumeTrue(Files.exists(mod), "ShinobiAbilities construit hors du dépôt");
            assertEquals(lire(mod, "fr.reborn.affinite"), lire(ici, "com.reborn.shinobiabilities.affinite"), nom);
        }
    }

    private static String lire(Path p, String paquet) throws IOException {
        return Files.readString(p).replace("\r\n", "\n").replace(paquet, "ici");
    }
}
