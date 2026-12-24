package fr.reborn.combat.pont;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaceTest {

    @Test
    void immobileIlEstPoseTresVite() {
        Place p = new Place();
        assertTrue(p.prete(0), "la première recharge n'attend rien");
        p.partir(0, 10, 10);
        assertFalse(p.posee());
        for (int t = 1; t <= Place.POSE; t++) assertTrue(p.tenir(t, 10, 10));
        assertTrue(p.posee());
    }

    @Test
    void unePoussePeutArreter() {
        Place p = pose();
        assertTrue(p.tenir(3, 10.3, 10.2), "un petit écart reste permis");
        assertFalse(p.tenir(4, 10.3, 10.3), "0,42 bloc");
    }

    /** Il courait en appuyant : deux ticks de course encore, puis il s'arrête. La recharge ne se coupe pas. */
    @Test
    void laGlissadeDuDepartNArretePas() {
        Place p = new Place();
        p.partir(0, 0, 0);
        double x = 0, pas = 0.35;
        for (int t = 1; t <= 12; t++) {
            if (t > 3) pas *= 0.546;
            x += pas;
            assertTrue(p.tenir(t, x, 0), "tick " + t);
            if (pas > Place.PAS) assertFalse(p.posee(), "rien n'est rendu en glissant");
        }
        assertTrue(p.posee());
    }

    /** Un client modifié qui ignore l'immobilité ne gagne rien, même en relançant sans arrêt. */
    @Test
    void enMarchantRienNEstRendu() {
        Place p = new Place();
        boolean charge = false;
        int departs = 0;
        for (int t = 0; t < 200; t++) {
            double x = t * 0.2;
            if (!charge && p.prete(t)) {
                p.partir(t, x, 0);
                charge = true;
                departs++;
            } else if (charge) {
                charge = p.tenir(t, x, 0);
            }
            assertFalse(p.posee(), "tick " + t);
        }
        assertTrue(departs <= 200 / Place.DELAI);
    }

    @Test
    void deuxDepartsSontEspaces() {
        Place p = pose();
        assertFalse(p.prete(Place.DELAI - 1));
        assertTrue(p.prete(Place.DELAI), "touche encore tenue : elle part toute seule");
    }

    private static Place pose() {
        Place p = new Place();
        p.partir(0, 10, 10);
        for (int t = 1; t <= Place.POSE; t++) p.tenir(t, 10, 10);
        return p;
    }
}
