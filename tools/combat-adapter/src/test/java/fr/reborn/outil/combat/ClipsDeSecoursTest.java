package fr.reborn.outil.combat;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClipsDeSecoursTest {

    /** Une pose debout inventée, qui ne vient d'aucun fichier du mod. */
    private static float[] debout() {
        float[] p = new float[Clip.LIGNE];
        p[Clip.CORPS + 3] = p[Clip.TRONC + 3] = p[Clip.TETE + 3] = 1;
        float[][] l = {{Clip.TAILLE, 0, .75f, 0}, {Clip.COUDE_D, .4f, 1.15f, 0}, {Clip.MAIN_D, .3f, 1.3f, -.3f}, {Clip.COUDE_G, -.4f, 1.15f, 0},
                {Clip.MAIN_G, -.2f, 1.25f, -.4f}, {Clip.GENOU_D, .12f, .4f, -.05f}, {Clip.PIED_D, .12f, .1f, 0}, {Clip.GENOU_G, -.12f, .4f, -.05f},
                {Clip.PIED_G, -.12f, .1f, 0}, {Clip.EPAULE_D, .37f, 1.37f, 0}, {Clip.EPAULE_G, -.37f, 1.37f, 0}};
        for (float[] x : l) Clip.poser(p, (int) x[0], new Vector3f(x[1], x[2], x[3]));
        return p;
    }

    private static Map<String, Clip> tous() {
        float[][] poses = new float[60][];
        for (int i = 0; i < 60; i++) {
            poses[i] = debout();
            poses[i][Clip.MAIN_D] += i / 200f;
        }
        return ClipsDeSecours.creer(n -> new Clip(true, poses));
    }

    @Test
    void chaqueNomATrouveSonClip() {
        Map<String, Clip> l = tous();
        assertEquals(new HashSet<>(ClipsDeSecours.NOMS.values()), l.keySet());
        l.forEach((nom, c) -> {
            assertTrue(c.poses().length >= 2, nom);
            assertFalse(c.vertical(), nom + " : le saut reste au serveur et à Minecraft");
            for (float[] p : c.poses()) for (float x : p) assertTrue(Float.isFinite(x), nom);
            assertEquals(c.poses().length, Clip.lire(c.json()).poses().length);
        });
    }

    @Test
    void lesEsquivesAvancentEtReculent() {
        Map<String, Clip> l = tous();
        assertEquals(-4.5f, fin(l.get("esquive_avant")), 0.01f);
        assertEquals(-6.5f, fin(l.get("esquive_air")), 0.01f);
        assertEquals(4.2f, fin(l.get("esquive_arriere")), 0.01f);
        assertEquals(0, fin(l.get("saut_avant")), 0.001f);
        assertTrue(l.get("esquive_arriere").duree() >= 0.72f);
    }

    private static float fin(Clip c) { return c.poses()[c.poses().length - 1][Clip.DEPLACEMENT + 2]; }

    @Test
    void marcheEtCourseBouclentSansSaut() {
        for (String n : new String[] {"marche", "course"}) {
            float[][] p = tous().get(n).poses();
            assertArrayEquals(p[0], p[p.length - 1], 1e-5f, n);
            for (int i = 1; i < p.length; i++) {
                assertTrue(Clip.point(p[i], Clip.PIED_D).distance(Clip.point(p[i - 1], Clip.PIED_D)) < 0.2f, n + " image " + i);
            }
        }
    }

    @Test
    void leMiroirDuMiroirEstLOriginal() {
        Clip c = tous().get("esquive_arriere");
        Clip d = ClipsDeSecours.miroir(ClipsDeSecours.miroir(c));
        for (int i = 0; i < c.poses().length; i++) assertArrayEquals(c.poses()[i], d.poses()[i], 1e-6f);
    }
}
