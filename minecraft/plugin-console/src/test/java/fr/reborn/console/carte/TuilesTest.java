package fr.reborn.console.carte;

import fr.reborn.console.carte.Tuile.Cle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Découpage en tuiles, image et disque. */
class TuilesTest {

    private static final int ROUGE = 0xFFB02020;
    private static final int VERT = 0xFF20B020;

    @TempDir
    Path racine;
    private Tuiles tuiles;

    @BeforeEach
    void ouvrir() throws IOException {
        tuiles = new Tuiles(racine);
        tuiles.charger(0);
    }

    static int[] uni(int couleur) {
        int[] p = new int[256];
        Arrays.fill(p, couleur);
        return p;
    }

    private Tuile surLeDisque(String fichier) throws IOException {
        return Tuile.lire(Files.readAllBytes(racine.resolve(fichier)));
    }

    // ── Découpage ─────────────────────────────────────────────────────────

    @Test
    void morceauDansSaTuile() {
        assertEquals(new Cle("world", 0, 0), new Morceau("world", 15, 0).tuile());
        assertEquals(new Cle("world", 1, -1), new Morceau("world", 16, -1).tuile());
        assertEquals(new Cle("world", -1, -2), new Morceau("world", -16, -17).tuile());
    }

    @Test
    void placeDansLImageCoordonneesNegatives() {
        Tuile t = new Tuile();
        // Le terrain (-1, -16) : dernier à l'est, premier au nord de la tuile (-1, -1).
        int[] morceau = uni(ROUGE);
        morceau[0] = VERT;
        assertTrue(t.poser(new Morceau("world", -1, -16), morceau));
        assertEquals(VERT, t.pixel(240, 0));
        assertEquals(ROUGE, t.pixel(255, 15));
        assertEquals(0, t.pixel(239, 0));
        assertEquals(0, t.pixel(240, 16));
    }

    @Test
    void zoneDecoupeeNordDAbord() {
        Zone zone = new Zone("world", -8, 8, 64);
        List<Morceau> m = morceaux(zone);
        assertEquals(81, zone.total());
        // De -72 à 56 et de -56 à 72 : 9 terrains de chaque côté.
        assertEquals(81, m.size());
        assertEquals(new Morceau("world", -5, -4), m.getFirst());
        assertEquals(new Morceau("world", 3, 4), m.getLast());
        // Tuile par tuile, et jamais un morceau avant son voisin du nord.
        assertEquals(4, 1 + IntStream.range(1, 81)
                .filter(i -> !m.get(i).tuile().equals(m.get(i - 1).tuile())).count());
        for (Morceau x : m) assertTrue(!m.contains(x.nord()) || m.indexOf(x.nord()) < m.indexOf(x));
    }

    /** Le plus grand dessin se découpe tuile par tuile : jamais ses 16 641 terrains à la fois sur le fil principal. */
    @Test
    void grandeZoneTuileParTuile() {
        Zone zone = new Zone("world", -100, 77, Zone.RAYON_MAX);
        assertTrue(zone.tuiles("world").size() <= 81);
        for (Cle t : zone.tuiles("world")) assertTrue(zone.morceaux(t).size() <= 256);
        List<Morceau> tous = morceaux(zone);
        assertEquals(129 * 129, zone.total());
        assertEquals(zone.total(), Set.copyOf(tous).size());
        assertEquals(tous.stream().sorted(Morceau.ORDRE).toList(), tous);
    }

    private static List<Morceau> morceaux(Zone zone) {
        return zone.tuiles("world").stream().flatMap(t -> zone.morceaux(t).stream()).toList();
    }

    // ── Image ─────────────────────────────────────────────────────────────

    @Test
    void pngFideleEtTransparentLaOuRienNEstDessine() throws IOException {
        Tuile t = new Tuile();
        t.poser(new Morceau("world", 0, 0), uni(ROUGE));
        Tuile relue = Tuile.lire(t.png());
        assertEquals(ROUGE, relue.pixel(3, 3));
        assertEquals(0, relue.pixel(16, 0));
        assertFalse(relue.poser(new Morceau("world", 0, 0), uni(ROUGE)), "rien n'a changé");
    }

    @Test
    void laPireTuileTientSousLePlafond() throws IOException {
        Random hasard = new Random(1);
        Tuile t = new Tuile();
        for (int i = 0; i < 256; i++) {
            t.poser(new Morceau("world", i & 15, i >> 4), hasard.ints(256).map(p -> p | 0xFF << 24).toArray());
        }
        assertTrue(t.png().length <= Tuiles.PNG_MAX, t.png().length + " octets");
    }

    // ── Disque ────────────────────────────────────────────────────────────

    @Test
    void uneTuileExistanteSeComplete() throws IOException {
        tuiles.poser(new Morceau("world", -1, 0), uni(ROUGE), 0);
        tuiles.ecrire();
        // Après un redémarrage, un autre morceau de la même tuile.
        ouvrir();
        tuiles.poser(new Morceau("world", -2, 0), uni(VERT), 0);
        tuiles.ecrire();
        Tuile t = surLeDisque("world/-1_0.png");
        assertEquals(ROUGE, t.pixel(255, 0));
        assertEquals(VERT, t.pixel(239, 0));
        assertEquals(0, t.pixel(0, 0));
        try (Stream<Path> f = Files.list(racine.resolve("world"))) {
            assertEquals(List.of("-1_0.envoi", "-1_0.png"), f.map(p -> p.getFileName().toString()).sorted().toList());
        }
    }

