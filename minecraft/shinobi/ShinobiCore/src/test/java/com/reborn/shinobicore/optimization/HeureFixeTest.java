package com.reborn.shinobicore.optimization;

import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le 23/12/2026, « advance_time: false » empêchait ShinobiCore de démarrer en 26.3 : le Nether n'a plus d'horloge. */
class HeureFixeTest {

    private static World monde(boolean horloge, AtomicLong heure) {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (o, m, a) -> {
            if (!m.getName().equals("setTime")) throw new AssertionError("appel inattendu : " + m.getName());
            if (!horloge) throw new IllegalArgumentException("Cannot set time in world without world clock");
            heure.set((Long) a[0]);
            return null;
        });
    }

    @Test
    void unMondeAvecHorlogeRecoitLHeure() {
        AtomicLong heure = new AtomicLong(-1);
        assertTrue(OptimizationModule.fixerHeure(monde(true, heure), 6000L));
        assertEquals(6000L, heure.get());
    }

    @Test
    void unMondeSansHorlogeEstLaisseTelQuel() {
        AtomicLong heure = new AtomicLong(-1);
        assertFalse(OptimizationModule.fixerHeure(monde(false, heure), 6000L));
        assertEquals(-1, heure.get());
    }
}
