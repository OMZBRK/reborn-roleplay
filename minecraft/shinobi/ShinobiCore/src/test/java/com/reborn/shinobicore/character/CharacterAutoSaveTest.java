package com.reborn.shinobicore.character;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterAutoSaveTest {

    @Test
    void chaqueJoueurAUneSeuleSecondeDansLIntervalle() {
        Set<Integer> vues = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            UUID id = UUID.nameUUIDFromBytes(("joueur" + i).getBytes());
            int t = CharacterAutoSave.trancheDe(id, 60);
            assertTrue(t >= 0 && t < 60);
            assertEquals(t, CharacterAutoSave.trancheDe(id, 60));
            vues.add(t);
        }
        assertEquals(60, vues.size(), "les joueurs doivent se répartir sur tout l'intervalle");
        assertEquals(0, CharacterAutoSave.trancheDe(UUID.randomUUID(), 1));
    }
}
