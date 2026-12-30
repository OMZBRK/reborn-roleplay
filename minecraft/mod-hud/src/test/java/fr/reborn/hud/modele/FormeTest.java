package fr.reborn.hud.modele;

import fr.reborn.hud.modele.Forme.Os;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Lecture des formes : ce qui est bon passe, ce qui est faux est refusé avec une phrase, et les faces sont au bon endroit. */
class FormeTest {

    private static final String FACES = "\"faces\":{\"nord\":[0,0,8,8,0],\"sud\":[8,0,16,8,0],\"est\":[0,8,8,16,0],\"ouest\":[8,8,16,16,0],"
        + "\"haut\":[0,0,8,8,0],\"bas\":[0,0,8,8,0]}";

    private static String forme(String groupes) { return "{\"format\":1,\"uv\":[16,16],\"groupes\":[" + groupes + "]}"; }

    private static String cube(String de, String a) { return "{\"de\":" + de + ",\"a\":" + a + "," + FACES + "}"; }

    private static String groupe(String os, String role, String cube) {
        return "{\"nom\":\"g\"" + (os == null ? "" : ",\"os\":\"" + os + "\"") + ",\"role\":\"" + role + "\",\"cubes\":[" + cube + "]}";
    }

    private static Forme lire(String json) throws FormeLecteur.Refus { return FormeLecteur.lire("essai", json); }

    private static void refuse(String json, String morceau) {
        FormeLecteur.Refus r = assertThrows(FormeLecteur.Refus.class, () -> lire(json));
        assertTrue(r.getMessage().contains(morceau), "message « " + r.getMessage() + " », attendu « " + morceau + " »");
    }

