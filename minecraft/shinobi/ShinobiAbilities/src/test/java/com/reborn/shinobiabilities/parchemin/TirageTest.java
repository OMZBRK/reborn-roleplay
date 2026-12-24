package com.reborn.shinobiabilities.parchemin;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TirageTest {

    @Test
    void systemeEteintRienNeChange() {
        for (boolean anciennes : new boolean[]{false, true}) {
            assertTrue(Tirage.permis(false, false, anciennes), "une technique d'abilities.yml sort toujours");
            assertFalse(Tirage.permis(false, true, anciennes), "une technique du combat jamais");
        }
    }

    @Test
    void systemeAllumeSeulesLesTechniquesDuCombatSortent() {
        assertTrue(Tirage.permis(true, true, false));
        assertFalse(Tirage.permis(true, false, false));
    }

    @Test
    void lesAnciennesPeuventRester() {
        assertTrue(Tirage.permis(true, true, true));
        assertTrue(Tirage.permis(true, false, true));
    }
}
