package com.reborn.shinobiabilities.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LignesTest {

    @Test
    void coupeEntreLesMots() {
        assertEquals(List.of("Une boule de", "feu qui", "explose."), Lignes.couper("Une boule de feu qui explose.", 12));
    }

    @Test
    void unTexteCourtResteSurUneLigne() {
        assertEquals(List.of("Une flamme."), Lignes.couper("  Une flamme. ", 44));
    }

    @Test
    void rienPourUnTexteVide() {
        assertTrue(Lignes.couper(null, 44).isEmpty());
        assertTrue(Lignes.couper("  ", 44).isEmpty());
    }

    @Test
    void unMotTropLongResteEntier() {
        assertEquals(List.of("un", "anticonstitutionnellement", "mot"), Lignes.couper("un anticonstitutionnellement mot", 10));
    }

    @Test
    void lePointDExclamationSuitSonMot() {
        assertEquals(List.of("Prends", "garde\u00a0!"), Lignes.couper("Prends garde\u00a0!", 12));
    }
}