    @Test
    void objetOrdinaire() throws Exception {
        Forme f = lire(forme(groupe(null, "rigide", cube("[4,4,4]", "[12,12,12]"))));
        assertNull(f.armure());
        assertEquals(6, f.objet().nombre());
        float[] t = f.objet().faces;
        for (int k = 0; k < t.length; k += Maillage.FACE) {
            Vector3f n = new Vector3f(t[k], t[k + 1], t[k + 2]), a = point(t, k, 0), b = point(t, k, 1), c = point(t, k, 2);
            Vector3f dehors = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(b)).normalize();
            assertEquals(1, dehors.dot(n), 1e-4, "face " + k / Maillage.FACE + " dans le mauvais sens");
            assertTrue(new Vector3f(a).add(c).mul(0.5f).sub(0.5f, 0.5f, 0.5f).dot(n) > 0.2f, "la face doit regarder dehors");
        }
    }

    private static Vector3f point(float[] t, int k, int s) { return new Vector3f(t[k + 4 + s * 6], t[k + 5 + s * 6], t[k + 6 + s * 6]); }

    @Test
    void affichageEtImages() throws Exception {
        String j = forme(groupe(null, "rigide", cube("[4,4,4]", "[12,12,12]")));
        Forme f = lire(j.substring(0, j.length() - 1) + ",\"images\":16,\"affichage\":{\"gui\":{\"rotation\":[9,-24,0],\"translation\":[16,0,0],\"scale\":[0.5,0.5,0.5]},"
            + "\"thirdperson_righthand\":{\"scale\":[9,1,1]}},\"affichage_dos\":{\"head\":{\"rotation\":[0,0,45]}}}");
        assertEquals(16, f.rangement().images);
        assertEquals(1, f.affichage().get(ItemDisplayContext.GUI).translation().x(), 1e-6);
        assertEquals(4, f.affichage().get(ItemDisplayContext.THIRD_PERSON_LEFT_HAND).scale().x(), 1e-6, "borné à 4, et la main gauche suit la droite");
        assertEquals(45, f.auDos().get(ItemDisplayContext.HEAD).rotation().z(), 1e-6);
    }

    @Test
    void refusClairs() {
        refuse("{", "illisible");
        refuse("[]", "objet attendu");
        refuse("{\"format\":2}", "format");
        refuse("{\"format\":1,\"uv\":[16],\"groupes\":[]}", "2 nombres");
        refuse(forme(""), "aucun cube");
        refuse(forme(groupe("jambon", "rigide", cube("[0,0,0]", "[1,1,1]"))), "os « jambon »");
        refuse(forme(groupe("tete", "epaule", cube("[0,0,0]", "[1,1,1]"))), "ne va pas avec");
        refuse(forme(groupe(null, "rigide", cube("[2,0,0]", "[1,1,1]"))), "à l'envers");
        refuse(forme(groupe(null, "rigide", cube("[0,0,0]", "[1,1,1e9]"))), "hors de");
        refuse(forme(groupe(null, "rigide", "{\"de\":[0,0,0],\"a\":[1,1,1],\"faces\":{\"nord\":[0,0,1,1,45]}}")), "rotation 45");
        refuse(forme(groupe(null, "rigide", "{\"de\":[0,0,0],\"a\":[1,1,1],\"faces\":{\"nrd\":[0,0,1,1,0]}}")), "inconnue");
        refuse(forme(groupe(null, "rigide", cube("[0,0,0]", "[1,1,1]")) + "," + groupe("tete", "rigide", cube("[0,0,0]", "[1,1,1]"))), "d'autres non");
        refuse(forme(groupe(null, "rigide", "{\"de\":[0,0,0],\"a\":[1,1,1],\"faces\":{}}")), "aucune face");
    }

    @Test
    void mancheRefermeeEtMince() throws Exception {
        // une manche droite sans sa face côté corps (est, x = 4)
        String c = "{\"de\":[-0.5,8,5.5],\"a\":[3.8,16,10.5],\"faces\":{\"nord\":[0,0,8,8,0],\"sud\":[8,0,16,8,0],\"ouest\":[8,8,16,16,0]}}";
        Forme f = lire(forme(groupe("bras_droit", "rigide", c)));
        ArmureForme a = f.armure();
        assertEquals(1, a.large.length);
        assertEquals(4, a.large[0].simple().nombre(), "la face du côté du corps est rajoutée");
        assertEquals(-3.5f, minX(a.large[0].simple()), 0.01f, "3 px jusqu'au bord de la peau, 0,5 px autour");
        assertEquals(-2.5f, minX(a.mince[0].simple()), 0.01f, "bras fin : un pixel de moins, même marge");
        assertTrue(a.couvre[Os.BRAS_DROIT.ordinal()]);
        assertFalse(a.couvre[Os.BUSTE.ordinal()]);
        assertTrue(a.large[0].fin().nombre() > 4, "la version qui plie est découpée au coude");
    }

    private static float minX(Maillage m) {
        float r = 99;
        for (int k = 0; k < m.faces.length; k += Maillage.FACE) for (int s = 0; s < 4; s++) r = Math.min(r, point(m.faces, k, s).x * 16);
        return r;
    }

    @Test
    void decoupeGardeLaSurface() {
        float[] face = {0, 0, 0, 0, 0, 0, 10, 0, 0, 1, 4, 10, 0, 1, 1, 4, 0, 0, 1, 0};
        List<float[]> r = ArmureForme.couper(face, ArmureForme.Y, new float[]{2, 5, 5.5f, 20});
        assertEquals(4, r.size());
        float aire = 0;
        for (float[] p : r) {
            for (int i = 1; i + 1 < p.length / 5; i++) {
                aire += Math.abs((p[i * 5] - p[0]) * (p[i * 5 + 6] - p[1]) - (p[i * 5 + 5] - p[0]) * (p[i * 5 + 1] - p[1])) / 2;
            }
            for (int s = 0; s < p.length; s += 5) {
                assertEquals(p[s] / 4, p[s + 3], 1e-5, "l'image suit la découpe");
                assertEquals(p[s + 1] / 10, p[s + 4], 1e-5);
            }
        }
        assertEquals(40, aire, 1e-3);
        // une face couchée exactement sur un plan n'est ni perdue ni doublée
        float[] plate = {0, 5, 0, 0, 0, 0, 5, 4, 0, 1, 4, 5, 4, 1, 1, 4, 5, 0, 1, 0};
        assertEquals(1, ArmureForme.couper(plate, ArmureForme.Y, new float[]{2, 5, 8}).size());
    }

    @Test
    void pansDuBonCote() throws Exception {
        String droite = groupe("buste", "tablier_avant", cube("[4,-4,10]", "[7.9,4,11]"));
        String milieu = groupe("buste", "tablier_avant", cube("[5,-4,10]", "[11,4,11]"));
        assertEquals(ArmureForme.Pan.AVANT_DROIT.ordinal(), lire(forme(droite)).armure().large[0].numero());
        assertEquals(ArmureForme.Pan.AVANT.ordinal(), lire(forme(milieu)).armure().large[0].numero());
    }

    @Test
    void attachesDuTablier() throws Exception {
        // une lame devant les deux jambes et un bouton d'un seul côté : même pan, ils se lèvent ensemble
        String g = groupe("buste", "tablier_avant", cube("[5,-4,10]", "[11,4,11]") + "," + cube("[5,-2,11]", "[6,-1,12]"));
        ArmureForme a = lire(forme(g)).armure();
        assertEquals(1, a.large.length);
        assertEquals(ArmureForme.Pan.AVANT.ordinal(), a.large[0].numero());
    }

    /** Plié à fond, le dessous du coude est fermé : la face ajoutée relie les bords des deux moitiés et regarde dehors. */
    @Test
    void coudeFerme() throws Exception {
        for (String os : new String[]{"bras_droit", "jambe_gauche", "buste"}) {
            boolean buste = os.equals("buste");
            float[] x = os.equals("bras_droit") ? new float[]{-0.5f, 4} : buste ? new float[]{3.8f, 12.2f} : new float[]{8, 12.4f}, y = os.equals("jambe_gauche") ? new float[]{-7, 4} : new float[]{5, 16};
            String c = cube("[" + x[0] + "," + y[0] + ",5.6]", "[" + x[1] + "," + y[1] + ",10.4]");
            float[] f = lire(forme(groupe(os, "rigide", c))).armure().large[0].fin().faces;
            Pliure p = new Pliure();
            int vus = 0;
            for (float pli : new float[]{-2.2f, 2.2f}) {
                p.regler(pli, (os.startsWith("bras") ? 4 : 6) / 16f, !buste);
                for (int k = 0; k < f.length; k += Maillage.FACE) {
                    if (f[k + 3] != ArmureForme.COUDE || !p.ouvert(f[k + 6])) continue;
                    vus++;
                    float[] q = new float[12];
                    for (int s = 0; s < 4; s++) {
                        p.plier(f[k + 5 + s * 6], f[k + 6 + s * 6], f[k + 9 + s * 6] != 0);
                        q[s * 3] = f[k + 4 + s * 6];
                        q[s * 3 + 1] = p.y;
                        q[s * 3 + 2] = p.z;
                    }
                    Vector3f n = Maillage.normale(q, 3);
                    assertNotNull(n, os + " : la face doit s'ouvrir");
                    Vector3f moyenne = new Vector3f(0, f[k + 1] + p.normaleY(f[k + 1], f[k + 2]), f[k + 2] + p.normaleZ(f[k + 1], f[k + 2])).normalize();
                    assertTrue(n.dot(moyenne) > 0.6f, os + " pli " + pli + " : tournée du mauvais côté (" + n.dot(moyenne) + ")");
                }
            }
            assertEquals(2, vus, os + " : une face devant, une derrière, chacune pour un sens de pliure");
        }
    }

    @Test
    void epauliereDehors() {
        // bras en arrière à 45° et retourné d'un demi-tour : l'épaulière suit le bras, son côté reste dehors
        for (float torsion : new float[]{(float) Math.PI, 3, -3}) {
            org.joml.Quaternionf q = new org.joml.Quaternionf().rotationX(0.8f).rotateY(torsion), sans = new org.joml.Quaternionf().rotationX(0.8f);
            ArmurePose.detordre(q);
            assertTrue(q.transform(new Vector3f(0, 1, 0)).distance(sans.transform(new Vector3f(0, 1, 0))) < 1e-4, "la direction du bras ne change pas");
            assertTrue(q.transform(new Vector3f(1, 0, 0)).x > 0.98f, "côté du corps : " + q.transform(new Vector3f(1, 0, 0)));
        }
        org.joml.Quaternionf peu = new org.joml.Quaternionf().rotationX(0.8f).rotateY(0.5f), avant = new org.joml.Quaternionf(peu);
        ArmurePose.detordre(peu);
        assertEquals(avant, peu, "une petite torsion est suivie");
    }

    @Test
    void bornesDUnePlaqueTournee() throws Exception {
        Forme f = lire(forme(groupe(null, "rigide", cube("[4,0,4]", "[12,16,12]"))));
        assertEquals(8, f.bornes().length, "un cube : ses huit coins, chacun une fois");
        for (var p : f.bornes()) assertTrue(p.y() == 0 || p.y() == 1);
    }

    @Test
    void crans() {
        assertEquals(0, ArmureForme.cran(ArmureForme.Genre.PAN, 11 / 16f));
        assertEquals(3, ArmureForme.cran(ArmureForme.Genre.PAN, 16 / 16f), 1e-4);
        assertEquals(ArmureForme.PAN_CRANS - 1, ArmureForme.cran(ArmureForme.Genre.PAN, 24 / 16f), 1e-4);
        assertEquals(0, ArmureForme.cran(ArmureForme.Genre.EPAULE, 0));
        assertEquals(ArmureForme.EPAULE_CRANS - 1, ArmureForme.cran(ArmureForme.Genre.EPAULE, 6 / 16f), 1e-4);
    }

    @Test
    void retardDesPans() {
        ArmurePose.Retard r = new ArmurePose.Retard();
        int n = ArmureForme.Pan.NOMBRE * ArmurePose.PAN;
        float[] p = new float[n];
        r.passer(p, 1_000_000_000L);
        p[ArmurePose.HAUT] = 0.8f;
        r.passer(p, 1_016_000_000L);
        assertEquals(0.8f, p[ArmurePose.HAUT], 1e-6, "la cuisse pousse : le pan ne la laisse jamais passer");
        p[ArmurePose.HAUT] = 0;
        r.passer(p, 1_032_000_000L);
        assertTrue(p[ArmurePose.HAUT] > 0.5f && p[ArmurePose.HAUT] < 0.8f, "relâché, il retombe en douceur");
        p[ArmurePose.HAUT] = 0;
        r.passer(p, 9_000_000_000L);
        assertEquals(0, p[ArmurePose.HAUT], 1e-6, "après une absence, pas de rattrapage");
    }

    @Test
    void reductionDesTextures() {
        int vide = 0x00FFFFFF, rouge = 0xFF0000FF;
        assertEquals(rouge, TexturesModele.moitie(new int[]{rouge, rouge, vide, vide}, 2, 2)[0], "deux points sur quatre : plein, sans blanchir");
        assertEquals(0, TexturesModele.moitie(new int[]{rouge, vide, vide, vide}, 2, 2)[0] >>> 24, "un sur quatre : vide");
    }
}
