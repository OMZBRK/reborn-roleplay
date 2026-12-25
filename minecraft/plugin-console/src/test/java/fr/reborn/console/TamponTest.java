package fr.reborn.console;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TamponTest {

    private final Tampon tampon = new Tampon(new Masquage(List.of()));

    private void ecrire(String message) {
        tampon.deposer(new Evenement(1L, "INFO", "Test", message, null));
    }

    private List<String> textes() {
        return tampon.depuis(0, Integer.MAX_VALUE).stream().map(Ligne::texte).toList();
    }

    @Test
    void numerotationContinueEtReprise() {
        ecrire("a");
        ecrire("b\nc");
        assertEquals(List.of(1L, 2L, 3L), tampon.depuis(0, 10).stream().map(Ligne::n).toList());
        ecrire("d");
        assertEquals(List.of("c", "d"), tampon.depuis(2, 10).stream().map(Ligne::texte).toList());
        assertEquals(List.of("a", "b"), tampon.depuis(0, 2).stream().map(Ligne::texte).toList());
        assertTrue(tampon.depuis(4, 10).isEmpty());
    }

    @Test
    void borneEtTrouVisible() {
        for (int i = 1; i <= Tampon.LIGNES_GARDEES + 20; i++) ecrire("ligne " + i);
        List<Ligne> gardees = tampon.depuis(0, Integer.MAX_VALUE);
        assertEquals(Tampon.LIGNES_GARDEES, gardees.size());
        assertEquals(21, gardees.getFirst().n());
        assertEquals("ligne 21", gardees.getFirst().texte());
        ecrire("suite");
        assertEquals(Tampon.LIGNES_GARDEES, tampon.depuis(0, Integer.MAX_VALUE).size());
        assertEquals(Tampon.LIGNES_GARDEES + 21, tampon.depuis(0, Integer.MAX_VALUE).getLast().n());
    }

    @Test
    void couleursRetireesAvantLeMasquage() {
        ecrire("\u001B[33mIP §c203.0.§r113.7\u001B[m vue\u0007");
        assertEquals(List.of("IP " + Masquage.IP + " vue "), textes());
    }

    @Test
    void ligneTropLongueCoupee() {
        ecrire("x".repeat(100_000));
        assertEquals(Tampon.LONGUEUR_MAX, textes().getFirst().length());
    }

    @Test
    void pileDAppelsDecoupeeEtBornee() {
        tampon.deposer(new Evenement(1L, "ERROR", "Test", "Raté", new IllegalStateException("password=hunter2")));
        List<String> textes = textes();
        assertEquals("Raté", textes.get(0));
        assertEquals("java.lang.IllegalStateException: password=[masqué]", textes.get(1));
        assertTrue(textes.get(2).contains("at fr.reborn.console.TamponTest"));
        assertTrue(textes.size() <= Tampon.LIGNES_PAR_EVENEMENT + 1);

        ecrire("ligne\n".repeat(1000));
        assertEquals("… 940 lignes de plus au journal du serveur", textes().getLast());
    }
}
