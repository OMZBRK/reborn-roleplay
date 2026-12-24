package fr.reborn.combat.pont;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DebitTest {

    private static final long T = 1_000_000L;

    @Test
    void unJoueurNormalPasseToujours() {
        Debit d = new Debit();
        for (int i = 0; i < 200; i++) assertTrue(d.passe(Regles.COUP, 2, T + i * 50L));   // un message par tick
    }

    @Test
    void uneRafaleEstCoupeePuisReprend() {
        Debit d = new Debit();
        int lus = 0;
        for (int i = 0; i < 500; i++) if (d.passe(Regles.COUP, 2, T)) lus++;
        assertEquals(Debit.PAR_SECONDE, lus);
        assertTrue(d.passe(Regles.COUP, 2, T + 1000));
    }

    @Test
    void messageTropLongOuInconnuRefuse() {
        Debit d = new Debit();
        assertFalse(d.passe(Regles.TECHNIQUE, 5000, T));
        assertFalse(d.passe(200, 2, T));
        assertTrue(d.passe(Regles.RAPPORT, 20_000, T));
        assertFalse(d.passe(Regles.RAPPORT, 40_000, T));
    }

    @Test
    void catalogueCouleurEtStyleSontEspaces() {
        Debit d = new Debit();
        assertTrue(d.passe(Regles.BONJOUR, 5, T));
        assertFalse(d.passe(Regles.BONJOUR, 5, T + 100));
        assertTrue(d.passe(Regles.BONJOUR, 5, T + 2100));
        assertTrue(d.passe(Regles.STYLE, 2, T));
        assertFalse(d.passe(Regles.STYLE, 2, T + 100));
        assertTrue(d.passe(Regles.STYLE, 2, T + 400));
    }
}
