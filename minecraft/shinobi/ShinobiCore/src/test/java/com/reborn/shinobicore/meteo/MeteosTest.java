package com.reborn.shinobicore.meteo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeteosTest {

    private static final double BORD = 0.25;
    private static final UUID LEA = UUID.randomUUID();
    private final Meteos m = new Meteos();

    private static Meteo meteo(byte type) { return new Meteo(type, 0.8f, 0L); }

    private Zone zone(byte type, double x, boolean panel) {
        return m.ajouter(null, "world", x, 0, 100, new Meteo(type, 0.8f, 0L, panel), "Léa");
    }

    private int pourLea(double x) { return (int) m.effective(LEA, "world", x, 0, BORD)[0]; }

    /** Joueur, puis zone, puis monde, puis globale. */
    @Test
    void lOrdreDePriorite() {
        assertEquals(Meteo.CLAIR, pourLea(0));
        m.tous(meteo(Meteo.PLUIE));
        assertEquals(Meteo.PLUIE, pourLea(0));
        m.monde("world", meteo(Meteo.SABLE));
        assertEquals(Meteo.SABLE, pourLea(0));
        zone(Meteo.BRUME, 0, false);
        zone(Meteo.BLIZZARD, 0, true);
        assertEquals(Meteo.BLIZZARD, pourLea(0), "la dernière posée l'emporte");
        m.joueur(LEA, Meteo.CLAIRE);
        assertEquals(Meteo.CLAIR, pourLea(0), "beau temps forcé");
        assertEquals(Meteo.BLIZZARD, (int) m.auLieu("world", 0, 0, BORD)[0], "pour les autres, rien ne change");
        assertEquals(Meteo.PLUIE, (int) m.auLieu("autre", 0, 0, BORD)[0]);
        m.monde("world", null);
        m.joueur(LEA, null);
        assertEquals(Meteo.PLUIE, pourLea(150), "hors de la zone");
    }

    @Test
    void laZoneSeFondSurSonBord() {
        m.tous(new Meteo(Meteo.PLUIE, 1f, 0L));
        zone(Meteo.SABLE, 0, true);
        assertArrayEquals(new float[]{Meteo.SABLE, 0.8f}, m.auLieu("world", 74, 0, BORD), 1e-4f);
        assertArrayEquals(new float[]{Meteo.SABLE, 0.4f}, m.auLieu("world", 87.5, 0, BORD), 1e-4f);
        assertArrayEquals(new float[]{Meteo.PLUIE, 1f}, m.auLieu("world", 99.5, 0, BORD), 1e-4f);
    }

    @Test
    void tousGardeLesZonesDuPanel() {
        zone(Meteo.SABLE, 0, false);
        Zone panel = zone(Meteo.BLIZZARD, 0, true);
        m.monde("world", meteo(Meteo.BRUME));
        m.joueur(LEA, meteo(Meteo.BRUME));
        int avant = m.revision();
        m.tous(meteo(Meteo.PLUIE));
        assertEquals(List.of(panel), m.zones());
        assertTrue(m.mondes().isEmpty() && m.individuelles().isEmpty());
        assertTrue(m.revision() > avant);
        assertEquals(Meteo.BLIZZARD, pourLea(0));
    }

    @Test
    void clairIciRetireAussiCellesDuPanel() {
        zone(Meteo.SABLE, 0, false);
        zone(Meteo.SABLE, 0, true);
        Zone loin = zone(Meteo.SABLE, 500, true);
        assertEquals(0, m.retirerIci("autre", 0, 0));
        assertEquals(2, m.retirerIci("world", 10, 10));
        assertEquals(List.of(loin), m.zones());
    }

    @Test
    void lesEcheances() {
        m.tous(new Meteo(Meteo.PLUIE, 1f, 1000));
        m.ajouter("Bref", "world", 0, 0, 100, new Meteo(Meteo.SABLE, 1f, 2000), "Léa");
        m.monde("world", new Meteo(Meteo.SABLE, 1f, 3000));
        m.joueur(LEA, new Meteo(Meteo.SABLE, 1f, 4000));
        zone(Meteo.BRUME, 300, true);
        int avant = m.revision();
        assertFalse(m.expirer(999));
        assertEquals(avant, m.revision());
        assertTrue(m.expirer(1000));
        assertEquals(Meteo.CLAIRE, m.globale());
        assertTrue(m.expirer(2000));
        assertEquals(1, m.zones().size());
        assertTrue(m.expirer(3000));
        assertTrue(m.mondes().isEmpty());
        assertEquals(avant + 3, m.revision());
        assertFalse(m.expirer(4000), "celle d'un joueur ne regarde ni le panel ni le fichier");
        assertTrue(m.individuelles().isEmpty());
    }

    @Test
    void lesPhrasesNOntPasChange() {
        assertEquals("clair", Meteo.CLAIRE.description(0));
        assertEquals("vent de sable 80 % pendant 10 min", meteo(Meteo.SABLE).description(600_000));
        assertEquals("blizzard 75 % (visibilité ~12 blocs) pendant 1 h", new Meteo(Meteo.BLIZZARD, 0.75f, 0).description(3_600_000));
        assertEquals("pluie 80 % pendant 1 min 35 s", meteo(Meteo.PLUIE).description(95_000));
    }
}
