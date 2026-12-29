package fr.reborn.hud.modele;

import com.zigythebird.bendable_cuboids.impl.BendUtil;
import com.zigythebird.bendable_cuboids.impl.Plane;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La pliure des armures est celle du corps : comparée à la vraie bibliothèque, et sans déchirure au-delà de la peau. */
class PliureTest {

    private static Vector3f vraie(float y, float z, float pli, float pivot, boolean membre) {
        // repère du cube, en pixels : 12 de haut autour du pivot
        Plane bas = new Plane(new Vector3f(0, 1, 0), new Vector3f(0, pivot + 6, 0)), haut = new Plane(new Vector3f(0, 1, 0), new Vector3f(0, pivot - 6, 0));
        return BendUtil.getBend(0, pivot, 0, bas, haut, membre, false, 12, 4, 0, true, pli).apply(new Vector3f(1, y, z));
    }

    @Test
    void commeLaPeau() {
        Pliure p = new Pliure();
        for (boolean membre : new boolean[]{true, false}) {
            float pivot = membre ? 4 : 6;
            for (float pli = -2.6f; pli <= 2.6f; pli += 0.13f) {
                if (Math.abs(pli) < 0.01f) continue;
                p.regler(pli, pivot / 16, membre);
                for (float z = -2; z <= 2; z += 0.5f) {
                    for (float y = pivot - 6; y <= pivot + 6; y += 0.5f) {
                        boolean tourne = membre ? y > pivot + 0.001f : y < pivot - 0.001f;
                        Vector3f v = vraie(y, z, pli, pivot, membre);
                        p.plier(y / 16, z / 16, tourne);
                        String ou = "membre=" + membre + " pli=" + pli + " y=" + y + " z=" + z;
                        assertEquals(v.y, p.y * 16, 0.01f, ou);
                        assertEquals(v.z, p.z * 16, 0.01f, ou);
                    }
                }
            }
        }
    }

    @Test
    void lesDeuxMoitiesSeRejoignentHorsDeLaPeau() {
        Pliure p = new Pliure();
        for (float pli : new float[]{-1.5f, -0.8f, 0.5f, 1.2f, 1.55f}) {
            p.regler(pli, 4 / 16f, true);
            for (float z = -3.4f; z <= 3.4f; z += 0.2f) {
                p.plier(4 / 16f, z / 16, false);
                float y = p.y, zz = p.z;
                p.plier(4 / 16f, z / 16, true);
                assertEquals(y, p.y, 0.02f / 16, "pli=" + pli + " z=" + z);
                assertEquals(zz, p.z, 0.02f / 16, "pli=" + pli + " z=" + z);
            }
        }
    }

    @Test
    void jamaisDansLaPeauDuCoteDehors() {
        Pliure p = new Pliure();
        p.regler(1.2f, 4 / 16f, true);
        for (float y = -2; y <= 10; y += 0.5f) {
            for (float cote : new float[]{-1, 1}) {
                boolean tourne = y > 4;
                p.plier(y / 16, cote * 2 / 16, tourne);
                float y1 = p.y, z1 = p.z;
                p.plier(y / 16, cote * 2.5f / 16, tourne);
                assertTrue(Math.hypot(p.y - y1, p.z - z1) < 1.6f / 16, "écart anormal en y=" + y);
            }
        }
    }
}
