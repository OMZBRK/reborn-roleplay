package com.reborn.shinobicore.corde;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Canal reborn:corde v1 : modes de /ligoter, paquet JSON, portée. */
class CordeProtocoleTest {

    @Test
    void modes() {
        assertEquals(CordeProtocole.Mode.HAUT, CordeProtocole.lireMode("haut"));
        assertEquals(CordeProtocole.Mode.HAUT, CordeProtocole.lireMode(" HAUT "));
        assertEquals(CordeProtocole.Mode.COMPLET, CordeProtocole.lireMode("complet"));
        assertEquals(CordeProtocole.Mode.COMPLET, CordeProtocole.lireMode("tout"));
        assertNull(CordeProtocole.lireMode("off"));
        assertNull(CordeProtocole.lireMode("libre"));
        assertThrows(IllegalArgumentException.class, () -> CordeProtocole.lireMode("pieds"));
        assertThrows(IllegalArgumentException.class, () -> CordeProtocole.lireMode(null));
    }

    @Test
    void paquet() {
        Map<Integer, CordeProtocole.Mode> m = new TreeMap<>();
        assertEquals("{\"v\":1,\"t\":\"liens\",\"l\":[]}", CordeProtocole.json(m), "liste vide : tout libérer");
        m.put(412, CordeProtocole.Mode.COMPLET);
        m.put(37, CordeProtocole.Mode.HAUT);
        assertEquals("{\"v\":1,\"t\":\"liens\",\"l\":[{\"e\":37,\"m\":\"haut\"},{\"e\":412,\"m\":\"complet\"}]}",
                CordeProtocole.json(m), "trié par identifiant, stable d'un envoi à l'autre");
    }

    @Test
    void portee() {
        assertTrue(CordeProtocole.aPortee(0, 0, 0, 96));
        assertTrue(CordeProtocole.aPortee(96, 0, 0, 96));
        assertTrue(CordeProtocole.aPortee(50, 10, -50, 96));
        assertFalse(CordeProtocole.aPortee(70, 0, 70, 96));
        assertFalse(CordeProtocole.aPortee(0, -97, 0, 96));
    }
}
