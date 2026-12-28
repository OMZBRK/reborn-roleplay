package fr.reborn.hud.meteo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeteoCourbesTest {

    private static final byte[] METEOS = {MeteoClient.PLUIE, MeteoClient.SABLE, MeteoClient.BRUME, MeteoClient.BLIZZARD, MeteoClient.TEMPETE};

    /** Les formules de {@code FogRendererMeteoMixin} telles que les joueurs les ont vues jusqu'à la 0.5.7. */
    private static float avant(byte type, float i, float environmentalEnd, float renderDistanceEnd) {
        if (type == MeteoClient.BLIZZARD || type == MeteoClient.TEMPETE) {
            float vis = (float) (6.0 * Math.exp(4.0 * Math.log(2.0) * (1.0 - Math.max(0f, Math.min(1f, i)))));
            return lerpDistance(environmentalEnd, vis * 1.15f, Math.min(1f, i * 3f));
        }
        if (type == MeteoClient.SABLE) {
            return lerpDistance(environmentalEnd, (float) (140f * Math.pow(12f / 140f, Math.pow(i, 1.4))), Math.min(1f, i * 4f));
        }
        if (type == MeteoClient.PLUIE) return lerpDistance(renderDistanceEnd, 40f, i * i * (3f - 2f * i));
        return lerpDistance(environmentalEnd, (float) (72f * Math.pow(5f / 72f, i)), Math.min(1f, i * 4f));
    }

    private static float lerpDistance(float a, float b, float t) {
        return 1f / lerp(1f / Math.max(a, 0.01f), 1f / Math.max(b, 0.01f), t);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    @Test
    void leBrouillardNeBougePasDUnBloc() {
        for (byte type : METEOS) {
            for (int pc = 1; pc <= 100; pc++) {
                for (float rendu : new float[] {128f, 192f, 512f}) {
                    float i = pc / 100f;
                    assertEquals(avant(type, i, MeteoCourbes.AIR, rendu), MeteoCourbes.fin(type, i, MeteoCourbes.AIR, rendu),
                        "météo " + type + " à " + pc + " %");
                }
            }
        }
    }

    @Test
    void laVisibiliteEstCelleDuPlugin() {
        assertEquals(6f, MeteoCourbes.visibilite(1f), 1e-4f);
        assertEquals(12f, MeteoCourbes.visibilite(0.75f), 1e-4f);
        assertEquals(48f, MeteoCourbes.visibilite(0.25f), 1e-3f);
        assertEquals(6f, MeteoCourbes.visibilite(3f), 1e-4f, "bornée");
    }

    @Test
    void plusLaMeteoEstForteMoinsOnVoitLoin() {
        for (byte type : METEOS) {
            float avant = Float.MAX_VALUE;
            for (int pc = 1; pc <= 100; pc++) {
                float d = MeteoCourbes.fin(type, pc / 100f, MeteoCourbes.AIR, 192f);
                assertTrue(d > 0 && d <= avant, "météo " + type + " à " + pc + " %");
                avant = d;
            }
        }
    }

    @Test
    void leDebutDUnFonduNeSautePas() {
        for (byte type : METEOS) {
            float d = MeteoCourbes.fin(type, 0.001f, MeteoCourbes.AIR, 192f), repos = type == MeteoClient.PLUIE ? 192f : MeteoCourbes.AIR;
            assertEquals(repos, d, repos * 0.08f, "météo " + type);
        }
    }
}
