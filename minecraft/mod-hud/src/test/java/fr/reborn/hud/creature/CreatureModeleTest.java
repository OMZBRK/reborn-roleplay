package fr.reborn.hud.creature;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ce que le modèle d'exemple envoie vraiment au jeu : place, sens des faces, lumière, faces de dos. */
class CreatureModeleTest {

    private static final int LUMIERE = 0x00A000B0;

    private record Sommet(Vector3f p, Vector3f n, int lumiere) {}

    private static List<Sommet> dessiner(CreatureEntree c, float tx, float ty, float tz, double distance2) {
        List<Sommet> s = new ArrayList<>();
        VertexConsumer tampon = (VertexConsumer) Proxy.newProxyInstance(CreatureModeleTest.class.getClassLoader(), new Class<?>[] {VertexConsumer.class},
            (proxy, methode, a) -> {
                assertEquals(11, a.length, "seul l'envoi à onze paramètres ne crée rien");
                s.add(new Sommet(new Vector3f((float) a[0], (float) a[1], (float) a[2]), new Vector3f((float) a[8], (float) a[9], (float) a[10]), (int) a[7]));
                return null;
            });
        // la pile telle que LivingEntityRenderer.submit la laisse
        PoseStack pile = new PoseStack();
        pile.translate(tx, ty, tz);
        pile.scale(-1, -1, 1);
        pile.translate(0, -1.501f, 0);
        CreatureModele m = new CreatureModele();
        m.poser(c.espece, c, distance2);
        m.dessiner(pile, tampon, LUMIERE, 0, -1);
        return s;
    }

    private static CreatureEntree exemple(boolean detail) {
        CreatureEntree c = new CreatureEntree(1);
        c.espece = Exemple.espece();
        c.detail = detail;
        return c;
    }

    @Test
    void placeEtSensDesFaces() {
        List<Sommet> s = dessiner(exemple(true), 0, 0, 0, 1e9);
        assertEquals(44 * 4, s.size());
        Vector3f bas = new Vector3f(1e9f), haut = new Vector3f(-1e9f);
        for (int i = 0; i < s.size(); i += 4) {
            Vector3f a = s.get(i).p, b = s.get(i + 1).p, d = s.get(i + 3).p;
            Vector3f versDehors = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            assertTrue(versDehors.dot(s.get(i).n) > 0.999f, "face " + i / 4 + " : sens ou normale faux");
            for (int k = 0; k < 4; k++) {
                bas.min(s.get(i + k).p);
                haut.max(s.get(i + k).p);
            }
        }
        // debout sur ses pieds, à la taille annoncée, la tête du côté −Z
        assertEquals(0, bas.y, 0.02);
        assertTrue(haut.y > 0.5 && haut.y < 1, "hauteur " + haut.y);
        assertTrue(-bas.z > haut.z, "le modèle regarde vers −Z");
    }

    @Test
    void yeuxBrillantsSeulement() {
        long brillants = dessiner(exemple(true), 0, 0, 0, 1e9).stream().filter(v -> v.lumiere == LightCoordsUtil.FULL_BRIGHT).count();
        assertTrue(brillants > 0 && brillants < 60, brillants + " sommets brillants");
    }

    @Test
    void versionSimplePlusLegere() {
        assertTrue(dessiner(exemple(false), 0, 0, 0, 1e9).size() < 44 * 4);
    }

    @Test
    void facesDeDosNonEnvoyees() {
        CreatureEntree c = exemple(true);
        List<Sommet> tout = dessiner(c, 6, -1.6f, 8, 1e9), utiles = dessiner(c, 6, -1.6f, 8, 36 + 2.56 + 64);
        assertTrue(utiles.size() < tout.size() * 0.7, utiles.size() + " sur " + tout.size());
        // aucune face tournée vers la caméra (à l'origine) ne manque
        long face = tout.stream().filter(v -> v.p.dot(v.n) < 0).count(), gardees = utiles.stream().filter(v -> v.p.dot(v.n) < 0).count();
        assertEquals(face, gardees);
    }

    @Test
    void leRegardTourneLaTete() {
        CreatureEntree c = exemple(true);
        float[] droit = minMaxX(dessiner(c, 0, 0, 0, 1e9));
        c.lacet = (float) Math.toRadians(45);   // comme le jeu : positif vers la droite de l'animal
        float[] tourne = minMaxX(dessiner(c, 0, 0, 0, 1e9));
        // il regarde vers −Z : sa droite est du côté +X
        assertTrue(tourne[1] > droit[1] + 0.05f, tourne[1] + " contre " + droit[1]);
    }

    private static float[] minMaxX(List<Sommet> s) {
        return new float[] {(float) s.stream().mapToDouble(v -> v.p.x).min().orElseThrow(), (float) s.stream().mapToDouble(v -> v.p.x).max().orElseThrow()};
    }
}
