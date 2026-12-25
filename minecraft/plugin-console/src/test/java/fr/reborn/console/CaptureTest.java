package fr.reborn.console;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaptureTest {

    @Test
    void capteTantQuElleEstBranchee() {
        Tampon tampon = new Tampon(new Masquage(List.of()));
        Capture capture = new Capture(tampon);
        Logger journal = LogManager.getLogger("fr.reborn.essai.MonPlugin");

        journal.error("avant");
        capture.brancher();
        journal.error("pendant {}", 1);
        capture.debrancher();
        journal.error("après");

        List<Ligne> lignes = tampon.depuis(0, 10);
        assertEquals(1, lignes.size());
        assertEquals("pendant 1", lignes.getFirst().texte());
        assertEquals("ERROR", lignes.getFirst().niveau());
        assertEquals("MonPlugin", lignes.getFirst().source());
        assertTrue(lignes.getFirst().t() > 0);
    }

    @Test
    void source() {
        assertEquals("ShinobiCore", Capture.source("ShinobiCore"));
        assertEquals("", Capture.source(null));
        assertEquals(64, Capture.source("x".repeat(200)).length());
    }
}
