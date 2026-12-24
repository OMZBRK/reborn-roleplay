package com.reborn.shinobicore.etat;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnCombatTest {

    private static final long DUREE = 15_000L;

    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), vieux = UUID.randomUUID();

    @Test
    void seDeconnecterEtRevenir_leCombatContinue() {
        long now = System.currentTimeMillis();
        EnCombat.noter(a, b, now);
        assertEquals(new EnCombat.Coup(now, b), EnCombat.depart(a, now, DUREE), "parti en combat");
        assertTrue(EnCombat.actif(a), "toujours en combat au retour");
        assertEquals(new EnCombat.Coup(now, b), EnCombat.depart(a, now + 1000, DUREE), "un second départ aussi");
        assertTrue(EnCombat.actif(b));
    }

    @Test
    void combatFini_oublieAuPremierDepartDeNImporteQui() {
        long now = System.currentTimeMillis();
        EnCombat.noter(vieux, b, now - DUREE);
        assertNull(EnCombat.depart(a, now, DUREE), "pas en combat");
        assertFalse(EnCombat.derniers.containsKey(vieux));
        assertFalse(EnCombat.derniers.containsKey(b));
    }
}