    @Test
    void uneTuileAbimeeRepartDeZero() throws IOException {
        Files.createDirectories(racine.resolve("world"));
        Files.writeString(racine.resolve("world/0_0.png"), "pas une image");
        ouvrir();
        tuiles.poser(new Morceau("world", 0, 0), uni(ROUGE), 0);
        tuiles.ecrire();
        assertEquals(ROUGE, surLeDisque("world/0_0.png").pixel(0, 0));
    }

    /** Seules les tuiles changées partent, au repos, et un redémarrage n'oublie pas celles qui attendaient. */
    @Test
    void fileDEnvoi() throws IOException {
        Cle a = new Cle("world", 0, 0), b = new Cle("world", 1, 0);
        tuiles.poser(new Morceau("world", 0, 0), uni(ROUGE), 0);
        tuiles.poser(new Morceau("world", 16, 0), uni(ROUGE), 1);
        tuiles.poser(new Morceau("world", 1, 0), uni(ROUGE), 2);
        tuiles.ecrire();
        assertEquals(2, tuiles.attente());
        assertNull(tuiles.prete(Tuiles.REPOS_NS), "a a été retouchée depuis, b pas encore au repos");
        assertEquals(b, tuiles.prete(Tuiles.REPOS_NS + 1));
        tuiles.retirer(b);
        assertNull(tuiles.prete(Tuiles.REPOS_NS + 1));

        ouvrir();
        assertEquals(1, tuiles.attente());
        assertEquals(a, tuiles.prete(Tuiles.REPOS_NS));
        assertArrayEquals(Files.readAllBytes(racine.resolve("world/0_0.png")), tuiles.png(a));
        tuiles.retirer(a);
        tuiles.poser(new Morceau("world", 0, 0), uni(ROUGE), 9);
        assertEquals(0, tuiles.attente(), "mêmes pixels : rien à renvoyer");
        assertNull(tuiles.png(new Cle("world", 7, 7)));
    }

    /** L'ordre « dessiner » : l'API a pu perdre des images que le serveur a toujours. */
    @Test
    void renvoyerMemeInchangees() throws IOException {
        Cle a = new Cle("world", 0, 0);
        tuiles.poser(new Morceau("world", 0, 0), uni(ROUGE), 0);
        tuiles.ecrire();
        tuiles.retirer(a);
        tuiles.renvoyer(List.of(a, new Cle("world", 1, 0)), 5);
        assertEquals(1, tuiles.attente(), "une tuile jamais dessinée n'a rien à envoyer");
        assertEquals(a, tuiles.prete(5 + Tuiles.REPOS_NS));
        ouvrir();
        assertEquals(1, tuiles.attente(), "un redémarrage ne l'oublie pas");
    }

    @Test
    void auPlusDeuxMilleTuiles() throws IOException {
        Files.createDirectories(racine.resolve("world"));
        for (int i = 0; i < Tuiles.MAX - 1; i++) Files.createFile(racine.resolve("world/" + i + "_-3.png"));
        ouvrir();
        List<Cle> zone = new ArrayList<>(List.of(new Cle("world", 5, -3), new Cle("nether", 0, 0)));
        assertTrue(tuiles.place(zone));
        zone.add(new Cle("nether", 0, 1));
        assertFalse(tuiles.place(zone));

        tuiles.poser(new Morceau("nether", 0, 0), uni(ROUGE), 0);
        tuiles.poser(new Morceau("nether", 0, 16), uni(ROUGE), 0);
        assertEquals(1, tuiles.attente(), "la deuxième est de trop");
        assertTrue(tuiles.place(List.of(new Cle("nether", 0, 0))), "une tuile connue se redessine toujours");
    }

    /** Peu de tuiles en mémoire : la plus ancienne va sur le disque, sans rien perdre. */
    @Test
    void beaucoupDeTuilesALaSuite() throws IOException {
        for (int i = 0; i < 3 * Tuiles.OUVERTES_MAX; i++) tuiles.poser(new Morceau("world", 16 * i, 0), uni(ROUGE), 0);
        for (int i = 0; i < 3 * Tuiles.OUVERTES_MAX; i++) tuiles.poser(new Morceau("world", 16 * i + 1, 0), uni(VERT), 0);
        tuiles.ecrire();
        for (int i = 0; i < 3 * Tuiles.OUVERTES_MAX; i++) {
            Tuile t = surLeDisque("world/" + i + "_0.png");
            assertEquals(ROUGE, t.pixel(0, 0));
            assertEquals(VERT, t.pixel(16, 0));
        }
    }

    @Test
    void unNomDeMondeNeSortPasDuDossier() throws IOException {
        tuiles.poser(new Morceau("../maps/île 1", 0, 0), uni(ROUGE), 0);
        tuiles.ecrire();
        try (Stream<Path> f = Files.list(racine)) {
            assertEquals(1, f.count());
        }
        ouvrir();
        assertEquals(new Cle("../maps/île 1", 0, 0), tuiles.prete(Tuiles.REPOS_NS));
    }
}
