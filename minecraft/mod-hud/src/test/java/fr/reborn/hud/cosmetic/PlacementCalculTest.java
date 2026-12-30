package fr.reborn.hud.cosmetic;

import fr.reborn.hud.cosmetic.CosmeticTransform.Anchor;
import fr.reborn.hud.cosmetic.PlacementCalcul.Forme;
import fr.reborn.hud.cosmetic.PlacementCalcul.Vue;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementCalculTest {

    private static final float L = 960, H = 540;

    /** Caméra du jeu : projection à profondeur inversée, rotation quelconque, léger balancement. */
    private static Vue vue(float lacet, float tangage) {
        Matrix4f clip = new Matrix4f().perspective((float) Math.toRadians(50), L / H, 1000f, 0.05f, true)
            .translate(0.02f, -0.03f, 0).rotateZ(0.01f).rotateX(tangage).rotateY(lacet);
        return new Vue().regler(clip, L, H);
    }

    private static Vector2f ecran(Vue v, Vector3f p) {
        Vector2f o = new Vector2f();
        assertTrue(v.projeter(p, o));
        return o;
    }

    private static Vector3f devant(Vue v, float d, float cote, float haut) {
        return v.axe(2, new Vector3f()).mul(d).add(v.axe(0, new Vector3f()).mul(cote)).add(v.axe(1, new Vector3f()).mul(haut)).add(v.oeil());
    }

    private static void pres(Vector3f a, Vector3f b, float tol) { assertTrue(a.distance(b) < tol, a + " / " + b); }

    private static void memeRotation(Matrix3f a, float[] deg) {
        CosmeticTransform t = new CosmeticTransform(Anchor.TORSO, 0, 0, 0, deg[0], deg[1], deg[2], 1);
        assertTrue(a.equals(PlacementCalcul.rotation(t), 2e-3f), a + "\n" + PlacementCalcul.rotation(t));
    }

    /** Une forme de sabre : longue, plate, courbe, garde près d'un bout ; un display de guingois. */
    private static Forme[] sabre() {
        List<Vector3f> l = new ArrayList<>();
        for (int i = 0; i <= 30; i++) {
            float y = i / 16f - 1, x = 0.06f * (1 - 4 * (i / 30f - 0.5f) * (i / 30f - 0.5f));
            for (int k = 0; k < 4; k++) l.add(new Vector3f(x + (k % 2 == 0 ? -0.05f : 0.05f), y, k < 2 ? -0.02f : 0.02f));
        }
        for (int k = 0; k < 8; k++) l.add(new Vector3f(k % 2 == 0 ? -0.12f : 0.15f, k / 4 == 0 ? -0.6f : -0.55f, k / 2 % 2 == 0 ? -0.1f : 0.1f));
        Vector3f[] brut = l.toArray(new Vector3f[0]);
        Matrix4f fixe = new Matrix4f().translation(0.2f, 0.3f, 0.35f).rotateXYZ(0.1f, 0, 2.53f).scale(0.89f),
            tete = new Matrix4f().translation(0.35f, -0.5f, 0.6f).rotateXYZ(0.1f, 0, 2.53f).scale(1.52f);
        return new Forme[]{forme(brut, fixe), forme(brut, tete), new Forme(brut)};
    }

    private static Forme forme(Vector3f[] p, Matrix4f m) {
        Vector3f[] r = new Vector3f[p.length];
        for (int i = 0; i < p.length; i++) r[i] = m.transformPosition(new Vector3f(p[i]));
        return new Forme(r);
    }

    private static Vector3f bout(CosmeticTransform t, Forme f, int i) {
        return PlacementCalcul.matrice(t).transformPosition(new Vector3f(f.points[i]));
    }

    /* ================================================================ glisser */

    @Test
    void uneFlecheSuitLaSourisAuPixel() {
        Random h = new Random(4);
        for (int n = 0; n < 300; n++) {
            Vue v = vue(h.nextFloat() * 6, h.nextFloat() - 0.5f);
            Vector3f p = devant(v, 2 + h.nextFloat() * 3, h.nextFloat() - 0.5f, h.nextFloat() - 0.5f);
            Vector3f axe = new Vector3f(h.nextFloat() - 0.5f, h.nextFloat() - 0.5f, h.nextFloat() - 0.5f).normalize();
            if (Math.abs(axe.dot(v.axe(2, new Vector3f()))) > 0.9f) continue;
            float s = h.nextFloat() - 0.5f;
            Vector3f q = new Vector3f(axe).mul(s).add(p);
            Vector2f e = ecran(v, q);
            assertEquals(s, PlacementCalcul.surAxe(v, p, axe, e.x, e.y), 2e-3f);
            // un peu à côté de la flèche : le point atteint reste au plus près de la souris
            Vector2f a = ecran(v, p), dir = new Vector2f(e).sub(a).normalize();
            assertEquals(s, PlacementCalcul.surAxe(v, p, axe, e.x - dir.y * 9, e.y + dir.x * 9), 3e-3f);
        }
    }

    @Test
    void uneFlecheVersLaCameraNeSeTirePas() {
        Vue v = vue(1, 0.2f);
        Vector3f p = devant(v, 3, 0, 0);
        assertTrue(Float.isNaN(PlacementCalcul.surAxe(v, p, new Vector3f(p).sub(v.oeil()).normalize(), 500, 200)));
    }

    @Test
    void lObjetAttrapeResteSousLaSouris() {
        Vue v = vue(2.2f, -0.4f);
        Vector3f p = devant(v, 3.2f, 0.2f, -0.1f);
        Vector3f q = PlacementCalcul.dansLePlan(v, p, 640, 123, new Vector3f());
        Vector2f e = ecran(v, q);
        assertEquals(640, e.x, 0.02f);
        assertEquals(123, e.y, 0.02f);
        assertEquals(v.recul(p), v.recul(q), 1e-3f);
        Vector2f ici = ecran(v, p);
        pres(p, PlacementCalcul.dansLePlan(v, p, ici.x, ici.y, new Vector3f()), 1e-3f);
    }

    /* ================================================================ tourner */

    @Test
    void unAnneauSuitLaSouris() {
        Random h = new Random(7);
        for (int n = 0; n < 300; n++) {
            Vue v = vue(h.nextFloat() * 6, h.nextFloat() - 0.5f);
            Vector3f c = devant(v, 3, 0.3f, 0.1f);
            Matrix3f r = new Matrix3f().rotationXYZ(h.nextFloat() * 6, h.nextFloat() * 6, h.nextFloat() * 6);
            Vector3f axe = r.getColumn(2, new Vector3f()), u = r.getColumn(0, new Vector3f()), w = r.getColumn(1, new Vector3f());
            if (Math.abs(axe.dot(new Vector3f(c).sub(v.oeil()).normalize())) < 0.3f) continue;
            float a = h.nextFloat() * 6 - 3;
            Vector3f p = new Vector3f(u).mul((float) Math.cos(a) * 0.4f).add(new Vector3f(w).mul((float) Math.sin(a) * 0.4f)).add(c);
            Vector2f e = ecran(v, p);
            assertEquals(a, PlacementCalcul.surAnneau(v, c, axe, u, e.x, e.y), 2e-3f);
        }
    }

    @Test
    void lesAnglesRedonnentLaRotationSansSauter() {
        Random h = new Random(1);
        for (int n = 0; n < 200; n++) {
            Matrix3f r = new Matrix3f().rotationXYZ(h.nextFloat() * 6, h.nextFloat() * 6, h.nextFloat() * 6);
            float[] a = PlacementCalcul.angles(r, 0, 0, 0);
            memeRotation(r, a);
            // tourner par petits pas autour d'un axe de l'objet : jamais la deuxième écriture de la même rotation
            for (int k = 0; k < 40; k++) {
                float[] avant = a;
                a = PlacementCalcul.angles(r.rotateX(0.02f), a[0], a[1], a[2]);
                memeRotation(r, a);
                float cos = Math.abs((float) Math.cos(Math.toRadians(a[1])));
                if (cos > 0.3f) for (int i = 0; i < 3; i++)
                    assertTrue(Math.abs(PlacementCalcul.tour(a[i] - avant[i])) < 8, "saut " + avant[i] + " → " + a[i]);
            }
        }
    }

    @Test
    void lesAnglesDejaEnregistresNeBougentPas() {
        for (float[] a : new float[][]{{180, 180, 0}, {0, 90, -12}, {10, 120, -170}, {0, 0, 0}, {33, -90, 5}, {-179, 95, 12}}) {
            CosmeticTransform t = new CosmeticTransform(Anchor.HEAD, 0.1f, 0.2f, 0.3f, a[0], a[1], a[2], 0.6f);
            float[] b = PlacementCalcul.angles(PlacementCalcul.rotation(t), a[0], a[1], a[2]);
            for (int i = 0; i < 3; i++) assertEquals(0, PlacementCalcul.tour(a[i] - b[i]), 0.05, a[0] + " " + a[1] + " " + a[2]);
        }
    }

    @Test
    void blocageDeCardan() {
        // l'étui : y = 90°, x et z tournent alors autour du même axe
        CosmeticTransform t = new CosmeticTransform(Anchor.PELVIS, 0.3f, 0, 0.1f, 20, 90, -12, 0.85f);
        Matrix3f r = PlacementCalcul.rotation(t);
        float[] a = PlacementCalcul.angles(r, 20, 90, -12);
        memeRotation(r, a);
        assertEquals(20, a[0], 0.01);
        for (int axe = 0; axe < 3; axe++) for (float d : new float[]{-0.7f, -0.001f, 0.001f, 0.4f, 1.6f}) {
            CosmeticTransform u = t.copy();
            Vector3f c = new Vector3f(0.1f, 0.2f, 0), centre = PlacementCalcul.centre(u, c);
            PlacementCalcul.tourner(u, r, axe, d, c, centre);
            Matrix3f vise = new Matrix3f(r);
            if (axe == 0) vise.rotateX(d); else if (axe == 1) vise.rotateY(d); else vise.rotateZ(d);
            memeRotation(vise, new float[]{u.rotX, u.rotY, u.rotZ});
            pres(centre, PlacementCalcul.centre(u, c), 1e-3f);
        }
    }

    /* ================================================================ taille, os, symétrie */

    @Test
    void agrandirGardeLeCentre() {
        CosmeticTransform t = new CosmeticTransform(Anchor.TORSO, 0.1f, -0.2f, 0.3f, 12, 34, 56, 0.9f);
        Vector3f c = new Vector3f(0.2f, 0.3f, 0.35f), centre = PlacementCalcul.centre(t, c);
        t.scale = PlacementCalcul.borneTaille(1.8f);
        PlacementCalcul.poserCentre(t, c, centre);
        pres(centre, PlacementCalcul.centre(t, c), 1e-5f);
        assertEquals(PlacementCalcul.TAILLE_MAX, PlacementCalcul.borneTaille(80));
        assertEquals(PlacementCalcul.TAILLE_MIN, PlacementCalcul.borneTaille(0));
        PlacementCalcul.poserCentre(t, c, new Vector3f(50, 0, 0));
        assertEquals(PlacementCalcul.POS_MAX, t.posX);
    }

    @Test
    void changerDOsNeBougePasLObjet() {
        Forme[] f = sabre();
        CosmeticTransform t = new CosmeticTransform(Anchor.TORSO, 0.1f, -0.2f, 0.3f, 12, 34, 56, 0.9f);
        Matrix4f corps = new Matrix4f().rotateXYZ(3, 0.2f, 0.1f).scale(0.9375f).translate(0, 0.35f, 0),
            tete = new Matrix4f().rotateXYZ(3.2f, -0.4f, 0).scale(0.9375f).translate(0, -0.15f, 0);
        Matrix4f avant = corps.mul(PlacementCalcul.matrice(t), new Matrix4f());
        PlacementCalcul.changerOs(t, corps, tete, f[0], f[1]);
        Matrix4f apres = tete.mul(PlacementCalcul.matrice(t), new Matrix4f());
        for (int i = 0; i < f[0].points.length; i += 7)
            pres(avant.transformPosition(new Vector3f(f[0].points[i])), apres.transformPosition(new Vector3f(f[1].points[i])), 4e-3f);
        assertEquals(0.9f * 0.89f / 1.52f, t.scale, 1e-3f);
    }

    @Test
    void symetrieDUnSabreEtRetour() {
        Forme[] f = sabre();
        assertTrue(Math.abs(f[0].axeSymetrie().dot(f[0].axes[2])) > 0.99f, "un sabre est symétrique dans son épaisseur");
        CosmeticTransform t = new CosmeticTransform(Anchor.RIGHT_ARM, 0.3f, 0.1f, 0.1f, 5, 80, -12, 0.85f), u = t.copy();
        PlacementCalcul.symetrie(u, f[0]);
        assertEquals(Anchor.LEFT_ARM, u.anchor);
        for (int i : new int[]{0, 60, 120}) {   // poignée, milieu, pointe : au reflet, à l'épaisseur de la lame près
            Vector3f p = bout(t, f[0], i);
            p.x = -p.x;
            pres(p, bout(u, f[0], i), 0.05f);
        }
        PlacementCalcul.symetrie(u, f[0]);
        for (int i : new int[]{0, 60, 120}) pres(bout(t, f[0], i), bout(u, f[0], i), 2e-3f);
    }

    @Test
    void unMasqueCentreEstDejaSymetrique() {
        List<Vector3f> l = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int y = -4; y <= 5; y++) l.add(new Vector3f(x / 16f, y / 16f, (Math.abs(x) + y * 0.3f) / 40f));
        Forme f = new Forme(l.toArray(new Vector3f[0]));
        CosmeticTransform t = CosmeticTransform.casque(), u = t.copy();
        PlacementCalcul.symetrie(u, f);
        for (int i = 0; i < f.points.length; i += 9) {
            Vector3f p = bout(t, f, i);
            p.x = -p.x;
            float d = Float.MAX_VALUE;
            for (int j = 0; j < f.points.length; j++) d = Math.min(d, p.distance(bout(u, f, j)));
            assertTrue(d < 2e-3f);
        }
    }

    /* ================================================================ emplacements tout prêts */

    @Test
    void lesEmplacementsToutPretsCouchentLeSabre() {
        Forme[] f = sabre();
        CosmeticTransform defaut = CosmeticTransform.defaultFor(Anchor.TORSO);
        int manche = 0, pointe = 120;
        for (PlacementsPrets p : new PlacementsPrets[]{PlacementsPrets.DOS, PlacementsPrets.TRAVERS, PlacementsPrets.REINS,
            PlacementsPrets.HANCHE_GAUCHE, PlacementsPrets.HANCHE_DROITE}) {
            CosmeticTransform t = defaut.copy();
            p.poser(t, defaut, f[0], f[1], f[2]);
            assertEquals(defaut.scale, t.scale, 1e-4f);
            float haut = t.anchor == Anchor.PELVIS ? 0.70f : 0.35f;
            Vector3f a = bout(t, f[0], manche), b = bout(t, f[0], pointe);
            Vector3f c = PlacementCalcul.centre(t, f[0].centre);
            float dedans = Float.MAX_VALUE;
            for (int i = 0; i < f[0].points.length; i++) {
                Vector3f q = bout(t, f[0], i);
                boolean hanche = p == PlacementsPrets.HANCHE_GAUCHE || p == PlacementsPrets.HANCHE_DROITE;
                dedans = Math.min(dedans, hanche ? Math.abs(q.x) - 4 / 16f : q.z - 2 / 16f);
            }
            assertTrue(dedans > 0, p + " entre dans le corps : " + dedans);
            assertTrue(dedans < 0.05f, p + " flotte : " + dedans);
            switch (p) {
                case DOS -> assertTrue(a.y < b.y - 1 && Math.abs(a.x - b.x) < 0.2f);
                case TRAVERS -> assertTrue(a.y < b.y - 0.8f && a.x < b.x - 0.6f, "poignée à l'épaule droite");
                case REINS -> assertTrue(a.x < b.x - 1 && Math.abs(c.y + haut - 10.5f / 16f) < 0.05f);
                case HANCHE_GAUCHE -> assertTrue(c.x > 0.25f && a.z < b.z - 1 && a.y < b.y);
                default -> assertTrue(c.x < -0.25f && a.z < b.z - 1 && a.y < b.y);
            }
            if (p == PlacementsPrets.HANCHE_GAUCHE) {   // le fil vers le haut : le milieu plus haut que la ligne des bouts
                Vector3f m = bout(t, f[0], 60);
                assertTrue(m.y < (a.y + b.y) / 2);
            }
        }
    }

    @Test
    void lesEmplacementsDeTeteTournentAutourDElle() {
        Forme[] f = sabre();
        CosmeticTransform defaut = CosmeticTransform.casque();
        for (PlacementsPrets p : PlacementsPrets.pour(fr.reborn.hud.menu.inventory.CosmeticSlot.MASQUE)) {
            CosmeticTransform t = defaut.copy();
            p.poser(t, defaut, f[0], f[1], f[2]);
            assertEquals(p == PlacementsPrets.CEINTURE ? Anchor.PELVIS : Anchor.HEAD, t.anchor);
            if (p == PlacementsPrets.DEFAUT) assertEquals(defaut.serialize(), t.serialize());
        }
    }

    /* ================================================================ accroche, contour */

    @Test
    void accrocheDouce() {
        assertEquals(3.5f, PlacementCalcul.accrocher(3.6f, 0.5f), 1e-5f);
        assertEquals(3.75f, PlacementCalcul.accrocher(3.75f, 0.5f), 1e-5f);
        float avant = PlacementCalcul.accrocher(-2, 0.5f);
        for (float v = -2; v < 2; v += 0.01f) {
            float a = PlacementCalcul.accrocher(v, 0.5f);
            assertTrue(a >= avant - 1e-5f && a - avant < 0.025f, "jamais de saut ni de recul");
            assertTrue(Math.abs(a - v) <= 0.126f, "jamais à plus d'un quart de cran de la souris");
            avant = a;
        }
        assertEquals(3.5f, PlacementCalcul.cran(3.27f, 0.5f, 1), 1e-5f);
        assertEquals(3, PlacementCalcul.cran(3.27f, 0.5f, -1), 1e-5f);
        assertEquals(4, PlacementCalcul.cran(3.5f, 0.5f, 1), 1e-5f);
        assertEquals(-5, PlacementCalcul.cran(0, 5, -1), 1e-5f);
    }

    @Test
    void contourDUnObjet() {
        float[] xy = {0, 0, 10, 0, 10, 4, 0, 4, 5, 2, 3, 1, 10, 2, 0, 0};
        float[] c = PlacementCalcul.contour(xy, 8);
        assertEquals(8, c.length);
        assertEquals(40, PlacementCalcul.aire(c), 1e-4f);
        assertTrue(PlacementCalcul.dedans(c, 5, 3, 0));
        assertFalse(PlacementCalcul.dedans(c, 5, 5, 0));
        assertTrue(PlacementCalcul.dedans(c, 5, 5, 1.5f));
        assertEquals(0, PlacementCalcul.contour(new float[0], 0).length);
    }

    /* ================================================================ annuler, rétablir */

    @Test
    void annulerEtRetablir() {
        PlacementHistorique h = new PlacementHistorique();
        CosmeticTransform a = new CosmeticTransform(), b = a.copy(), c = a.copy(), d = a.copy();
        b.posX = 1;
        c.posX = 2;
        d.posX = 3;
        h.noter("k", a, a.copy(), null, 0);
        assertFalse(h.peutAnnuler(), "rien n'a changé : rien à annuler");
        h.noter("k", a, b, "x+", 1000);
        h.noter("k", b, c, "x+", 1200);        // même bouton, tout de suite après : un seul pas
        h.noter("k", c, d, "x+", 5000);
        assertEquals(2, h.annuler().avant().posX);
        assertEquals(0, h.annuler().avant().posX);
        assertNull(h.annuler());
        assertEquals(2, h.retablir().apres().posX);
        h.noter("k", c, b, null, 9000);
        assertFalse(h.peutRetablir(), "un nouveau geste efface ce qui était à rétablir");
    }
}
