package com.reborn.shinobiabilities.mobility;

import com.reborn.shinobiabilities.mobility.MurRegles.Action;
import com.reborn.shinobiabilities.mobility.MurRegles.AllureMur;
import com.reborn.shinobiabilities.mobility.MurRegles.Arete;
import com.reborn.shinobiabilities.mobility.MurRegles.BudgetVitesse;
import com.reborn.shinobiabilities.mobility.MurRegles.Cadence;
import com.reborn.shinobiabilities.mobility.MurRegles.CompteurRefus;
import com.reborn.shinobiabilities.mobility.MurRegles.Compteurs;
import com.reborn.shinobiabilities.mobility.MurRegles.Demande;
import com.reborn.shinobiabilities.mobility.MurRegles.Face;
import com.reborn.shinobiabilities.mobility.MurRegles.Jugement;
import com.reborn.shinobiabilities.mobility.MurRegles.LecteurBlocs;
import com.reborn.shinobiabilities.mobility.MurRegles.Permis;
import com.reborn.shinobiabilities.mobility.MurRegles.Raison;
import com.reborn.shinobiabilities.mobility.MurRegles.Reglages;
import com.reborn.shinobiabilities.mobility.MurRegles.Tenue;
import com.reborn.shinobiabilities.mobility.MurRegles.Virage;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Règles pures de la marche sur les murs (lot 5, étapes C0, C1a et C1b). Les messages et la géométrie des coins
 * sont le contrat avec le mod ({@code reborn-hud}, {@code mur/}) : si une chaîne ou une formule de ce fichier bouge,
 * le mod doit bouger avec.
 */
class MurReglesTest {

    private static final List<double[]> CUBE = List.of(new double[] {0, 0, 0, 1, 1, 1});
    private static final List<double[]> DALLE_BASSE = List.of(new double[] {0, 0, 0, 1, 0.5, 1});
    private static final List<double[]> DALLE_HAUTE = List.of(new double[] {0, 0.5, 0, 1, 1, 1});
    /** Escalier dont le dos (la partie haute) est du côté des x qui baissent. */
    private static final List<double[]> ESCALIER_DOS_OUEST = List.of(
            new double[] {0, 0, 0, 1, 0.5, 1}, new double[] {0, 0.5, 0, 0.5, 1, 1});
    /** Escalier dont le dos est à l'est : sa face est est pleine, ses flancs nord et sud ne le sont pas. */
    private static final List<double[]> ESCALIER_DOS_EST = List.of(
            new double[] {0, 0, 0, 1, 0.5, 1}, new double[] {0.5, 0.5, 0, 1, 1, 1});
    private static final List<double[]> BARRIERE = List.of(new double[] {0.375, 0, 0.375, 0.625, 1.5, 0.625});
    /** Tolérance des comparaisons de coordonnées. */
    private static final double D = 1.0e-9;

    /** Un monde de quelques blocs, clé {@code x,y,z}. */
    private static final class Monde implements LecteurBlocs {
        private final Map<String, List<double[]>> blocs = new HashMap<>();
        int lectures;

        Monde bloc(int x, int y, int z, List<double[]> boites) {
            blocs.put(x + "," + y + "," + z, boites);
            return this;
        }

        @Override
        public Collection<double[]> boites(int x, int y, int z) {
            lectures++;
            return blocs.get(x + "," + y + "," + z);
        }
    }

    private static String texte(byte[] octets) { return new String(octets, StandardCharsets.UTF_8); }

    /* ---------------------------------------------------------------- décors et repères des coins */

    private static int sol(double v) { return (int) Math.floor(v); }

