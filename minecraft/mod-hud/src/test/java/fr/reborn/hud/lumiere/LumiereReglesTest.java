package fr.reborn.hud.lumiere;

import fr.reborn.hud.meteo.MeteoClient;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LumiereReglesTest {

    private static final byte[] METEOS = {MeteoClient.PLUIE, MeteoClient.SABLE, MeteoClient.BRUME, MeteoClient.BLIZZARD,
        MeteoClient.TEMPETE};

    @Test
    void parTempsClairLeSoleilEstEntier() {
        assertEquals(0f, LumiereRegles.voile(MeteoClient.CLAIR, 1f));
        for (byte m : METEOS) {
            assertEquals(0f, LumiereRegles.voile(m, 0f));
            assertEquals(0f, LumiereRegles.voile(m, -1f));
            assertEquals(0f, LumiereRegles.voile(m, Float.NaN));
        }
        assertEquals(0f, LumiereRegles.voile((byte) 42, 1f), "météo inconnue : rien");
    }

    @Test
    void leVoileMonteAvecLaMeteoSansJamaisDepasserUn() {
        for (byte m : METEOS) {
            float avant = 0f;
            for (int i = 1; i <= 100; i++) {
                float v = LumiereRegles.voile(m, i / 100f);
                assertTrue(v >= avant && v <= 1f, "météo " + m + " à " + i + " % : " + v);
                avant = v;
            }
            assertTrue(avant >= 0.7f, "météo " + m + " à fond : le soleil doit être bien caché");
        }
    }

    @Test
    void lesTempetesCachentToutLeSoleilDesLaMoitie() {
        assertEquals(1f, LumiereRegles.voile(MeteoClient.BLIZZARD, 0.5f));
        assertEquals(1f, LumiereRegles.voile(MeteoClient.TEMPETE, 0.75f));
        assertTrue(LumiereRegles.voile(MeteoClient.PLUIE, 1f) < 1f, "il fait encore jour sous la pluie");
    }

    @Test
    void leVentPartDeLaBriseEtNeSautePasDUneMeteoALAutre() {
        assertEquals(LumiereRegles.BRISE, LumiereRegles.vent(MeteoClient.CLAIR, 0f));
        assertEquals(LumiereRegles.BRISE, LumiereRegles.vent((byte) 42, 1f), "météo inconnue : temps clair");
        for (byte m : METEOS) {
            assertEquals(LumiereRegles.BRISE, LumiereRegles.vent(m, 0f), "le fondu part de la brise et y revient");
            assertEquals(LumiereRegles.BRISE, LumiereRegles.vent(m, Float.NaN));
            for (int i = 1; i <= 120; i++) {
                float v = LumiereRegles.vent(m, i / 100f), avant = LumiereRegles.vent(m, (i - 1) / 100f);
                assertTrue(v >= 0f && v <= 1f && Math.abs(v - avant) < 0.01f, "météo " + m + " à " + i + " % : " + v);
            }
        }
        assertEquals(1f, LumiereRegles.vent(MeteoClient.BLIZZARD, 1f));
        assertTrue(LumiereRegles.vent(MeteoClient.BRUME, 1f) < LumiereRegles.BRISE, "sous la brume, plus un souffle");
    }

    @Test
    void leSoleilPencheVersLeSudSansChangerDeLongueur() {
        // midi : droit au-dessus ; penché de 28°, il descend un peu et part vers +Z
        float haut = LumiereRegles.hautPenche(1f, 28f), sud = LumiereRegles.sudPenche(1f, 28f);
        assertEquals(0.8829f, haut, 1e-3f);
        assertEquals(0.4695f, sud, 1e-3f);
        for (float a = 0; a < 6.28f; a += 0.1f) {
            float x = (float) -Math.sin(a), y = (float) Math.cos(a);
            float y2 = LumiereRegles.hautPenche(y, 28f), z2 = LumiereRegles.sudPenche(y, 28f);
            assertEquals(1f, x * x + y2 * y2 + z2 * z2, 1e-5f);
        }
    }

    @Test
    void sansPencherLeSoleilNeBougePasDUnBit() {
        for (float a = 0; a < 6.28f; a += 0.01f) {
            float y = (float) Math.cos(a);
            assertEquals(Float.floatToIntBits(y), Float.floatToIntBits(LumiereRegles.hautPenche(y, 0f)));
            assertEquals(0f, LumiereRegles.sudPenche(y, 0f), 0f);
        }
    }
}
