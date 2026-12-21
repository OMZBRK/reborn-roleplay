package com.reborn.shinobicore.nourriture;

import com.reborn.shinobicore.chakra.ChakraPool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le chakra dépensé creuse la satiété, sauf l'entretien d'un déplacement (marche sur les murs). */
class SatieteChakraTest {

    private static final double D = 1.0e-9, PAR_PCT = 0.01;

    @Test
    void uneTechniqueCreuseLaSatiete() {
        assertEquals(0.1, SatieteService.perteChakra(100, 90, 0, 100, PAR_PCT), D, "10 % de la réserve : 0,1 %");
        assertEquals(0.05, SatieteService.perteChakra(16_000, 15_200, 0, 16_000, PAR_PCT), D, "technique à 800 chakra sur 16 000");
        assertEquals(1.0, SatieteService.perteChakra(16_000, 0, 0, 16_000, PAR_PCT), D, "toute la réserve : 1 %");
        assertEquals(0, SatieteService.perteChakra(100, 100, 0, 100, PAR_PCT), D);
        assertEquals(0, SatieteService.perteChakra(90, 100, 0, 100, PAR_PCT), D, "la réserve remonte");
        assertEquals(0, SatieteService.perteChakra(-1, 100, 0, 100, PAR_PCT), D, "premier passage, ou autre personnage");
        assertEquals(0, SatieteService.perteChakra(100, -1, 0, 100, PAR_PCT), D, "pas de réserve");
        assertEquals(0, SatieteService.perteChakra(100, 90, 0, 0, PAR_PCT), D, "réserve de taille nulle");
    }

    @Test
    void cumulDEntretienDeLaReserve() {
        ChakraPool c = new ChakraPool(100);
        assertTrue(c.consumeEntretien(30));
        assertEquals(70, c.current(), D);
        assertEquals(30, c.entretien(), D);
        assertTrue(c.consume(10));
        assertEquals(30, c.entretien(), D, "une dépense ordinaire n'est pas de l'entretien");
        assertFalse(c.consumeEntretien(61), "trop cher : refusé comme consume");
        assertTrue(c.consumeEntretien(0));
        assertTrue(c.consumeEntretien(-5));
        assertEquals(60, c.current(), D);
        assertEquals(30, c.entretien(), D, "un refus ou un coût nul ne compte rien");
        assertFalse(ChakraPool.EMPTY.consumeEntretien(1));
        assertEquals(0, ChakraPool.EMPTY.entretien(), D);
    }

    /** Une minute de course au mur (0,2 % de 16 000 par seconde, 4 débits par seconde), puis une technique. */
    @Test
    void uneMinuteAuMurNeDonnePasFaim() {
        ChakraPool c = new ChakraPool(16_000);
        double avant = c.current(), entretienAvant = c.entretien(), perte = 0;
        for (int s = 0; s < 60; s++) {
            for (int i = 0; i < 4; i++) assertTrue(c.consumeEntretien(8));
            perte += SatieteService.perteChakra(avant, c.current(), c.entretien() - entretienAvant, c.max(), PAR_PCT);
            avant = c.current();
            entretienAvant = c.entretien();
        }
        assertEquals(16_000 - 60 * 32, c.current(), 1.0e-6);
        assertEquals(0, perte, D, "le mur coûte du chakra, pas de satiété");
        // dans la même seconde, une technique à 50 et un débit du mur : seule la technique compte
        assertTrue(c.consume(50));
        assertTrue(c.consumeEntretien(8));
        assertEquals(50.0 / 16_000 * 100 * PAR_PCT, SatieteService.perteChakra(avant, c.current(), c.entretien() - entretienAvant, c.max(), PAR_PCT), 1.0e-9);
    }
}