    /** Une pile de blocs pleins en {@code (x, z)}, du rang {@code y0} au rang {@code y1} compris. */
    private static Monde pile(Monde m, int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) m.bloc(x, y, z, CUBE);
        return m;
    }

    /** Un mur dont la face est regarde l'est : blocs {@code x}, de {@code z0} à {@code z1} compris, rangs 63 à 66. */
    private static Monde murEst(int x, int z0, int z1) {
        Monde m = new Monde();
        for (int z = z0; z <= z1; z++) pile(m, x, z, 63, 66);
        return m;
    }

    /** La coordonnée de la face {@code f} du bloc {@code (bx, bz)}, sur l'axe de sa normale. */
    private static double surface(int bx, int bz, Face f) {
        return f.nx != 0 ? (f.nx > 0 ? bx + 1 : bx) : (f.nz > 0 ? bz + 1 : bz);
    }

    /** L'arête verticale commune aux faces {@code a} et {@code d} du bloc {@code (bx, bz)} : {@code {x, z}}. */
    private static double[] arete(int bx, int bz, Face a, Face d) {
        return a.nx != 0
                ? new double[] {surface(bx, bz, a), surface(bx, bz, d)}
                : new double[] {surface(bx, bz, d), surface(bx, bz, a)};
    }

    /** Le point {@code origine + u × normale de f + v × normale de g}. */
    private static double[] point(double[] origine, Face f, double u, Face g, double v) {
        return new double[] {origine[0] + u * f.nx + v * g.nx, origine[1] + u * f.nz + v * g.nz};
    }

    /** La composante de {@code p − origine} le long de la normale de {@code f}. */
    private static double leLong(double[] p, double[] origine, Face f) {
        return (p[0] - origine[0]) * f.nx + (p[1] - origine[1]) * f.nz;
    }

    /**
     * Un angle rentrant au point {@code (cx, cz)}, rangs {@code y − 1} à {@code y + 1} : le mur de face {@code a},
     * long de sept blocs (deux derrière le coin, cinq devant), et en travers de la marche le mur de face {@code b},
     * long de cinq blocs et épais de deux. Les deux faces se rejoignent en creux au coin.
     */
    private static Monde angleRentrant(int cx, int cz, Face a, Face b, int y) {
        Monde m = new Monde();
        for (int k = -2; k < 5; k++) {
            pile(m, sol(cx - 0.5 * a.nx + (k + 0.5) * b.nx), sol(cz - 0.5 * a.nz + (k + 0.5) * b.nz), y - 1, y + 1);
        }
        for (int k = 0; k < 5; k++) {
            for (double fond : new double[] {0.5, 1.5}) {
                pile(m, sol(cx - fond * b.nx + (k + 0.5) * a.nx), sol(cz - fond * b.nz + (k + 0.5) * a.nz), y - 1, y + 1);
            }
        }
        return m;
    }

    /* ================================================================ protocole */

    @Test
    void messagesDuServeurAuFormatDuCahier() {
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true}", texte(MurRegles.permis(true)));
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":false}", texte(MurRegles.permis(false)));
        assertEquals("{\"v\":1,\"t\":\"etat\",\"e\":4182,\"f\":\"E\"}", texte(MurRegles.etat(4182, Face.E)));
        assertEquals("{\"v\":1,\"t\":\"etat\",\"e\":4182,\"f\":\"-\"}", texte(MurRegles.etat(4182, null)));
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"Pas de mur plein derrière toi.\"}",
                texte(MurRegles.refus("Pas de mur plein derrière toi.")));
        // un texte libre ne casse jamais le JSON
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"a \\\"b\\\"\\n\"}", texte(MurRegles.refus("a \"b\"\n")));
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"\"}", texte(MurRegles.refus(null)));
    }

    @Test
    void etatEtRefusPortentLeNumeroDeLaDemande() {
        // l'exemplaire du joueur : le numéro de sa demande, à la fin
        assertEquals("{\"v\":1,\"t\":\"etat\",\"e\":4182,\"f\":\"N\",\"n\":13}", texte(MurRegles.etat(4182, Face.N, 13)));
        assertEquals("{\"v\":1,\"t\":\"etat\",\"e\":4182,\"f\":\"N\",\"n\":0}", texte(MurRegles.etat(4182, Face.N, 0)));
        // l'exemplaire des voisins, et le serveur qui parle de lui-même : pas de champ n du tout
        assertEquals(texte(MurRegles.etat(4182, Face.N)), texte(MurRegles.etat(4182, Face.N, null)));
        assertFalse(texte(MurRegles.etat(4182, null, null)).contains("\"n\""));
        // un refus nomme l'action refusée, avec le mot du protocole
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"Pas de mur plein derrière cet angle.\",\"a\":\"face\",\"n\":13}",
                texte(MurRegles.refus("Pas de mur plein derrière cet angle.", Action.FACE, 13)));
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"Tu es au KO.\",\"a\":\"accroche\",\"n\":12}",
                texte(MurRegles.refus("Tu es au KO.", Action.ACCROCHE, 12)));
        // une demande sans numéro : le refus n'en invente pas
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"x\",\"a\":\"face\"}", texte(MurRegles.refus("x", Action.FACE, null)));
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"x\",\"n\":4}", texte(MurRegles.refus("x", null, 4)));
        assertEquals(texte(MurRegles.refus("x")), texte(MurRegles.refus("x", null, null)));
        // les mots des actions sont ceux que le mod envoie
        assertEquals("accroche", Action.ACCROCHE.code);
        assertEquals("face", Action.FACE.code);
        assertEquals("lache", Action.LACHE.code);
        assertEquals("bond", Action.BOND.code);
        for (Action a : Action.values()) {
            // un bond porte sa direction ; les autres, une face (sauf le lache)
            String f = a == Action.LACHE ? "" : a == Action.BOND ? ",\"d\":[0,1,0]" : ",\"f\":\"E\"";
            assertEquals(a, MurRegles.lire("{\"v\":1,\"a\":\"" + a.code + "\"" + f + "}").action());
        }
    }

    @Test
    void demandesDuModLues() {
        assertEquals(new Demande(Action.ACCROCHE, Face.E, 0, null), MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"E\"}"));
        assertEquals(new Demande(Action.FACE, Face.N, 0, null), MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\"}"));
        assertEquals(new Demande(Action.LACHE, null, 3, null), MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":3}"));
        // l'ordre des champs est libre, les champs inconnus sont ignorés
        assertEquals(new Demande(Action.ACCROCHE, Face.W, 0, null),
                MurRegles.lire("{\"f\":\"W\",\"x\":[1,2],\"a\":\"accroche\",\"v\":1,\"pos\":{\"y\":64}}"));
        assertEquals(new Demande(Action.LACHE, null, 0, null), MurRegles.lire("{\"v\":1,\"a\":\"lache\"}"));
        assertEquals(new Demande(Action.ACCROCHE, Face.S, 0, null),
                MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"S\"}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void numeroDeDemandeLu() {
        assertEquals(new Demande(Action.ACCROCHE, Face.E, 0, 12), MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"E\",\"n\":12}"));
        assertEquals(new Demande(Action.FACE, Face.N, 0, 13), MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\",\"n\":13}"));
        assertEquals(new Demande(Action.LACHE, null, 3, 14), MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":3,\"n\":14}"));
        assertEquals(0, MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\",\"n\":0}").n());
        assertEquals(-3, MurRegles.lire("{\"n\":-3,\"v\":1,\"a\":\"face\",\"f\":\"N\"}").n());
        assertEquals(Integer.MAX_VALUE, MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\",\"n\":2147483647}").n());
        // un numéro qui n'est pas un entier ne fait pas jeter la demande : elle est lue sans numéro
        for (String n : List.of("\"12\"", "1.5", "1e30", "3000000000", "null", "[12]", "true")) {
            Demande d = MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\",\"n\":" + n + "}");
            assertEquals(new Demande(Action.FACE, Face.N, 0, null), d, "n = " + n);
        }
        // le numéro lu est recopié tel quel dans la réponse
        Demande d = MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"S\",\"n\":77}");
        assertEquals("{\"v\":1,\"t\":\"etat\",\"e\":5,\"f\":\"S\",\"n\":77}", texte(MurRegles.etat(5, d.face(), d.n())));
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"non\",\"a\":\"face\",\"n\":77}", texte(MurRegles.refus("non", d.action(), d.n())));
    }

    @Test
    void demandesInvalidesJetees() {
        assertNull(MurRegles.lire((String) null));
        assertNull(MurRegles.lire(""));
        assertNull(MurRegles.lire("accroche"));
        assertNull(MurRegles.lire("[1]"));
        assertNull(MurRegles.lire("{\"v\":1"), "JSON coupé");
        assertNull(MurRegles.lire("{\"a\":\"accroche\",\"f\":\"E\"}"), "sans version");
        assertNull(MurRegles.lire("{\"v\":2,\"a\":\"accroche\",\"f\":\"E\"}"), "autre version");
        assertNull(MurRegles.lire("{\"v\":\"1\",\"a\":\"accroche\",\"f\":\"E\"}"), "version en texte");
        assertNull(MurRegles.lire("{\"v\":1,\"f\":\"E\"}"), "sans action");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"vole\",\"f\":\"E\"}"), "action inconnue");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"accroche\"}"), "accroche sans face");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"-\"}"), "« - » n'est pas une face à demander");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"e\"}"), "face en minuscule");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"NE\"}"), "diagonale");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":3}"), "face en nombre");
        // un message du serveur renvoyé par un client n'est pas une demande
        assertNull(MurRegles.lire("{\"v\":1,\"t\":\"etat\",\"e\":4182,\"f\":\"E\"}"));
        assertNull(MurRegles.lire(new byte[0]));
        assertNull(MurRegles.lire((byte[]) null));
        byte[] long1 = ("{\"v\":1,\"a\":\"lache\",\"x\":\"" + "a".repeat(MurRegles.TAILLE_MAX) + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        assertNull(MurRegles.lire(long1), "message trop long");
    }

    @Test
    void correctionsDuModBornees() {
        assertEquals(0, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":-4}").corrections());
        assertEquals(MurRegles.CORRECTIONS_MAX, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":2000000000}").corrections());
        assertEquals(0, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":\"beaucoup\"}").corrections());
        assertEquals(0, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":1.5}").corrections());
        assertEquals(0, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":1e30}").corrections());
        assertEquals(12, MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":12}").corrections());
    }

    /* ================================================================ faces */

    @Test
    void facesEtNormales() {
        assertEquals(Face.N, Face.de("N"));
        assertEquals(Face.S, Face.de("S"));
        assertEquals(Face.E, Face.de("E"));
        assertEquals(Face.W, Face.de("W"));
        assertNull(Face.de(null));
        assertNull(Face.de(""));
        assertNull(Face.de("-"));
        // Minecraft : est = +x, sud = +z ; la normale va du mur vers l'air
        assertArrayEquals(new int[] {1, 0}, new int[] {Face.E.nx, Face.E.nz});
        assertArrayEquals(new int[] {-1, 0}, new int[] {Face.W.nx, Face.W.nz});
        assertArrayEquals(new int[] {0, 1}, new int[] {Face.S.nx, Face.S.nz});
        assertArrayEquals(new int[] {0, -1}, new int[] {Face.N.nx, Face.N.nz});
        for (Face f : Face.values()) assertEquals(1, Math.abs(f.nx) + Math.abs(f.nz), "normale cardinale : " + f);
    }

    @Test
    void facesVoisines() {
        assertEquals(List.of(Face.E, Face.W), Face.N.voisines());
        assertEquals(List.of(Face.E, Face.W), Face.S.voisines());
        assertEquals(List.of(Face.N, Face.S), Face.E.voisines());
        assertEquals(List.of(Face.N, Face.S), Face.W.voisines());
        for (Face a : Face.values()) {
            assertFalse(a.voisine(a), a + " n'est pas sa propre voisine");
            assertFalse(a.voisine(null));
            int voisines = 0;
            for (Face b : Face.values()) {
                assertEquals(a.voisines().contains(b), a.voisine(b), a + " et " + b);
                assertEquals(a.voisine(b), b.voisine(a), "symétrique : " + a + " et " + b);
                // voisine = normale perpendiculaire ; la face opposée (normale inverse) ne l'est pas
                assertEquals(a.nx * b.nx + a.nz * b.nz == 0, a.voisine(b), a + " et " + b);
                if (a.voisine(b)) voisines++;
            }
            assertEquals(2, voisines, "deux voisines pour " + a);
        }
        assertFalse(Face.N.voisine(Face.S));
        assertFalse(Face.E.voisine(Face.W));
    }

    /* ================================================================ contrôle de paroi */

    @Test
    void faceEstLeMurEstALOuest() {
        // mur plein en x = 4 (sa face est tournée vers l'est, en x = 5) ; le joueur est à l'est du mur
        Monde m = new Monde().bloc(4, 64, 0, CUBE);
        assertTrue(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE), "debout contre le mur");
        assertTrue(MurRegles.murDerriere(m, 5.9, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "couché, P à 0,9");
        // le même mur n'est derrière personne pour les trois autres faces
        assertFalse(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.W, MurRegles.PORTEE_MARCHE));
        assertFalse(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.N, MurRegles.PORTEE_MARCHE));
        assertFalse(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.S, MurRegles.PORTEE_MARCHE));
    }

    @Test
    void lesQuatreFaces() {
        // un pilier plein en (0, 64, 0) : on s'y tient à 0,9 de chaque côté
        Monde m = new Monde().bloc(0, 64, 0, CUBE);
        assertTrue(MurRegles.murDerriere(m, 1.9, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE));
        assertTrue(MurRegles.murDerriere(m, -0.9, 64.3, 0.5, Face.W, MurRegles.PORTEE_MARCHE));
        assertTrue(MurRegles.murDerriere(m, 0.5, 64.3, 1.9, Face.S, MurRegles.PORTEE_MARCHE));
        assertTrue(MurRegles.murDerriere(m, 0.5, 64.3, -0.9, Face.N, MurRegles.PORTEE_MARCHE));
        // du mauvais côté du pilier (le mur serait devant), rien
        assertFalse(MurRegles.murDerriere(m, -0.9, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE));
        assertFalse(MurRegles.murDerriere(m, 0.5, 64.3, 1.9, Face.N, MurRegles.PORTEE_MARCHE));
    }

    @Test
    void porteesDeLAccrocheEtDeLaMarche() {
        Monde m = new Monde().bloc(4, 64, 0, CUBE);
        // la face du mur est en x = 5
        assertTrue(MurRegles.murDerriere(m, 6.3, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE), "1,3 : dernier pas permis");
        assertFalse(MurRegles.murDerriere(m, 6.35, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE), "1,35 : trop loin");
        assertTrue(MurRegles.murDerriere(m, 6.35, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "1,35 en marche");
        assertTrue(MurRegles.murDerriere(m, 6.5, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "1,5 : dernier pas permis");
        assertFalse(MurRegles.murDerriere(m, 6.55, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "1,55 : le serveur lâche");
        // collé à la face (0) : toujours derrière
        assertTrue(MurRegles.murDerriere(m, 5.0, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE));
        // même chose du côté des coordonnées qui montent (face ouest d'un mur en x = 4 : elle est en x = 4)
        assertTrue(MurRegles.murDerriere(m, 2.7, 64.3, 0.5, Face.W, MurRegles.PORTEE_ACCROCHE));
        assertFalse(MurRegles.murDerriere(m, 2.65, 64.3, 0.5, Face.W, MurRegles.PORTEE_ACCROCHE));
        assertTrue(MurRegles.murDerriere(m, 2.5, 64.3, 0.5, Face.W, MurRegles.PORTEE_MARCHE));
        assertFalse(MurRegles.murDerriere(m, 2.45, 64.3, 0.5, Face.W, MurRegles.PORTEE_MARCHE));
    }

    @Test
    void coordonneesNegatives() {
        Monde m = new Monde().bloc(-12, 70, -31, CUBE);
        // face est du bloc x = -12 : elle est en x = -11
        assertTrue(MurRegles.murDerriere(m, -10.1, 70.3, -30.4, Face.E, MurRegles.PORTEE_MARCHE));
        // face sud du bloc z = -31 : elle est en z = -30
        assertTrue(MurRegles.murDerriere(m, -11.5, 70.3, -29.1, Face.S, MurRegles.PORTEE_MARCHE));
        // face nord du bloc z = -31 : elle est en z = -31
        assertTrue(MurRegles.murDerriere(m, -11.5, 70.3, -31.9, Face.N, MurRegles.PORTEE_MARCHE));
        assertFalse(MurRegles.murDerriere(m, -11.5, 70.3, -33.0, Face.N, MurRegles.PORTEE_MARCHE));
    }

    @Test
    void laHauteurEtLaColonneLuesSontCellesDuPoint() {
        Monde m = new Monde().bloc(4, 64, 0, CUBE);
        assertFalse(MurRegles.murDerriere(m, 5.9, 65.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "un rang plus haut : pas de mur");
        assertFalse(MurRegles.murDerriere(m, 5.9, 63.9, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "un rang plus bas");
        assertFalse(MurRegles.murDerriere(m, 5.9, 64.3, 1.2, Face.E, MurRegles.PORTEE_MARCHE), "une colonne à côté : bord du mur");
        // accroche d'un joueur debout en y = 64 : pieds (cube) puis torse
        Monde haut = new Monde().bloc(4, 65, 0, CUBE);
        assertFalse(MurRegles.murDerriere(haut, 5.3, 64 + MurRegles.HAUTEUR_CUBE, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE));
        assertFalse(MurRegles.murDerriere(haut, 5.3, 64 + MurRegles.HAUTEUR_TORSE, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE),
                "torse d'un joueur posé sur un bloc entier : même rang que ses pieds");
        assertTrue(MurRegles.murDerriere(haut, 5.3, 64.5 + MurRegles.HAUTEUR_TORSE, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE),
                "posé sur une dalle, son torse est au rang du dessus");
    }

    @Test
    void auPlusDeuxBlocsLusParControle() {
        Monde vide = new Monde();
        assertFalse(MurRegles.murDerriere(vide, 5.9, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE));
        assertTrue(vide.lectures <= 2, "lectures : " + vide.lectures);
        List<int[]> cols = MurRegles.blocsDerriere(5.9, 0.5, Face.E, MurRegles.PORTEE_MARCHE);
        assertEquals(1, cols.size(), "à 0,9 d'une face, la suivante est à 1,9 : hors de portée");
        assertArrayEquals(new int[] {4, 0}, cols.get(0));
        // debout contre un mur : deux colonnes à portée, la plus proche d'abord
        cols = MurRegles.blocsDerriere(5.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE);
        assertEquals(2, cols.size());
        assertArrayEquals(new int[] {4, 0}, cols.get(0));
        assertArrayEquals(new int[] {3, 0}, cols.get(1));
        // face nord : le mur est du côté des z qui montent
        cols = MurRegles.blocsDerriere(0.5, 2.7, Face.N, MurRegles.PORTEE_ACCROCHE);
        assertEquals(2, cols.size());
        assertArrayEquals(new int[] {0, 3}, cols.get(0));
        assertArrayEquals(new int[] {0, 4}, cols.get(1));
    }

    @Test
    void unBlocNonPleinNEstPasUnMur() {
        for (List<double[]> forme : List.of(DALLE_BASSE, DALLE_HAUTE, BARRIERE, List.<double[]>of())) {
            Monde m = new Monde().bloc(4, 64, 0, forme);
            assertFalse(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE));
        }
        // un bloc non plein devant un mur plein : c'est le mur plein, plus loin, qui compte s'il est à portée
        Monde m = new Monde().bloc(4, 64, 0, BARRIERE).bloc(3, 64, 0, CUBE);
        assertTrue(MurRegles.murDerriere(m, 5.3, 64.3, 0.5, Face.E, MurRegles.PORTEE_ACCROCHE));
        assertFalse(MurRegles.murDerriere(m, 5.9, 64.3, 0.5, Face.E, MurRegles.PORTEE_MARCHE), "1,9 : hors de portée");
    }

    @Test
    void facePleine() {
        for (Face f : Face.values()) {
            assertTrue(MurRegles.facePleine(CUBE, f), "cube plein, face " + f);
            assertFalse(MurRegles.facePleine(DALLE_BASSE, f), "dalle, face " + f);
            assertFalse(MurRegles.facePleine(BARRIERE, f), "barrière, face " + f);
            assertFalse(MurRegles.facePleine(List.of(), f));
            assertFalse(MurRegles.facePleine(null, f));
        }
        // deux dalles empilées font une face pleine
        List<double[]> deuxDalles = List.of(DALLE_BASSE.get(0), DALLE_HAUTE.get(0));
        for (Face f : Face.values()) assertTrue(MurRegles.facePleine(deuxDalles, f), "deux dalles, face " + f);
        // escalier : seul son dos est plein
        assertTrue(MurRegles.facePleine(ESCALIER_DOS_OUEST, Face.W), "dos de l'escalier");
        assertFalse(MurRegles.facePleine(ESCALIER_DOS_OUEST, Face.E), "devant de l'escalier : la moitié basse seulement");
        assertFalse(MurRegles.facePleine(ESCALIER_DOS_OUEST, Face.N), "flanc de l'escalier");
        assertFalse(MurRegles.facePleine(ESCALIER_DOS_OUEST, Face.S), "flanc de l'escalier");
        // un bloc en retrait de la face (15/16) ne la touche pas
        List<double[]> retrait = List.of(new double[] {0, 0, 0, 0.9375, 1, 1});
        assertFalse(MurRegles.facePleine(retrait, Face.E));
        assertTrue(MurRegles.facePleine(retrait, Face.W));
        // une fente d'un seizième suffit à ne plus être pleine
        List<double[]> fente = List.of(new double[] {0, 0, 0, 1, 1, 0.5}, new double[] {0, 0, 0.5625, 1, 1, 1});
        assertFalse(MurRegles.facePleine(fente, Face.E));
        // une boîte mal formée est ignorée
        assertFalse(MurRegles.facePleine(List.of(new double[] {0, 0, 0}), Face.E));
    }

    @Test
    void murDeMarcheCubePuisTorsePendantLaBascule() {
        // P en y = 64,3 : le cube se lit au rang 64 (64,6), le torse au rang 65 (65,2)
        Monde bas = new Monde().bloc(4, 64, 0, CUBE);
        assertTrue(MurRegles.murDeMarche(bas, 5.9, 64.3, 0.5, Face.E, false));
        assertTrue(MurRegles.murDeMarche(bas, 5.9, 64.3, 0.5, Face.E, true));
        Monde haut = new Monde().bloc(4, 65, 0, CUBE);
        assertFalse(MurRegles.murDeMarche(haut, 5.9, 64.3, 0.5, Face.E, false), "bascule finie : le cube seul");
        assertTrue(MurRegles.murDeMarche(haut, 5.9, 64.3, 0.5, Face.E, true), "pendant la bascule : le torse aussi");
        // portée de la marche, pas celle de l'accroche
        assertTrue(MurRegles.murDeMarche(bas, 6.5, 64.3, 0.5, Face.E, false));
        assertFalse(MurRegles.murDeMarche(bas, 6.55, 64.3, 0.5, Face.E, true));
    }

    /* ================================================================ coin sortant : l'arête */

    @Test
    void areteDUnBlocSeulPourLesHuitCoins() {
        for (int[] bloc : new int[][] {{0, 0}, {-7, -3}, {12, -40}}) {
            int bx = bloc[0], bz = bloc[1];
            Monde m = pile(new Monde(), bx, bz, 69, 72);
            for (Face a : Face.values()) {
                for (Face d : a.voisines()) {
                    String ou = "bloc " + bx + "," + bz + ", face " + a + ", marche vers " + d;
                    double[] ar = arete(bx, bz, a, d);
                    Arete attendue = new Arete(ar[0], ar[1], bx, bz);
                    // au départ du virage (bord meneur du cube à l'arête), puis à l'autre bout de la face du bloc
                    for (double recul : new double[] {0.3, 0.65, 0.99}) {
                        double[] p = point(ar, a, 0.9, d, -recul);
                        assertEquals(attendue, MurRegles.areteSortante(m, p[0], 70.5, p[1], a, d), ou + ", recul " + recul);
                    }
                    // plus loin de la paroi (1,5 : la portée de la marche), toujours trouvée ; au-delà, plus de mur
                    double[] loin = point(ar, a, 1.5, d, -0.3);
                    assertEquals(attendue, MurRegles.areteSortante(m, loin[0], 70.5, loin[1], a, d), ou);
                    double[] tropLoin = point(ar, a, 1.55, d, -0.3);
                    assertNull(MurRegles.areteSortante(m, tropLoin[0], 70.5, tropLoin[1], a, d), ou);
                    // un rang au-dessus du bloc : rien
                    double[] p = point(ar, a, 0.9, d, -0.3);
                    assertNull(MurRegles.areteSortante(m, p[0], 73.2, p[1], a, d), ou);
                }
            }
        }
    }

    @Test
    void areteAuBoutDUnMurLong() {
        // mur en x = 4, de z = 0 à z = 9 : sa face est est en x = 5, ses arêtes en z = 0 et z = 10
        Monde m = murEst(4, 0, 9);
        Arete sud = new Arete(5, 10, 4, 9), nord = new Arete(5, 0, 4, 0);
        assertEquals(sud, MurRegles.areteSortante(m, 5.9, 64.3, 9.7, Face.E, Face.S), "au bord");
        assertEquals(sud, MurRegles.areteSortante(m, 5.9, 64.3, 9.42, Face.E, Face.S), "un tick de course avant le bord");
        assertEquals(sud, MurRegles.areteSortante(m, 5.9, 64.3, 8.5, Face.E, Face.S), "1,5 : dernière portée");
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 8.45, Face.E, Face.S), "1,55 : le mur continue trop loin");
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 5.5, Face.E, Face.S), "en plein mur");
        assertEquals(nord, MurRegles.areteSortante(m, 5.9, 64.3, 0.3, Face.E, Face.N), "au bord nord");
        assertEquals(nord, MurRegles.areteSortante(m, 5.9, 64.3, 1.5, Face.E, Face.N));
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 1.55, Face.E, Face.N));
        // le sens de marche doit être une face voisine : ni la face elle-même, ni l'opposée, ni rien
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 9.7, Face.E, Face.E));
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 9.7, Face.E, Face.W));
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 9.7, Face.E, null));
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 9.7, null, Face.S));
        // pas de mur derrière le point : de l'autre côté du mur, ou passé le bord
        assertNull(MurRegles.areteSortante(m, 3.1, 64.3, 9.7, Face.E, Face.S));
        assertNull(MurRegles.areteSortante(m, 5.9, 64.3, 10.2, Face.E, Face.S));
        assertNull(MurRegles.areteSortante(new Monde(), 5.9, 64.3, 9.7, Face.E, Face.S));
    }

    @Test
    void areteLaOuLaFacePleineSArrete() {
        // le mur continue par un bloc qui n'a pas sa face est pleine : l'arête est là
        for (List<double[]> forme : List.of(DALLE_BASSE, BARRIERE, ESCALIER_DOS_OUEST)) {
            Monde m = murEst(4, 0, 3);
            m.bloc(4, 64, 4, forme);
            assertEquals(new Arete(5, 4, 4, 3), MurRegles.areteSortante(m, 5.9, 64.3, 3.7, Face.E, Face.S));
        }
        // il continue par un bloc à face pleine (deux dalles, dos d'escalier) : pas d'arête à cet endroit
        Monde dalles = murEst(4, 0, 3);
        dalles.bloc(4, 64, 4, List.of(DALLE_BASSE.get(0), DALLE_HAUTE.get(0))).bloc(4, 64, 5, ESCALIER_DOS_EST);
        assertEquals(new Arete(5, 6, 4, 5), MurRegles.areteSortante(dalles, 5.9, 64.3, 4.7, Face.E, Face.S));
        // un mur en retrait d'un bloc n'est pas à la même profondeur : l'arête est au décrochement
        Monde retrait = murEst(4, 0, 3);
        for (int z = 4; z <= 8; z++) pile(retrait, 3, z, 63, 66);
        assertEquals(new Arete(5, 4, 4, 3), MurRegles.areteSortante(retrait, 5.9, 64.3, 3.7, Face.E, Face.S));
    }

    @Test
    void auPlusQuatreBlocsLusPourUneArete() {
        Monde m = murEst(4, 0, 9);
        MurRegles.areteSortante(m, 5.9, 64.3, 5.5, Face.E, Face.S);
        assertTrue(m.lectures <= 4, "en plein mur : " + m.lectures);
        m.lectures = 0;
        MurRegles.areteSortante(m, 5.9, 64.3, 9.7, Face.E, Face.S);
        assertTrue(m.lectures <= 4, "au bord : " + m.lectures);
        // un coin entier : l'arête et la face du bloc d'angle, aux deux hauteurs au plus
        m.lectures = 0;
        MurRegles.coinSortant(m, 5.9, 64.3, 9.7, Face.E, Face.S);
        assertTrue(m.lectures <= 10, "coin valable : " + m.lectures);
        m.lectures = 0;
        MurRegles.coinSortant(m, 5.9, 64.3, 5.5, Face.E, Face.S);
        assertTrue(m.lectures <= 10, "pas de coin : " + m.lectures);
    }

    /* ================================================================ coin sortant : départ et arrivée */

    @Test
    void departEtArriveeDuCoinSortant() {
        for (int[] bloc : new int[][] {{0, 0}, {-7, -3}}) {
            int bx = bloc[0], bz = bloc[1];
            for (Face a : Face.values()) {
                for (Face d : a.voisines()) {
                    String ou = "bloc " + bx + "," + bz + ", de " + a + " vers " + d;
                    double[] ar = arete(bx, bz, a, d);
                    Arete arete = new Arete(ar[0], ar[1], bx, bz);
                    double[] dep = MurRegles.departSortant(arete, a, d), arr = MurRegles.arriveeSortant(arete, a, d);
                    // cahier §2 : de « arête − 0,3 d + 0,9 nA » vers « arête + 0,9 d − 0,3 nA »
                    assertArrayEquals(point(ar, a, 0.9, d, -0.3), dep, D, ou);
                    assertArrayEquals(point(ar, a, -0.3, d, 0.9), arr, D, ou);
                    // départ : P à 0,9 de la face A, le bord meneur du cube (0,3 devant P) à l'arête
                    assertEquals(MurRegles.DISTANCE_PAROI, leLong(dep, ar, a), D, ou);
                    assertEquals(0, leLong(dep, ar, d) + MurRegles.DEMI_CUBE, D, ou);
                    // arrivée : P à 0,9 de la face B (normale d), le bord arrière du cube à l'arête
                    assertEquals(MurRegles.DISTANCE_PAROI, leLong(arr, ar, d), D, ou);
                    assertEquals(0, leLong(arr, ar, a) + MurRegles.DEMI_CUBE, D, ou);
                    // un quart de cercle de rayon 1,2 autour d'un centre à 0,3 dans le bloc d'angle
                    double[] centre = point(ar, a, -0.3, d, -0.3);
                    assertEquals(1.2, Math.hypot(dep[0] - centre[0], dep[1] - centre[1]), D, ou);
                    assertEquals(1.2, Math.hypot(arr[0] - centre[0], arr[1] - centre[1]), D, ou);
                    assertEquals(1.2 * Math.sqrt(2), Math.hypot(arr[0] - dep[0], arr[1] - dep[1]), D, ou);
                    assertTrue(centre[0] > bx && centre[0] < bx + 1 && centre[1] > bz && centre[1] < bz + 1, ou);
                    // depuis l'arrivée, le mur derrière le joueur est le bloc d'angle, et lui seul
                    List<int[]> derriere = MurRegles.blocsDerriere(arr[0], arr[1], d, MurRegles.PORTEE_MARCHE);
                    assertEquals(1, derriere.size(), ou);
                    assertArrayEquals(new int[] {bx, bz}, derriere.get(0), ou);
                }
            }
        }
    }

    /* ================================================================ coin sortant : validation */

    @Test
    void coinSortantDUnTroncDeUnSurUn() {
        for (int[] bloc : new int[][] {{0, 0}, {-7, -3}}) {
            int bx = bloc[0], bz = bloc[1];
            Monde m = pile(new Monde(), bx, bz, 69, 72);
            for (Face a : Face.values()) {
                for (Face b : Face.values()) {
                    // depuis le milieu de la face A du tronc, à 0,9 : les deux arêtes sont à 0,5
                    double px = bx + 0.5 + 1.4 * a.nx, pz = bz + 0.5 + 1.4 * a.nz;
                    String ou = "tronc " + bx + "," + bz + ", de " + a + " vers " + b;
                    assertEquals(a.voisine(b), MurRegles.coinSortantValide(m, px, 70.2, pz, a, b), ou);
                    Arete arete = MurRegles.coinSortant(m, px, 70.2, pz, a, b);
                    if (!a.voisine(b)) {
                        assertNull(arete, ou);
                        continue;
                    }
                    double[] ar = arete(bx, bz, a, b);
                    assertEquals(new Arete(ar[0], ar[1], bx, bz), arete, ou);
                }
            }
            assertFalse(MurRegles.coinSortantValide(m, bx + 1.9, 70.2, bz + 0.5, null, Face.S));
            assertFalse(MurRegles.coinSortantValide(m, bx + 1.9, 70.2, bz + 0.5, Face.E, null));
            // un rang au-dessus du tronc (P en 73,0 : cube et torse au rang 73) : plus rien
            assertFalse(MurRegles.coinSortantValide(m, bx + 1.9, 73.0, bz + 0.5, Face.E, Face.S));
        }
    }

    @Test
    void coinSortantDUnMurDUnBlocDEpaisseur() {
        // mur d'un bloc d'épaisseur, en x = 10, de z = 0 à z = 5 ; son bout sud est une face d'un seul bloc de large
        Monde m = new Monde();
        for (int z = 0; z <= 5; z++) pile(m, 10, z, 63, 66);
        // de la face est vers le bout sud
        Arete est = MurRegles.coinSortant(m, 11.9, 64.0, 5.7, Face.E, Face.S);
        assertEquals(new Arete(11, 6, 10, 5), est);
        double[] p = MurRegles.arriveeSortant(est, Face.E, Face.S);
        assertArrayEquals(new double[] {10.7, 6.9}, p, D);
        assertTrue(MurRegles.murDeMarche(m, p[0], 64.0, p[1], Face.S, false), "au bout du mur, sur sa face sud");
        // du bout sud vers la face ouest, sans même avancer : l'arête suivante est à 0,7
        Arete ouest = MurRegles.coinSortant(m, p[0], 64.0, p[1], Face.S, Face.W);
        assertEquals(new Arete(10, 6, 10, 5), ouest);
        double[] q = MurRegles.arriveeSortant(ouest, Face.S, Face.W);
        assertArrayEquals(new double[] {9.1, 5.7}, q, D);
        assertTrue(MurRegles.murDeMarche(m, q[0], 64.0, q[1], Face.W, false), "passé de l'autre côté du mur");
        // ou demi-tour : du bout sud on revient sur la face est
        assertEquals(new Arete(11, 6, 10, 5), MurRegles.coinSortant(m, p[0], 64.0, p[1], Face.S, Face.E));
        // sur la face ouest, le mur continue vers le nord : pas de coin ; vers le sud, celui d'où l'on vient
        assertFalse(MurRegles.coinSortantValide(m, q[0], 64.0, q[1], Face.W, Face.N));
        assertEquals(new Arete(10, 6, 10, 5), MurRegles.coinSortant(m, q[0], 64.0, q[1], Face.W, Face.S));
        // jamais directement d'une face du mur à la face opposée
        assertFalse(MurRegles.coinSortantValide(m, 11.9, 64.0, 5.7, Face.E, Face.W));
    }

    @Test
    void pasDeCoinSortantSansBlocDAngle() {
        // rien derrière le joueur
        assertFalse(MurRegles.coinSortantValide(new Monde(), 5.9, 64.0, 3.7, Face.E, Face.S));
        // le mur continue : il n'y a pas d'angle à tourner
        assertFalse(MurRegles.coinSortantValide(murEst(4, 0, 9), 5.9, 64.0, 3.7, Face.E, Face.S));
        // le mur finit par un bloc dont la face est est pleine mais pas la face sud (escalier, dos à l'est) :
        // l'arête existe, le bloc d'angle n'offre pas de face où se tenir
        Monde escalier = new Monde();
        for (int z = 0; z <= 2; z++) escalier.bloc(4, 64, z, CUBE);
        escalier.bloc(4, 64, 3, ESCALIER_DOS_EST);
        assertEquals(new Arete(5, 4, 4, 3), MurRegles.areteSortante(escalier, 5.9, 64.3, 3.7, Face.E, Face.S));
        assertNull(MurRegles.coinSortant(escalier, 5.9, 64.0, 3.7, Face.E, Face.S));
        assertFalse(MurRegles.coinSortantValide(escalier, 5.9, 64.0, 3.7, Face.E, Face.S));
        // le même mur fini par un bloc plein, ou par deux dalles : le coin est valable
        Monde plein = new Monde();
        for (int z = 0; z <= 3; z++) plein.bloc(4, 64, z, CUBE);
        assertTrue(MurRegles.coinSortantValide(plein, 5.9, 64.0, 3.7, Face.E, Face.S));
        plein.bloc(4, 64, 3, List.of(DALLE_BASSE.get(0), DALLE_HAUTE.get(0)));
        assertTrue(MurRegles.coinSortantValide(plein, 5.9, 64.0, 3.7, Face.E, Face.S));
        // un angle trop loin devant (1,55) : le joueur n'y est pas encore
        assertFalse(MurRegles.coinSortantValide(plein, 5.9, 64.0, 2.45, Face.E, Face.S));
        assertTrue(MurRegles.coinSortantValide(plein, 5.9, 64.0, 2.5, Face.E, Face.S));
    }

    @Test
    void coinSortantLuAuCubePuisAuTorse() {
        // un mur d'un seul rang, le rang 65
        Monde m = new Monde();
        for (int z = 0; z <= 3; z++) m.bloc(4, 65, z, CUBE);
        // P en 65,1 : cube (65,4) et torse (66,0) ne sont pas au même rang, le cube suffit
        assertTrue(MurRegles.coinSortantValide(m, 5.9, 65.1, 3.7, Face.E, Face.S));
        // P en 64,3 : le cube est au rang 64 (rien), le torse au rang 65 (le mur)
        assertTrue(MurRegles.coinSortantValide(m, 5.9, 64.3, 3.7, Face.E, Face.S));
        // P en 64,0 : cube et torse au rang 64, rien
        assertFalse(MurRegles.coinSortantValide(m, 5.9, 64.0, 3.7, Face.E, Face.S));
        // P en 66,0 : au-dessus du mur
        assertFalse(MurRegles.coinSortantValide(m, 5.9, 66.0, 3.7, Face.E, Face.S));
    }

    /* ================================================================ changement de face */

    @Test
    void faceDejaTenueOuPasVoisine() {
        Monde m = pile(new Monde(), 0, 0, 69, 72);
        for (Face a : Face.values()) {
            double px = 0.5 + 1.4 * a.nx, pz = 0.5 + 1.4 * a.nz;
            assertEquals(new Virage(Jugement.MEME_FACE, null), MurRegles.jugerFace(m, px, 70.2, pz, a, a, false));
            for (Face b : Face.values()) {
                Jugement j = MurRegles.jugerFace(m, px, 70.2, pz, a, b, false).jugement();
                if (a == b) assertEquals(Jugement.MEME_FACE, j);
                else if (a.voisine(b)) assertEquals(Jugement.COIN_SORTANT, j, a + " vers " + b);
                else assertEquals(Jugement.PAS_VOISINE, j, "face opposée : " + a + " vers " + b);
            }
        }
        assertEquals(Jugement.PAS_VOISINE, MurRegles.jugerFace(m, 1.9, 70.2, 0.5, Face.E, null, false).jugement());
        assertEquals(Jugement.PAS_VOISINE, MurRegles.jugerFace(m, 1.9, 70.2, 0.5, null, Face.E, false).jugement());
        // accepté ou refusé, et le texte du refus
        assertTrue(Jugement.MEME_FACE.accepte());
        assertTrue(Jugement.COIN_SORTANT.accepte());
        assertTrue(Jugement.COIN_RENTRANT.accepte());
        assertFalse(Jugement.PAS_VOISINE.accepte());
        assertFalse(Jugement.PAS_DE_MUR.accepte());
        for (Jugement j : Jugement.values()) {
            assertEquals(j.accepte(), j.refus == null, j.name());
            if (j.refus == null) continue;
            assertTrue(("Dernier refus de face : " + j.refus).length() <= 64, "ligne du bilan : " + j.refus);
            assertFalse(j.refus.contains("—"), "pas de tiret cadratin : " + j.refus);
        }
    }

    @Test
    void coinRentrantPourLesHuitAngles() {
        for (int[] coin : new int[][] {{5, 0}, {-20, -9}}) {
            for (Face a : Face.values()) {
                for (Face b : a.voisines()) {
                    String ou = "coin " + coin[0] + "," + coin[1] + ", de " + a + " vers " + b;
                    Monde m = angleRentrant(coin[0], coin[1], a, b, 64);
                    double[] c = {coin[0], coin[1]};
                    // cahier §2 : de « coin + 0,9 nA + 0,3 nB » vers « coin + 0,3 nA + 0,9 nB »
                    double[] dep = point(c, a, 0.9, b, 0.3), arr = point(c, a, 0.3, b, 0.9);
                    assertEquals(new Virage(Jugement.COIN_RENTRANT, null),
                            MurRegles.jugerFace(m, dep[0], 64.2, dep[1], a, b, false), ou);
                    assertFalse(MurRegles.coinSortantValide(m, dep[0], 64.2, dep[1], a, b), ou + " : ce n'est pas un coin sortant");
                    // la demande part au premier tick de poussée, un tick de course avant le coin : acceptée aussi
                    double[] avant = point(c, a, 0.9, b, 0.58);
                    assertEquals(Jugement.COIN_RENTRANT, MurRegles.jugerFace(m, avant[0], 64.2, avant[1], a, b, false).jugement(), ou);
                    // jusqu'à 1,5 du mur B ; au-delà ce n'est plus un coin
                    double[] loin = point(c, a, 0.9, b, 1.5), tropLoin = point(c, a, 0.9, b, 1.55);
                    assertEquals(Jugement.COIN_RENTRANT, MurRegles.jugerFace(m, loin[0], 64.2, loin[1], a, b, false).jugement(), ou);
                    assertEquals(Jugement.PAS_DE_MUR, MurRegles.jugerFace(m, tropLoin[0], 64.2, tropLoin[1], a, b, false).jugement(), ou);
                    // l'autre voisine de A regarde à travers le mur B, épais de deux blocs : ni angle à tourner à
                    // portée, ni mur de cette face derrière le joueur. Refusée, et le joueur reste sur A
                    Face autre = a.voisines().get(0) == b ? a.voisines().get(1) : a.voisines().get(0);
                    assertEquals(Jugement.PAS_DE_MUR, MurRegles.jugerFace(m, dep[0], 64.2, dep[1], a, autre, false).jugement(), ou);
                    assertTrue(MurRegles.murDeMarche(m, dep[0], 64.2, dep[1], a, false), ou);
                    // le virage : quatre ticks en diagonale, la fenêtre tient à chaque tick
                    Tenue tenue = new Tenue(a);
                    tenue.tourner(b, null, 100);
                    for (int k = 0; k <= 4; k++) {
                        double[] p = point(c, a, 0.9 - 0.15 * k, b, 0.3 + 0.15 * k);
                        assertTrue(tenue.tient(m, p[0], 64.2, p[1], 100 + k, false), ou + ", tick " + k);
                    }
                    // arrivée : P à 0,9 de la nouvelle paroi, et le mur de B seul suffit une fois la fenêtre fermée
                    assertEquals(0.9, leLong(arr, c, b), D, ou);
                    assertTrue(tenue.tient(m, arr[0], 64.2, arr[1], 100 + MurRegles.TICKS_VIRAGE + 1, false), ou);
                    // resté au départ sans jouer le virage : la fenêtre couvre, puis le mur de A seul ne suffit plus
                    assertTrue(tenue.tient(m, dep[0], 64.2, dep[1], 100 + MurRegles.TICKS_VIRAGE, false), ou);
                    assertTrue(tenue.tient(m, dep[0], 64.2, dep[1], 100 + MurRegles.TICKS_VIRAGE + 1, false),
                            ou + " : au départ d'un coin rentrant le mur de B est déjà à 0,3");
                    double[] reparti = point(c, a, 0.9, b, 2.0);
                    assertFalse(tenue.tient(m, reparti[0], 64.2, reparti[1], 100 + MurRegles.TICKS_VIRAGE + 1, false),
                            ou + " : reparti le long de A alors que le serveur le tient sur B");
                }
            }
        }
    }

    @Test
    void coinRentrantPendantLaBascule() {
        // le mur B n'existe qu'au rang 65 ; P en 64,3 : cube au rang 64, torse au rang 65
        Monde m = new Monde().bloc(5, 65, -1, CUBE);
        assertEquals(Jugement.PAS_DE_MUR, MurRegles.jugerFace(m, 5.9, 64.3, 0.3, Face.E, Face.S, false).jugement());
        assertEquals(Jugement.COIN_RENTRANT, MurRegles.jugerFace(m, 5.9, 64.3, 0.3, Face.E, Face.S, true).jugement());
    }

    @Test
    void refusDeFaceEnPleinMurEtAnnulation() {
        Monde m = murEst(4, 0, 9);
        // en plein mur, aucune face voisine n'est à prendre
        assertEquals(new Virage(Jugement.PAS_DE_MUR, null), MurRegles.jugerFace(m, 5.9, 64.0, 5.5, Face.E, Face.S, false));
        assertEquals(new Virage(Jugement.PAS_DE_MUR, null), MurRegles.jugerFace(m, 5.9, 64.0, 5.5, Face.E, Face.N, false));
        // annulation après un refus : le joueur redemande sa face, simple accusé
        assertEquals(Jugement.MEME_FACE, MurRegles.jugerFace(m, 5.9, 64.0, 5.5, Face.E, Face.E, false).jugement());
        // annulation après un accord (coin sortant accepté, virage pas encore parti) : le serveur le tient déjà sur
        // la face sud, il redemande la face est. Le mur de la face est est encore derrière lui : accepté
        Virage aller = MurRegles.jugerFace(m, 5.9, 64.0, 9.7, Face.E, Face.S, false);
        assertEquals(new Virage(Jugement.COIN_SORTANT, new Arete(5, 10, 4, 9)), aller);
        Tenue tenue = new Tenue(Face.E);
        tenue.tourner(Face.S, aller.arete(), 200);
        Virage retour = MurRegles.jugerFace(m, 5.9, 64.0, 9.7, tenue.face(), Face.E, false);
        assertEquals(new Virage(Jugement.COIN_RENTRANT, null), retour);
        tenue.tourner(Face.E, retour.arete(), 203);
        assertEquals(Face.E, tenue.face());
        assertTrue(tenue.tient(m, 5.9, 64.0, 9.7, 204, false));
        assertTrue(tenue.tient(m, 5.9, 64.0, 5.5, 203 + MurRegles.TICKS_VIRAGE + 1, false), "il a repris sa marche sur la face est");
        // même annulation à un coin rentrant
        Monde angle = angleRentrant(5, 0, Face.E, Face.S, 64);
        assertEquals(Jugement.COIN_RENTRANT, MurRegles.jugerFace(angle, 5.9, 64.0, 0.3, Face.S, Face.E, false).jugement());
    }

    @Test
    void coinALaFoisSortantEtRentrantRenduSortantAvecSonBlocDAngle() {
        // le mur de face est s'arrête en z = 4 : son bloc d'angle (4, 3) a sa face sud pleine (coin sortant). Un bloc
        // plein (5, 2) dépasse aussi du mur : sa face sud, en z = 3, est déjà à 0,7 derrière le joueur (coin rentrant)
        Monde m = murEst(4, 0, 3);
        pile(m, 5, 2, 63, 66);
        assertTrue(MurRegles.murDeMarche(m, 5.9, 64.0, 3.7, Face.S, false));
        Virage v = MurRegles.jugerFace(m, 5.9, 64.0, 3.7, Face.E, Face.S, false);
        assertEquals(Jugement.COIN_SORTANT, v.jugement());
        assertEquals(new Arete(5, 4, 4, 3), v.arete());
    }

    /* ================================================================ fenêtre de virage */

    @Test
    void fenetreDeVirageLeLongDeLArcDUnCoinSortant() {
        for (int[] bloc : new int[][] {{0, 0}, {-7, -3}}) {
            int bx = bloc[0], bz = bloc[1];
            Monde m = pile(new Monde(), bx, bz, 69, 72);
            int[] angle = {bx, bz};
            for (Face a : Face.values()) {
                for (Face b : a.voisines()) {
                    String ou = "tronc " + bx + "," + bz + ", de " + a + " vers " + b;
                    double[] ar = arete(bx, bz, a, b);
                    int sansAngle = 0;
                    for (int k = 0; k <= 18; k++) {
                        double t = Math.toRadians(5 * k);
                        double[] p = point(ar, a, -0.3 + 1.2 * Math.cos(t), b, -0.3 + 1.2 * Math.sin(t));
                        assertTrue(MurRegles.murEnVirage(m, p[0], 70.2, p[1], a, b, angle), ou + ", " + 5 * k + "°");
                        if (!MurRegles.murEnVirage(m, p[0], 70.2, p[1], a, b, null)) sansAngle++;
                        // au milieu de l'arc le cube passe à 0,25 de l'arête, le bloc d'angle est à moins de 0,8
                        assertTrue(MurRegles.distanceColonne(p[0], p[1], bx, bz) <= 0.9 + D, ou);
                    }
                    assertTrue(sansAngle >= 5, ou + " : sans le bloc d'angle, le milieu de l'arc n'a aucun mur derrière lui");
                    double[] milieu = point(ar, a, -0.3 + 1.2 * Math.cos(Math.PI / 4), b, -0.3 + 1.2 * Math.sin(Math.PI / 4));
                    assertFalse(MurRegles.murEnVirage(m, milieu[0], 70.2, milieu[1], a, b, null), ou);
                    assertFalse(MurRegles.murEnVirage(m, milieu[0], 70.2, milieu[1], a, b, new int[0]), ou);
                    // le bloc d'angle a disparu (cassé) : plus rien ne tient le joueur au milieu de l'arc
                    assertFalse(MurRegles.murEnVirage(new Monde(), milieu[0], 70.2, milieu[1], a, b, angle), ou);
                    // le bloc d'angle ne compte que de près : à 1,5 de lui (0,9 et 1,2 en diagonale) oui, plus loin non
                    double[] pres = point(ar, a, 0.9, b, 1.2), loin = point(ar, a, 0.9, b, 1.25);
                    assertEquals(MurRegles.PORTEE_ANGLE, MurRegles.distanceColonne(pres[0], pres[1], bx, bz), D, ou);
                    assertTrue(MurRegles.murEnVirage(m, pres[0], 70.2, pres[1], a, b, angle), ou);
                    assertFalse(MurRegles.murEnVirage(m, loin[0], 70.2, loin[1], a, b, angle), ou);
                    // sans ancienne face (rien à tolérer) : la nouvelle face ou le bloc d'angle
                    double[] dep = point(ar, a, 0.9, b, -0.3), arr = point(ar, a, -0.3, b, 0.9);
                    assertFalse(MurRegles.murEnVirage(m, dep[0], 70.2, dep[1], null, b, null), ou);
                    assertTrue(MurRegles.murEnVirage(m, dep[0], 70.2, dep[1], a, b, null), ou + " : l'ancienne face, au départ");
                    assertTrue(MurRegles.murEnVirage(m, arr[0], 70.2, arr[1], null, b, null), ou + " : la nouvelle, à l'arrivée");
                }
            }
        }
    }

    @Test
    void fenetreDeVirageLueAuCubeEtAuTorse() {
        // tronc d'un seul rang (65) ; P en 64,3 : cube au rang 64, torse au rang 65
        Monde m = new Monde().bloc(0, 65, 0, CUBE);
        int[] angle = {0, 0};
        assertTrue(MurRegles.murEnVirage(m, 1.9, 64.3, 0.7, Face.E, Face.S, null), "ancienne face, au torse");
        assertTrue(MurRegles.murEnVirage(m, 0.7, 64.3, 1.9, Face.E, Face.S, null), "nouvelle face, au torse");
        assertTrue(MurRegles.murEnVirage(m, 1.55, 64.3, 1.55, Face.E, Face.S, angle), "bloc d'angle, au torse");
        // P en 64,0 : tout se lit au rang 64, où il n'y a rien
        assertFalse(MurRegles.murEnVirage(m, 1.9, 64.0, 0.7, Face.E, Face.S, angle));
        assertFalse(MurRegles.murEnVirage(m, 1.55, 64.0, 1.55, Face.E, Face.S, angle));
        // un bloc d'angle qui n'a plus aucune des deux faces pleine (devenu une barrière) ne tient personne
        Monde barriere = new Monde().bloc(0, 65, 0, BARRIERE);
        assertFalse(MurRegles.murEnVirage(barriere, 1.55, 64.3, 1.55, Face.E, Face.S, angle));
    }

    @Test
    void distanceAUneColonneDeBlocs() {
        assertEquals(0, MurRegles.distanceColonne(4.5, -2.5, 4, -3), D, "dedans");
        assertEquals(0, MurRegles.distanceColonne(4, -3, 4, -3), D, "sur le coin");
        assertEquals(0.9, MurRegles.distanceColonne(5.9, -2.5, 4, -3), D, "à l'est");
        assertEquals(0.9, MurRegles.distanceColonne(3.1, -2.5, 4, -3), D, "à l'ouest");
        assertEquals(1.5, MurRegles.distanceColonne(4.5, -0.5, 4, -3), D, "au sud");
        assertEquals(1.5, MurRegles.distanceColonne(4.5, -4.5, 4, -3), D, "au nord");
        assertEquals(5, MurRegles.distanceColonne(8, 2, 4, -3), D, "en diagonale : 3 et 4");
    }

    @Test
    void tenueFenetreOuverteTrenteTicks() {
        Monde m = murEst(4, 0, 9);
        Tenue tenue = new Tenue(Face.E);
        assertEquals(Face.E, tenue.face());
        for (int tick : new int[] {0, 1, 40, 5000}) assertFalse(tenue.enVirage(tick), "aucun virage : tick " + tick);
        assertTrue(tenue.tient(m, 5.9, 64.0, 5.5, 10, false));
        assertFalse(tenue.tient(m, 5.9, 64.0, 10.2, 10, false), "passé le bord du mur");
        // coin sortant accepté au tick 100, au bord sud du mur
        Virage v = MurRegles.jugerFace(m, 5.9, 64.0, 9.7, Face.E, Face.S, false);
        tenue.tourner(Face.S, v.arete(), 100);
        assertEquals(Face.S, tenue.face());
        assertEquals(30, MurRegles.TICKS_VIRAGE);
        assertTrue(tenue.enVirage(100));
        assertTrue(tenue.enVirage(130));
        assertFalse(tenue.enVirage(131));
        // un joueur resté au bord sans tourner : couvert pendant la fenêtre, lâché ensuite (nouvelle face seule)
        assertTrue(tenue.tient(m, 5.9, 64.0, 9.7, 130, false));
        assertFalse(tenue.tient(m, 5.9, 64.0, 9.7, 131, false));
        // arrivé sur la face sud : tenu pendant et après
        double[] arr = MurRegles.arriveeSortant(v.arete(), Face.E, Face.S);
        assertTrue(tenue.tient(m, arr[0], 64.0, arr[1], 110, false));
        assertTrue(tenue.tient(m, arr[0], 64.0, arr[1], 131, false));
        // accroche redemandée : la fenêtre se referme, la face posée seule compte
        tenue.tourner(Face.E, null, 140);
        assertTrue(tenue.enVirage(150));
        tenue.poser(Face.E);
        assertFalse(tenue.enVirage(150));
        assertEquals(Face.E, tenue.face());
        assertFalse(tenue.tient(m, arr[0], 64.0, arr[1], 150, false), "sur la face sud alors que le serveur le tient à l'est");
        assertTrue(tenue.tient(m, 5.9, 64.0, 9.7, 150, false));
    }

    /**
     * Joue des coins sortants enchaînés autour du tronc {@code (bx, bz)} comme le ferait le mod (attente de l'accord au
     * bord, arc de rayon 1,2, puis 0,4 de marche jusqu'à l'arête suivante) et contrôle la paroi à <b>chaque</b> tick
     * comme le serveur le fait toutes les {@link MurRegles#PERIODE_CONTROLE} ticks. {@code ordre} : les quatre faces
     * dans le sens du tour ; {@code latence} : ticks passés au bord avant que le virage parte ; {@code duree} : ticks
     * de l'arc.
     */
    private static void tourDuTronc(int bx, int bz, double py, List<Face> ordre, int coins, int latence, int duree) {
        Monde m = pile(new Monde(), bx, bz, sol(py) - 1, sol(py) + 2);
        Tenue tenue = new Tenue(ordre.get(0));
        int tick = 60;
        double[] p = point(arete(bx, bz, ordre.get(0), ordre.get(1)), ordre.get(0), 0.9, ordre.get(1), -0.3);
        for (int i = 0; i < coins; i++) {
            Face a = ordre.get(i % 4), b = ordre.get((i + 1) % 4), c = ordre.get((i + 2) % 4);
            String ou = "tronc " + bx + "," + bz + ", coin " + i + ", de " + a + " vers " + b;
            double[] ar = arete(bx, bz, a, b);
            assertEquals(a, tenue.face(), ou);
            Virage v = MurRegles.jugerFace(m, p[0], py, p[1], a, b, false);
            assertEquals(new Virage(Jugement.COIN_SORTANT, new Arete(ar[0], ar[1], bx, bz)), v, ou);
            tenue.tourner(b, v.arete(), tick);
            for (int k = 0; k < latence; k++) assertTrue(tenue.tient(m, p[0], py, p[1], ++tick, false), ou + ", attente " + k);
            for (int k = 1; k <= duree; k++) {
                double t = Math.PI / 2 * k / duree;
                p = point(ar, a, -0.3 + 1.2 * Math.cos(t), b, -0.3 + 1.2 * Math.sin(t));
                assertTrue(tenue.tient(m, p[0], py, p[1], ++tick, false), ou + ", arc " + k + " sur " + duree);
            }
            // l'arc finit à l'arrivée prédite, P à 0,9 de la nouvelle paroi, le mur de B derrière lui
            assertArrayEquals(MurRegles.arriveeSortant(v.arete(), a, b), p, D, ou);
            assertEquals(MurRegles.DISTANCE_PAROI, leLong(p, ar, b), D, ou);
            assertTrue(MurRegles.murDeMarche(m, p[0], py, p[1], b, false), ou + ", arrivée");
            // 0,4 de marche sur la face B : le départ du coin suivant
            for (int k = 0; k < 2; k++) {
                p = new double[] {p[0] + 0.2 * c.nx, p[1] + 0.2 * c.nz};
                assertTrue(tenue.tient(m, p[0], py, p[1], ++tick, false), ou + ", marche " + k);
            }
            assertArrayEquals(point(arete(bx, bz, b, c), b, 0.9, c, -0.3), p, D, ou + ", départ suivant");
        }
        // la dernière fenêtre se ferme : la face tenue seule, et le joueur y est
        tick += MurRegles.TICKS_VIRAGE + 1;
        assertFalse(tenue.enVirage(tick));
        assertTrue(tenue.tient(m, p[0], py, p[1], tick, false), "tronc " + bx + "," + bz + " : fenêtre fermée");
    }

    @Test
    void tourCompletDuTroncCoinsEnchaines() {
        List<Face> horaire = List.of(Face.E, Face.S, Face.W, Face.N), inverse = List.of(Face.E, Face.N, Face.W, Face.S);
        List<Face> depuisLeNord = List.of(Face.N, Face.E, Face.S, Face.W);
        for (int[] bloc : new int[][] {{0, 0}, {-7, -3}}) {
            // deux tours complets, virages les plus courts (6 ticks) puis les plus longs (10 ticks), avec ou sans attente
            tourDuTronc(bloc[0], bloc[1], 70.2, horaire, 8, 0, 6);
            tourDuTronc(bloc[0], bloc[1], 70.2, horaire, 8, 3, 6);
            tourDuTronc(bloc[0], bloc[1], 70.2, inverse, 8, 3, 10);
            tourDuTronc(bloc[0], bloc[1], 70.2, depuisLeNord, 8, 10, 10);
            // P à cheval sur deux rangs, et P posé pile sur un rang
            tourDuTronc(bloc[0], bloc[1], 70.75, inverse, 4, 5, 8);
            tourDuTronc(bloc[0], bloc[1], -12.0, horaire, 4, 5, 8);
        }
    }

    /* ================================================================ paquets refusés */

    @Test
    void unPaquetRefuseCompteUneFoisMemeAvecDeuxRaisons() {
        CompteurRefus c = new CompteurRefus();
        // Paper 26.2 : écart de position refusé, puis traversée de bloc pour le même paquet
        c.refuse(1000, 12.5, 70.0, -3.25, Raison.de("MOVED_WRONGLY"));
        c.refuse(1000, 12.5, 70.0, -3.25, Raison.de("CLIPPED_INTO_BLOCK"));
        assertEquals(1, c.paquets());
        assertEquals(1, c.raison(Raison.ECART));
        assertEquals(1, c.raison(Raison.BLOC));
        assertEquals(0, c.blocSeul(), "la traversée qui suit un écart n'est pas un jugement de plus");
        // paquet suivant, même position visée, un tick plus tard : un autre paquet
        c.refuse(1001, 12.5, 70.0, -3.25, Raison.ECART);
        c.refuse(1001, 12.5, 70.0, -3.25, Raison.BLOC);
        assertEquals(2, c.paquets());
        assertEquals(2, c.raison(Raison.ECART));
        assertEquals(2, c.raison(Raison.BLOC));
        assertEquals(0, c.blocSeul());
    }

    @Test
    void traverseeDeBlocSeule() {
        CompteurRefus c = new CompteurRefus();
        c.refuse(50, 1, 2, 3, Raison.BLOC);
        assertEquals(1, c.paquets());
        assertEquals(1, c.blocSeul());
        // le filet a accepté l'écart : le serveur juge alors la collision seule, et c'est elle qui refuse le paquet
        c.refuse(51, 1.2, 2, 3, Raison.BLOC);
        assertEquals(2, c.paquets());
        assertEquals(2, c.blocSeul());
        assertEquals(0, c.raison(Raison.ECART));
        // un écart refusé puis sa traversée : toujours deux traversées seules
        c.refuse(52, 1.4, 2, 3, Raison.ECART);
        c.refuse(52, 1.4, 2, 3, Raison.BLOC);
        assertEquals(3, c.paquets());
        assertEquals(2, c.blocSeul());
        assertEquals(3, c.raison(Raison.BLOC));
    }

    @Test
    void deuxPaquetsNeSontJamaisConfondus() {
        CompteurRefus c = new CompteurRefus();
        c.refuse(7, 1, 2, 3, Raison.ECART);
        c.refuse(7, 1, 2, 3.5, Raison.BLOC);       // même tick, autre position visée
        assertEquals(2, c.paquets());
        assertEquals(1, c.blocSeul());
        c.refuse(8, 1, 2, 3.5, Raison.VITESSE);    // même position, autre tick
        c.refuse(9, 4, 5, 6, Raison.CHUNK);
        assertEquals(4, c.paquets());
        assertEquals(1, c.raison(Raison.VITESSE));
        assertEquals(1, c.raison(Raison.CHUNK));
        // premier refus au tick 0, position 0 : il compte (rien n'a encore été vu)
        CompteurRefus zero = new CompteurRefus();
        zero.refuse(0, 0, 0, 0, Raison.BLOC);
        assertEquals(1, zero.paquets());
    }

    @Test
    void quatreRaisonsEtPasUneDePlus() {
        assertEquals(Raison.ECART, Raison.de("MOVED_WRONGLY"));
        assertEquals(Raison.BLOC, Raison.de("CLIPPED_INTO_BLOCK"));
        assertEquals(Raison.VITESSE, Raison.de("MOVED_TOO_QUICKLY"));
        assertEquals(Raison.CHUNK, Raison.de("MOVED_INTO_UNLOADED_CHUNK"));
        assertNull(Raison.de("AUTRE_CHOSE"));
        assertNull(Raison.de(null));
        assertEquals(4, Raison.values().length);
        // une raison inconnue du serveur ne compte rien et ne casse rien
        CompteurRefus c = new CompteurRefus();
        c.refuse(1, 0, 0, 0, Raison.de("AUTRE_CHOSE"));
        assertEquals(0, c.paquets());
    }

    /* ================================================================ cadence */

    @Test
    void cadenceDesMessages() {
        Cadence c = new Cadence(3, 1000);
        assertTrue(c.passe(0));
        assertTrue(c.passe(10));
        assertTrue(c.passe(20));
        assertFalse(c.passe(30), "quatrième message de la seconde");
        assertFalse(c.passe(999));
        assertTrue(c.passe(1000), "le premier est sorti de la fenêtre");
        assertFalse(c.passe(1005));
        assertTrue(c.passe(1010));
    }

    @Test
    void triDeLaCadence() {
        Demande lache = new Demande(Action.LACHE, null, 2, 7);
        Demande accroche = new Demande(Action.ACCROCHE, Face.N, 0, 8);
        // un lache passe toujours, au mur ou non : le jeter laisserait la marche ouverte côté serveur
        assertFalse(MurRegles.soumisACadence(lache, Face.N, Face.E));
        assertFalse(MurRegles.soumisACadence(lache, null, null));
        // une accroche crée un état : elle compte, même redemandée sur la face tenue
        assertTrue(MurRegles.soumisACadence(accroche, null, null));
        assertTrue(MurRegles.soumisACadence(accroche, Face.N, null));
        // au mur N, sans virage passé : N est un accusé, E une face nouvelle
        assertFalse(MurRegles.soumisACadence(new Demande(Action.FACE, Face.N, 0, 9), Face.N, null));
        assertTrue(MurRegles.soumisACadence(new Demande(Action.FACE, Face.E, 0, 9), Face.N, null));
        // au mur N après un virage depuis E : revenir sur E annule le virage, W reste une face nouvelle
        assertFalse(MurRegles.soumisACadence(new Demande(Action.FACE, Face.E, 0, 10), Face.N, Face.E));
        assertTrue(MurRegles.soumisACadence(new Demande(Action.FACE, Face.W, 0, 10), Face.N, Face.E));
        // pas au mur : une face compte (le serveur la refusera)
        assertTrue(MurRegles.soumisACadence(new Demande(Action.FACE, Face.N, 0, 11), null, null));

        // le chemin du serveur, de bout en bout : une rafale de faces, puis un lache et une annulation hors budget
        Cadence c = new Cadence(2, 1000);
        Tenue t = new Tenue(Face.N);
        int jetees = 0;
        for (int i = 0; i < 4; i++) {
            Demande d = MurRegles.lire(("{\"v\":1,\"a\":\"face\",\"f\":\"" + (i % 2 == 0 ? "E" : "W") + "\",\"n\":" + i + "}")
                    .getBytes(StandardCharsets.UTF_8));
            assertNotNull(d);
            if (MurRegles.soumisACadence(d, t.face(), t.faceAvant()) && !c.passe(i)) jetees++;
        }
        assertEquals(2, jetees, "deux faces nouvelles au-delà du budget de 2");
        t.tourner(Face.E, null, 0);
        Demande retour = MurRegles.lire("{\"v\":1,\"a\":\"face\",\"f\":\"N\",\"n\":5}".getBytes(StandardCharsets.UTF_8));
        Demande fin = MurRegles.lire("{\"v\":1,\"a\":\"lache\",\"c\":0}".getBytes(StandardCharsets.UTF_8));
        assertFalse(MurRegles.soumisACadence(retour, t.face(), t.faceAvant()), "l'annulation hors budget est suivie");
        assertFalse(MurRegles.soumisACadence(fin, t.face(), t.faceAvant()), "le lache hors budget est suivi");
        assertFalse(c.passe(5), "le budget reste épuisé : seul le tri les a laissés passer");

        // la réponse à une face nouvelle hors budget : un refus qui nomme l'action, pour que le mod reste au bord
        String refus = new String(MurRegles.refus("Trop de demandes.", Action.FACE, 3), StandardCharsets.UTF_8);
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"Trop de demandes.\",\"a\":\"face\",\"n\":3}", refus);
    }

    /* ================================================================ bilan */

    @Test
    void durees() {
        assertEquals("0 s", MurRegles.duree(0));
        assertEquals("0 s", MurRegles.duree(-5));
        assertEquals("47 s", MurRegles.duree(47_900));
        assertEquals("1 min 00 s", MurRegles.duree(60_000));
        assertEquals("2 min 04 s", MurRegles.duree(124_000));
        assertEquals("trop tôt pour le dire", MurRegles.parMinute(3, 9_999));
        assertEquals("1,0", MurRegles.parMinute(2, 120_000));
        assertEquals("0,0", MurRegles.parMinute(0, 60_000));
        assertEquals("4,5", MurRegles.parMinute(3, 40_000));
    }

    @Test
    void tempsAuMurEtFenetreDeSortie() {
        Compteurs c = new Compteurs();
        assertEquals(0, c.tempsMurMs(5_000));
        c.debutMarche(10_000);
        assertEquals(1, c.accroches);
        assertEquals(4_000, c.tempsMurMs(14_000), "marche en cours comprise");
        c.finMarche(70_000, 2_000);
        assertEquals(60_000, c.tempsMurMs(90_000));
        // au mur, puis pendant la sortie (le cube redevient debout), puis hors du mur
        assertEquals(c.refusMur, c.refus(true, 2_500));
        assertEquals(c.refusMur, c.refus(false, 2_000 + MurRegles.SORTIE_TICKS));
        assertEquals(c.refusHorsMur, c.refus(false, 2_001 + MurRegles.SORTIE_TICKS));
        // jamais monté : tout refus est hors du mur
        Compteurs neuf = new Compteurs();
        assertEquals(neuf.refusHorsMur, neuf.refus(false, 0));
        // remise à zéro en pleine marche : le temps repart de maintenant
        neuf.reprendreMarche(100_000);
        assertEquals(0, neuf.accroches);
        assertEquals(30_000, neuf.tempsMurMs(130_000));
    }

    @Test
    void bilanLisible() {
        Compteurs c = new Compteurs();
        c.debutMarche(0);
        c.finMarche(124_000, 100);
        c.accrochesRefusees = 1;
        c.dernierRefus = "Pas de mur plein derrière toi.";
        c.refusMur.refuse(10, 1, 2, 3, Raison.ECART);
        c.refusMur.refuse(10, 1, 2, 3, Raison.BLOC);
        c.refusHorsMur.refuse(900, 1, 2, 3, Raison.VITESSE);
        c.filet = 4;
        c.corrections = 2;
        c.coupsMelee = 27;
        c.projectiles = 1;
        c.degats = 5;
        c.lachersServeur = 1;
        c.dernierLacher = "Plus de mur plein derrière toi.";
        c.faces = 6;
        c.facesRefusees = 2;
        c.dernierRefusFace = Jugement.PAS_DE_MUR.refus;
        List<String> l = c.lignes(true, false, Face.E, 200_000);
        assertTrue(l.contains("Changements de face acceptés : 6"), l.toString());
        assertTrue(l.contains("Changements de face refusés : 2"));
        assertTrue(l.contains("Dernier refus de face : Pas de mur plein derrière cet angle."));
        assertTrue(l.indexOf("Changements de face acceptés : 6") > l.indexOf("Dernier refus : Pas de mur plein derrière toi."),
                "les coins viennent après les accroches");
        assertTrue(l.contains("Permis : allumé"), l.toString());
        assertTrue(l.contains("Filet : éteint"));
        assertTrue(l.contains("Au mur en ce moment : oui, face E"));
        assertTrue(l.contains("Accroches acceptées : 1"));
        assertTrue(l.contains("Accroches refusées : 1"));
        assertTrue(l.contains("Dernier refus : Pas de mur plein derrière toi."));
        assertTrue(l.contains("Temps passé au mur : 2 min 04 s"));
        assertTrue(l.contains("Expulsions du serveur pendant le mur : 0"));
        assertTrue(l.contains("Lâchers décidés par le serveur : 1"));
        assertTrue(l.contains("Dernier lâcher du serveur : Plus de mur plein derrière toi."));
        assertTrue(l.contains("Paquets de déplacement refusés au mur : 1"), "un paquet, deux raisons");
        assertTrue(l.contains("  raison « écart de position » : 1"));
        assertTrue(l.contains("  raison « traversée de bloc » : 1"));
        assertTrue(l.contains("  raison « trop rapide » : 0"));
        assertTrue(l.contains("  raison « zone non chargée » : 0"));
        assertTrue(l.contains("  traversée de bloc seule, sans écart : 0"));
        assertTrue(l.contains("Paquets acceptés par le filet : 4"));
        assertTrue(l.contains("Paquets refusés hors du mur, pour comparer : 1"));
        assertTrue(l.contains("Corrections de position vues par le mod : 2"));
        assertTrue(l.contains("Corrections par minute de mur : 1,0"));
        assertTrue(l.contains("Coups au corps à corps comptés par le serveur : 27"));
        assertTrue(l.contains("Essai 5, part sur 30 clics : 90 %"));
        assertTrue(l.contains("Clics reçus hors du mur, non comptés à l'essai 5 : 0"));
        assertTrue(l.contains("Projectiles qui ont touché : 1"));
        assertTrue(l.contains("Dégâts subis au mur, techniques comprises : 5"));
        assertTrue(l.contains("Pose de nage reposée par le serveur : 0"));
        assertTrue(l.contains("Ticks avec le vol autorisé au mur : 0"));
        for (String ligne : l) {
            assertNotNull(ligne);
            assertTrue(ligne.length() <= 64, "ligne trop longue pour le tchat : " + ligne);
            assertFalse(ligne.contains("\u2014"), "pas de tiret cadratin : " + ligne);
        }
        // sans rien : pas de ligne « dernier… », et le joueur n'est pas au mur
        List<String> vide = new Compteurs().lignes(false, true, null, 0);
        assertTrue(vide.contains("Permis : éteint"));
        assertTrue(vide.contains("Filet : allumé"));
        assertTrue(vide.contains("Au mur en ce moment : non"));
        assertTrue(vide.contains("Changements de face acceptés : 0"));
        assertTrue(vide.contains("Changements de face refusés : 0"));
        assertTrue(vide.contains("Corrections par minute de mur : trop tôt pour le dire"));
        assertTrue(vide.stream().noneMatch(s -> s.startsWith("Derni")), "ni refus, ni expulsion, ni lâcher à citer");
        assertTrue(vide.stream().noneMatch(s -> s.contains("marche en cours")), "hors du mur : pas de mention");
        // marche en cours : le compte du mod n'arrive qu'au lâcher, le bilan le dit et ne calcule pas de taux
        Compteurs enCours = new Compteurs();
        enCours.debutMarche(0);
        List<String> m = enCours.lignes(true, false, Face.E, 120_000);
        assertTrue(m.contains("  (marche en cours non comptée, lâche le mur pour l'avoir)"), m.toString());
        assertTrue(m.contains("Corrections par minute de mur : trop tôt pour le dire"));
    }

    /* ================================================================ la mobilité (étape C1b) */

    @Test
    void permisCompletAuFormatDuCahier() {
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":5.6,\"ce\":1}",
                texte(MurRegles.permis(Permis.accorde(3.2, 5.6, true))));
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":3.2,\"ce\":0}",
                texte(MurRegles.permis(Permis.accorde(3.2, 3.2, false))), "chargé : pas de vitesse de course");
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":5.6,\"ce\":0,\"d\":1}",
                texte(MurRegles.permis(Permis.force(3.2, 5.6))), "le permis forcé du staff : sans course, marqué");
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":false,\"r\":\"Plus de chakra.\"}",
                texte(MurRegles.permis(Permis.retire("Plus de chakra."))));
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":false}", texte(MurRegles.permis(Permis.retire(null))));
        // l'ancienne forme reste celle de l'essai
        assertEquals(texte(MurRegles.permis(false)), texte(MurRegles.permis(Permis.retire(null))));
        // deux permis égaux ne sont poussés qu'une fois (comparaison de la boucle)
        assertEquals(Permis.accorde(3.2, 5.6, true), Permis.accorde(3.2, 5.6, true));
        assertFalse(Permis.accorde(3.2, 5.6, true).equals(Permis.accorde(3.2, 3.2, true)), "chargé : renvoyé");
        assertFalse(Permis.retire("Plus de chakra.").equals(Permis.retire("Tu es au KO.")));
    }

    @Test
    void reglagesParDefautEtBornes() {
        Reglages d = Reglages.DEFAUT;
        assertTrue(d.actif());
        assertTrue(d.courseExigee());
        assertEquals(3.2, d.vitesseMarche(), D);
        assertEquals(5.6, d.vitesseCourse(), D);
        assertEquals(0.03, d.pct(AllureMur.IMMOBILE), D);
        assertEquals(0.1, d.pct(AllureMur.MARCHE), D);
        assertEquals(0.2, d.pct(AllureMur.COURSE), D);
        assertFalse(d.lacheAuCoup(), "combat au mur : un M1 ne fait pas tomber");
        assertEquals(1.3, d.tolerance(), D);
        assertEquals(d, d.bornes(), "les défauts sont déjà dans les bornes");
        Reglages fous = new Reglages(true, false, -1, 2, -0.5, 0.1, 0.2, false, 0.5).bornes();
        assertEquals(3.2, fous.vitesseMarche(), D, "vitesse négative : le défaut");
        assertEquals(3.2, fous.vitesseCourse(), D, "la course jamais sous la marche");
        assertEquals(0, fous.pctImmobile(), D);
        assertEquals(1.0, fous.tolerance(), D, "une tolérance sous 1 rendrait la vitesse permise impossible");
        assertFalse(fous.courseExigee());
        assertFalse(fous.lacheAuCoup());
        // les bornes du mod (MurClient) : hors d'elles il reprendrait 3,2 et 5,6, et le budget serait faux
        Reglages lents = new Reglages(true, true, 0.1, 0.2, 0.03, 0.1, 0.2, true, 1.3).bornes();
        assertEquals(0.5, lents.vitesseMarche(), D);
        assertEquals(0.5, lents.vitesseCourse(), D);
        Reglages rapides = new Reglages(true, true, 25, 60, 0.03, 0.1, 0.2, true, 1.3).bornes();
        assertEquals(20, rapides.vitesseMarche(), D);
        assertEquals(20, rapides.vitesseCourse(), D);
    }

    @Test
    void defautsDuCodeEgauxAuConfigLivre() throws IOException {
        Map<String, Object> racine;
        try (InputStream in = MurReglesTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(in, "config.yml absent du classpath");
            racine = new Yaml().load(in);
        }
        Map<String, Object> mur = section(section(racine, "mobility"), "marche-mur");
        Map<String, Object> pct = section(mur, "chakra-pourcent-par-seconde");
        Reglages d = Reglages.DEFAUT;
        assertEquals(d.actif(), mur.get("enabled"));
        assertEquals(d.courseExigee(), mur.get("course-exigee"));
        assertEquals(d.vitesseMarche(), nombre(mur, "vitesse-marche"), D);
        assertEquals(d.vitesseCourse(), nombre(mur, "vitesse-course"), D);
        assertEquals(d.pctImmobile(), nombre(pct, "immobile"), D);
        assertEquals(d.pctMarche(), nombre(pct, "marche"), D);
        assertEquals(d.pctCourse(), nombre(pct, "course"), D);
        assertEquals(d.lacheAuCoup(), mur.get("coup-fait-tomber"));
        assertEquals(d.tolerance(), nombre(mur, "tolerance-vitesse"), D);
        assertEquals(d.bondVitesse(), nombre(mur, "bond-vitesse"), D);
        assertEquals(d.bondPct(), nombre(mur, "bond-chakra-pourcent"), D);
        assertEquals(d.bondRecharge(), nombre(mur, "bond-recharge-ticks"), D);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> m, String cle) {
        Object o = m.get(cle);
        assertTrue(o instanceof Map, "section absente : " + cle);
        return (Map<String, Object>) o;
    }

    private static double nombre(Map<String, Object> m, String cle) {
        Object o = m.get(cle);
        assertTrue(o instanceof Number, "nombre absent : " + cle);
        return ((Number) o).doubleValue();
    }

    @Test
    void allureDApresLeDeplacementReelEn3D() {
        double fenetre = 0.25;
        assertEquals(AllureMur.IMMOBILE, MurRegles.allureMur(0, fenetre, false, 3.2, 5.6));
        assertEquals(AllureMur.IMMOBILE, MurRegles.allureMur(0.1, fenetre, true, 3.2, 5.6),
                "la touche de sprint sans bouger : immobile");
        assertEquals(AllureMur.MARCHE, MurRegles.allureMur(0.8, fenetre, false, 3.2, 5.6), "3,2 blocs/s");
        assertEquals(AllureMur.COURSE, MurRegles.allureMur(0.8, fenetre, true, 3.2, 5.6), "touche de sprint");
        assertEquals(AllureMur.COURSE, MurRegles.allureMur(1.4, fenetre, false, 3.2, 5.6),
                "5,6 blocs/s sans drapeau de sprint : la course quand même");
        assertEquals(AllureMur.MARCHE, MurRegles.allureMur(1.1, fenetre, false, 3.2, 5.6), "4,4 blocs/s : le milieu");
        assertEquals(AllureMur.IMMOBILE, MurRegles.allureMur(-1, fenetre, false, 3.2, 5.6), "pas de mesure");
        assertEquals(AllureMur.IMMOBILE, MurRegles.allureMur(1, 0, false, 3.2, 5.6), "fenêtre nulle");
        assertEquals(0.6, MurRegles.SEUIL_IMMOBILE, D);
    }

    @Test
    void chakraEnPartDeLaReserve() {
        // réserve de 200 : 0,03 % par seconde = 0,06 par seconde, 0,015 par fenêtre de 5 ticks
        assertEquals(0.015, MurRegles.coutChakra(200, 0.03, 0.25), D);
        assertEquals(0.2 * 0.25, MurRegles.coutChakra(200, 0.1, 0.25), D);
        assertEquals(0.4 * 0.25, MurRegles.coutChakra(200, 0.2, 0.25), D);
        // une minute de course au mur sur une réserve de 500 : 0,2 % × 60 = 12 % = 60
        double minute = 0;
        for (int i = 0; i < 240; i++) minute += MurRegles.coutChakra(500, 0.2, 0.25);
        assertEquals(60, minute, 1.0e-6);
        assertEquals(0, MurRegles.coutChakra(0, 0.2, 0.25), D, "pas de réserve");
        assertEquals(0, MurRegles.coutChakra(200, -1, 0.25), D);
        assertEquals(0, MurRegles.coutChakra(200, 0.2, 0), D);
    }

    @Test
    void reserveVideEtRemontee() {
        assertTrue(MurRegles.chakraPermet(50, 200, false));
        assertTrue(MurRegles.chakraPermet(0.5, 200, false), "hors coupure : un peu de chakra suffit");
        assertFalse(MurRegles.chakraPermet(0, 200, false));
        assertFalse(MurRegles.chakraPermet(0.005, 200, false), "poussière de calcul");
        // après la coupure, le permis attend 1 % de la réserve
        assertFalse(MurRegles.chakraPermet(0.5, 200, true));
        assertFalse(MurRegles.chakraPermet(1.99, 200, true));
        assertTrue(MurRegles.chakraPermet(2, 200, true));
        assertFalse(MurRegles.chakraPermet(10, 0, false), "personnage sans réserve");
        assertFalse(MurRegles.chakraPermet(0, 0, true));
    }

    /** KoManager met KO à 0,0001 ou moins : un débit de déplacement s'arrête toujours au-dessus. */
    @Test
    void unDebitNeVideJamaisLaReserve() {
        assertTrue(MurRegles.peutDebiter(100, 8));
        assertFalse(MurRegles.peutDebiter(8, 8), "il resterait pile zéro");
        assertFalse(MurRegles.peutDebiter(8.005, 8), "il ne resterait que la poussière de calcul");
        assertFalse(MurRegles.peutDebiter(3, 8), "réserve plus petite que le coût");
        assertTrue(MurRegles.peutDebiter(8.02, 8));
        // réserves vidées au mur (en part de la réserve) puis sur l'eau (coûts fixes), jusqu'au refus
        for (double max : new double[] {20, 16_000, 100_000}) {
            for (double cout : new double[] {MurRegles.coutChakra(max, 0.2, 0.25), MurRegles.coutChakra(max, 0.03, 0.25),
                    1.5 * 0.25, 0.3 * 0.25}) {
                double courant = Math.min(max, cout * 500);
                while (MurRegles.peutDebiter(courant, cout)) courant -= cout;
                assertTrue(courant > 0.0001, "réserve " + max + ", coût " + cout + " : reste " + courant);
                assertTrue(courant <= cout + 0.02, "le débit va jusqu'au bout de ce qu'il peut payer");
            }
        }
        // le reste d'une grande réserve ne suffit pas à rendre le permis : il ne clignote pas
        assertFalse(MurRegles.chakraPermet(8, 16_000, true));
        assertTrue(MurRegles.chakraPermet(160, 16_000, true));
    }

    @Test
    void budgetDeVitesseSurUneFenetreDeCinqTicks() {
        // course 5,6 blocs/s, 0,25 s, tolérance 1,3 : 1,82 bloc
        assertEquals(1.82, MurRegles.budgetDistance(5.6, 0.25, 1.3, 0), 1.0e-9);
        assertEquals(1.04, MurRegles.budgetDistance(3.2, 0.25, 1.3, 0), 1.0e-9, "chargé : la marche seule");
        // un virage en cours ajoute la longueur du trajet de P dans le coin
        assertEquals(1.82 + MurRegles.LONGUEUR_VIRAGE_SORTANT, MurRegles.budgetDistance(5.6, 0.25, 1.3,
                MurRegles.longueurVirage(true)), 1.0e-9);
        assertEquals(1.2 * Math.sqrt(2), MurRegles.longueurVirage(true), 1.0e-9);
        assertEquals(0.6 * Math.sqrt(2), MurRegles.longueurVirage(false), 1.0e-9);
        assertEquals(1.4, MurRegles.budgetDistance(5.6, 0.25, 0.5, -3), 1.0e-9, "tolérance au moins 1, extra jamais négatif");
        // le trajet d'un coin sortant tient dans la longueur comptée (géométrie de MurRegles.departSortant/arriveeSortant)
        Arete a = new Arete(5, 10, 4, 9);
        double[] dep = MurRegles.departSortant(a, Face.E, Face.S), arr = MurRegles.arriveeSortant(a, Face.E, Face.S);
        assertEquals(MurRegles.LONGUEUR_VIRAGE_SORTANT, Math.hypot(arr[0] - dep[0], arr[1] - dep[1]), 1.0e-9);
    }

    @Test
    void dureeReelleDUneFenetre() {
        assertEquals(0.25, MurRegles.fenetreSecondes(250_000_000L, 5), D);
        assertEquals(0.25, MurRegles.fenetreSecondes(100_000_000L, 5), D, "jamais moins que la durée nominale");
        assertEquals(0.40, MurRegles.fenetreSecondes(400_000_000L, 5), D, "serveur qui rame : le temps réel");
        assertEquals(MurRegles.FENETRE_MAX_S, MurRegles.fenetreSecondes(9_000_000_000L, 5), D, "un gel : borné");
        assertEquals(0.25, MurRegles.fenetreSecondes(-5L, 5), D, "horloge folle : la durée nominale");
    }

    @Test
    void troisDepassementsDeSuiteFontLacher() {
        BudgetVitesse b = new BudgetVitesse();
        assertEquals(3, MurRegles.DEPASSEMENTS_MAX);
        assertFalse(b.mesurer(1.9, 1.82));
        assertFalse(b.mesurer(2.5, 1.82));
        assertEquals(2, b.suite());
        assertFalse(b.mesurer(1.0, 1.82), "une fenêtre dans le budget remet la suite à zéro");
        assertEquals(0, b.suite());
        assertFalse(b.mesurer(1.82, 1.82), "pile au budget : dans le budget");
        assertFalse(b.mesurer(3, 1.82));
        assertFalse(b.mesurer(3, 1.82));
        assertTrue(b.mesurer(3, 1.82), "le troisième de suite");
        // un client qui file à 8 blocs/s le long d'un mur : lâché à la troisième fenêtre
        BudgetVitesse triche = new BudgetVitesse();
        double budget = MurRegles.budgetDistance(5.6, 0.25, 1.3, 0);
        int fenetres = 0;
        boolean lache = false;
        while (!lache && fenetres < 10) {
            fenetres++;
            lache = triche.mesurer(8.0 * 0.25, budget);
        }
        assertEquals(3, fenetres);
        // une course honnête à 5,6 blocs/s n'est jamais lâchée, même avec un à-coup de latence isolé
        BudgetVitesse honnete = new BudgetVitesse();
        for (int i = 0; i < 400; i++) {
            double d = i % 50 == 7 ? 2.4 : 5.6 * 0.25;
            assertFalse(honnete.mesurer(d, budget), "fenêtre " + i);
        }
    }

    @Test
    void virageEnCoursPourLeBudget() {
        Monde m = murEst(4, 0, 9);
        Tenue tenue = new Tenue(Face.E);
        assertEquals(0, tenue.virageEnCours(10), D, "aucun virage");
        assertFalse(tenue.sortant());
        Virage v = MurRegles.jugerFace(m, 5.9, 64.0, 9.7, Face.E, Face.S, false);
        assertEquals(Jugement.COIN_SORTANT, v.jugement());
        tenue.tourner(Face.S, v.arete(), 100);
        assertTrue(tenue.sortant());
        assertEquals(MurRegles.LONGUEUR_VIRAGE_SORTANT, tenue.virageEnCours(100), D);
        assertEquals(MurRegles.LONGUEUR_VIRAGE_SORTANT, tenue.virageEnCours(130), D);
        assertEquals(0, tenue.virageEnCours(131), D, "fenêtre refermée");
        tenue.tourner(Face.E, null, 200);
        assertFalse(tenue.sortant(), "coin rentrant");
        assertEquals(MurRegles.LONGUEUR_VIRAGE_RENTRANT, tenue.virageEnCours(205), D);
        tenue.poser(Face.E);
        assertEquals(0, tenue.virageEnCours(205), D, "accroche redemandée : plus de virage");
    }

    @Test
    void bilanDeLaMobilite() {
        Compteurs c = new Compteurs();
        c.depassementsVitesse = 4;
        c.lachersVitesse = 1;
        c.lachersCoup = 2;
        List<String> l = c.lignes(true, false, null, 0);
        assertTrue(l.contains("Fenêtres au-delà du budget de vitesse : 4"), l.toString());
        assertTrue(l.contains("Lâchers pour vitesse : 1"));
        assertTrue(l.contains("Lâchers pour coup reçu : 2"));
        for (String ligne : l) assertTrue(ligne.length() <= 64, "ligne trop longue pour le tchat : " + ligne);
        List<String> vide = new Compteurs().lignes(false, false, null, 0);
        assertTrue(vide.contains("Lâchers pour coup reçu : 0"));
    }

    /* ================================================================ le bond depuis le mur (20/12) */

    @Test
    void lireUnBond() {
        Demande d = MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"f\":\"S\",\"d\":[0,0.5,0.866],\"c\":2,\"n\":14}");
        assertNotNull(d);
        assertEquals(Action.BOND, d.action());
        assertEquals(Face.S, d.face());
        assertEquals(2, d.corrections());
        assertEquals(14, d.n());
        double l = Math.sqrt(0.25 + 0.866 * 0.866);
        assertEquals(0.5 / l, d.direction().y(), 1e-9, "ramenée à l'unité");
        assertEquals(0.866 / l, d.direction().z(), 1e-9);
        assertEquals(0.0, d.direction().x(), 1e-12);
        // la face et les corrections sont facultatives, un champ inconnu est ignoré
        Demande sans = MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[1,0,0],\"inconnu\":3}");
        assertNotNull(sans);
        assertNull(sans.face());
        assertEquals(0, sans.corrections());
        assertNull(sans.n());
        assertEquals(new MurRegles.Direction(1, 0, 0), sans.direction());
        // les corrections sont bornées comme celles du lache
        assertEquals(MurRegles.CORRECTIONS_MAX,
                MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[1,0,0],\"c\":2000000000}").corrections());
        // sans direction valable : rien
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"f\":\"S\"}"), "sans direction");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,1]}"), "deux composantes");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,1,0,0]}"), "quatre composantes");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,\"1\",0]}"), "un texte");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":{\"x\":0}}"), "un objet");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,0.1,0]}"), "trop courte");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,3,0]}"), "trop longue");
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"bond\",\"d\":[0,1e400,0]}"), "infinie");
        assertNull(MurRegles.lire("{\"v\":2,\"a\":\"bond\",\"d\":[0,1,0]}"), "autre version");
        // les autres demandes n'ont pas de direction
        assertNull(MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"N\",\"n\":3,\"b\":1}").direction());
        assertEquals(new Demande(Action.ACCROCHE, Face.N, 0, 3), MurRegles.lire("{\"v\":1,\"a\":\"accroche\",\"f\":\"N\",\"n\":3,\"b\":1}"),
                "la raccroche (b = 1) se lit comme une accroche");
        // un bond passe par la cadence : il peut changer l'état
        assertTrue(MurRegles.soumisACadence(d, Face.S, null));
        assertTrue(MurRegles.lire(("{\"v\":1,\"a\":\"bond\",\"f\":\"S\",\"d\":[0.123,-0.456,0.789],\"c\":100000,\"n\":2147483647}")
                .getBytes(StandardCharsets.UTF_8)) != null, "le plus long bond du mod tient sous la taille maximale");
    }

    @Test
    void directionDuBond() {
        MurRegles.Direction vers = new MurRegles.Direction(0, 0.5, Math.sqrt(0.75));
        assertTrue(MurRegles.bondValide(Face.S, vers), "vers l'air de la face sud");
        assertFalse(MurRegles.bondValide(Face.N, vers), "dans le mur de la face nord");
        assertFalse(MurRegles.bondValide(Face.E, vers), "le long de la face est : rien vers l'air");
        // le mod garantit 0,35 vers l'air ; le serveur accepte dès 0,2
        double h = Math.sqrt(1 - 0.21 * 0.21);
        assertTrue(MurRegles.bondValide(Face.E, new MurRegles.Direction(0.21, h, 0)));
        assertFalse(MurRegles.bondValide(Face.E, new MurRegles.Direction(0.19, Math.sqrt(1 - 0.19 * 0.19), 0)));
        assertFalse(MurRegles.bondValide(Face.E, new MurRegles.Direction(2, 0, 0)), "pas unitaire");
        assertFalse(MurRegles.bondValide(null, vers));
        assertFalse(MurRegles.bondValide(Face.S, null));
    }

    @Test
    void porteeDeLaRaccroche() {
        // 16 blocs/s pendant 10 ticks, tolérance 1,3, marge 2 : (0,8 × 10 + chute de 10 ticks ≈ 4,063) × 1,3 + 2
        double chute10 = 4.063344746960006;
        assertEquals((8.0 + chute10) * 1.3 + 2.0, MurRegles.porteeBond(16, 10, 1.3, MurRegles.BOND_MARGE), 1.0e-6);
        assertEquals(2.0, MurRegles.porteeBond(16, 0, 1.3, 2), D, "au départ : la marge seule");
        assertEquals(8.0 + chute10 + 2.0, MurRegles.porteeBond(16, 10, 0.5, 2), 1.0e-6, "une tolérance sous 1 compte pour 1");
        assertEquals(chute10 * 1.3 + 2.0, MurRegles.porteeBond(-5, 10, 1.3, 2), 1.0e-6, "sans vitesse : la chute seule");
        assertEquals(1.6, MurRegles.longueurBond(16), D, "deux ticks de vol");
        assertEquals(0.0, MurRegles.longueurBond(0), D);
        // la fenêtre couvre le vol que joue le mod (40 ticks au plus)
        assertTrue(MurRegles.BOND_FENETRE >= 40);
        // un bond vers le bas le long d'un grand mur : 30 ticks à 16 blocs/s, tolérance 1, passe au-delà de 40 blocs
        assertTrue(MurRegles.porteeBond(16, 30, 1.0, 0) > 40);
    }

    @Test
    void ticksDuBondComptentLeTempsReel() {
        assertEquals(MurRegles.BOND_LATENCE, MurRegles.ticksBond(0, 0));
        assertTrue(MurRegles.porteeBond(16, MurRegles.ticksBond(0, 0), 1.3, 2) >= 4,
                "à-coup réseau : la raccroche à 4 blocs reste acceptée");
        assertTrue(MurRegles.ticksBond(10, 1000) >= 30, "10 TPS : une seconde réelle compte pour 20 ticks, plus la latence");
        assertEquals(MurRegles.BOND_FENETRE, MurRegles.ticksBond(100, 99_999));
        assertEquals(MurRegles.BOND_LATENCE, MurRegles.ticksBond(-5, -100), "valeurs négatives : zéro");
    }

    @Test
    void permisAvecLeBond() {
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":5.6,\"ce\":1,\"vb\":16.0,\"br\":20,\"sa\":1}",
                texte(MurRegles.permis(Permis.accorde(3.2, 5.6, true, 16, 20))));
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":5.6,\"ce\":0,\"d\":1,\"vb\":16.0,\"br\":20,\"sa\":1}",
                texte(MurRegles.permis(Permis.force(3.2, 5.6, 16, 20))));
        assertEquals(texte(MurRegles.permis(Permis.accorde(3.2, 5.6, true))), texte(MurRegles.permis(Permis.accorde(3.2, 5.6, true, 0, 20))),
                "bond fermé : vb et br sont omis (le mod garde Espace pour quitter le mur)");
        assertFalse(Permis.accorde(3.2, 5.6, true, 16, 20).equals(Permis.accorde(3.2, 5.6, true)), "ouvrir le bond renvoie le permis");
        assertFalse(Permis.accorde(3.2, 5.6, true, 16, 20).equals(Permis.accorde(3.2, 5.6, true, 16, 30)), "changer la recharge renvoie le permis");
        assertEquals("{\"v\":1,\"t\":\"refus\",\"m\":\"Pas encore.\",\"a\":\"bond\",\"n\":14}",
                texte(MurRegles.refus("Pas encore.", Action.BOND, 14)));
    }

    @Test
    void reglagesDuBond() {
        Reglages d = Reglages.DEFAUT;
        assertEquals(MurRegles.BOND_VITESSE, d.bondVitesse(), D);
        assertEquals(0.3, d.bondPct(), D);
        assertEquals(20, d.bondRecharge());
        assertEquals(d, new Reglages(true, true, 3.2, 5.6, 0.03, 0.1, 0.2, false, 1.3), "l'ancienne forme prend les défauts du bond");
        Reglages ferme = new Reglages(true, true, 3.2, 5.6, 0.03, 0.1, 0.2, true, 1.3, -1, -2, -3).bornes();
        assertEquals(0, ferme.bondVitesse(), D, "0 ou moins : le bond est fermé");
        assertEquals(0, ferme.bondPct(), D);
        assertEquals(0, ferme.bondRecharge());
        assertEquals(MurRegles.BOND_VITESSE_MIN,
                new Reglages(true, true, 3.2, 5.6, 0.03, 0.1, 0.2, true, 1.3, 1, 0.3, 20).bornes().bondVitesse(), D);
        assertEquals(MurRegles.BOND_VITESSE_MAX,
                new Reglages(true, true, 3.2, 5.6, 0.03, 0.1, 0.2, true, 1.3, 90, 0.3, 20).bornes().bondVitesse(), D);
    }

    @Test
    void bilanDuBond() {
        Compteurs c = new Compteurs();
        c.bonds = 3;
        c.bondsRefuses = 1;
        List<String> l = c.lignes(true, false, null, 0);
        assertTrue(l.contains("Bonds depuis le mur acceptés : 3"), l.toString());
        assertTrue(l.contains("Bonds depuis le mur refusés : 1"));
        for (String ligne : l) assertTrue(ligne.length() <= 64, "ligne trop longue pour le tchat : " + ligne);
    }

    @Test
    void enchainementEtPetitSaut() {
        assertEquals("{\"v\":1,\"t\":\"permis\",\"on\":true,\"vm\":3.2,\"vc\":5.6,\"ce\":1,\"vb\":16.0,\"br\":20,\"bc\":3,\"sa\":1}",
                texte(MurRegles.permis(Permis.accorde(3.2, 5.6, true, 16, 20).enchaine(3))));
        assertEquals(20, Permis.accorde(3.2, 5.6, true, 16, 20).enchaine(50).bc(), "jamais plus que la recharge");
        assertEquals(MurRegles.BOND_ENCHAINE, Reglages.DEFAUT.bondEnchaine());
        Demande d = MurRegles.lire("{\"v\":1,\"a\":\"saut\",\"n\":9}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(Action.SAUT, d.action());
        // un mur plein occupe la colonne z = 0 ; P saute jusqu'à 2,15 de sa face sud (z = 1)
        MurRegles.LecteurBlocs mur = (x, y, z) -> z == 0 ? List.of(new double[] {0, 0, 0, 1, 1, 1}) : List.of();
        assertTrue(MurRegles.murEnSaut(mur, 0.5, 5, 3.15, Face.S), "au plus haut du saut");
        assertFalse(MurRegles.murDeMarche(mur, 0.5, 5, 3.15, Face.S, false), "hors du saut : trop loin");
        assertFalse(MurRegles.murEnSaut(mur, 0.5, 5, 4.5, Face.S), "l'écart reste borné");
    }
}
