package fr.reborn.combat.pont;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToucheTest {

    @Test
    void unMessageRepeteNeChangeRien() {
        Touche t = new Touche();
        assertFalse(t.recue(false));
        assertFalse(t.active());
        assertTrue(t.recue(true));
        assertFalse(t.recue(true), "l'autre mod l'a déjà dit : pas un second appui");
        assertTrue(t.active());
        assertFalse(t.recue(false));
        assertFalse(t.recue(false));
        assertFalse(t.active());
    }

    @Test
    void uneRechargeFinieAttendUnNouvelAppui() {
        Touche t = new Touche();
        t.recue(true);
        t.finir();
        assertFalse(t.active());
        assertFalse(t.recue(true), "touche encore tenue");
        assertFalse(t.active());
        t.recue(false);
        assertTrue(t.recue(true));
        assertTrue(t.active());
    }

    @Test
    void finirSansTouchePermetLAppuiSuivant() {
        Touche t = new Touche();
        t.finir();
        assertTrue(t.recue(true));
        assertTrue(t.active());
    }
}
