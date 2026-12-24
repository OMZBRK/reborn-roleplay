package com.reborn.shinobicombat.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class M1ModeTest {

    @Test
    void parDefautLesCoupsNeViventQuAuMur() {
        M1Mode m = M1Mode.lire(null);
        assertEquals(M1Mode.MUR, m);
        assertTrue(m.permis(true));
        assertFalse(m.permis(false));
    }

    @Test
    void retourEnUneLigne() {
        M1Mode m = M1Mode.lire(" Partout ");
        assertTrue(m.permis(true));
        assertTrue(m.permis(false));
    }

    @Test
    void aucunEtValeurInconnue() {
        assertFalse(M1Mode.lire("aucun").permis(true));
        assertFalse(M1Mode.lire("aucun").permis(false));
        assertEquals(M1Mode.MUR, M1Mode.lire("n'importe quoi"));
    }
}
