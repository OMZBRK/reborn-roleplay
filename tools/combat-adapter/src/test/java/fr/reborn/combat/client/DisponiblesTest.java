package fr.reborn.combat.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisponiblesTest {

    @BeforeEach
    void sansTiers() { Disponibles.livrer("3 4 7\n"); }

    /** Ce que donne la boucle du mod, avec la borne de son jar. */
    private static List<Integer> parcourus(int nb) {
        List<Integer> l = new ArrayList<>();
        for (int s = Disponibles.premier(); s < nb; s = Disponibles.suivant(s)) l.add(s);
        return l;
    }

    /** Partout sur l'anneau, la souris et la couleur désignent le même style, et chaque carte est dans sa part. */
    private static void roueJuste(List<Integer> styles) {
        assertEquals(0, Disponibles.cible(3, -4), "au centre : hors combat");
        for (int d = 0; d < 360; d++) {
            double a = Math.toRadians(d + 0.3);
            assertEquals(Disponibles.secteur(a), Disponibles.cible(Math.sin(a) * 60, -Math.cos(a) * 60), d + "°");
            assertTrue(styles.contains(Disponibles.secteur(a)), d + "°");
        }
        for (int s : styles) {
            double a = Disponibles.angle(s);
            assertEquals(s, Disponibles.cible(Math.sin(a) * 60, -Math.cos(a) * 60), "carte du style " + s);
        }
    }

    @Test
    void laToucheCiteeEstCelleDuJoueur() {
        String choisir = "Choisis d'abord un style (touche L)", apercu = "passe en mode combat (L) pour le voir.";
        assertTrue(Disponibles.citeTouche(choisir) && Disponibles.citeTouche(apercu));
        assertFalse(Disponibles.citeTouche("Clic droit / C : garde"));
        assertEquals("Choisis d'abord un style (touche F6)", Disponibles.touche(choisir, "F6"));
        assertEquals("passe en mode combat (Souris 4) pour le voir.", Disponibles.touche(apercu, "Souris 4"));
        assertEquals("passe en mode combat pour le voir.", Disponibles.touche(apercu, ""));
        assertEquals("Choisis d'abord un style", Disponibles.touche(choisir, ""));
    }

    @Test
    void unStyleSansFichiersVautHorsCombat() {
        int[] attendu = {0, 0, 0, 3, 4, 0, 0, 7, 0};
        for (int s = 0; s < attendu.length; s++) assertEquals(attendu[s], Disponibles.style(s), "style " + s);
        assertEquals(0, Disponibles.style(255));
    }

    @Test
    void laRoueTournePourTousLesNombresDeStyles() {
        for (String l : List.of("3", "3 4", "3 4 7", "3 4 7 9", "1 2 3 4 5 6", "1 2 3 4 5 6 7", "1 2 3 4 5 6 7 8 9 10 11 12")) {
            Disponibles.livrer(l);
            List<Integer> styles = List.of(l.split(" ")).stream().map(Integer::valueOf).toList();
            assertEquals(styles, parcourus(13), l);
            roueJuste(styles);
        }
    }

    @Test
    void septStylesGardentLaRoueDuDeveloppeur() {
        Disponibles.livrer("1 2 3 4 5 6 7");
        for (int s = 1; s <= 7; s++) assertEquals(2 * Math.PI * (s - 1) / 7, Disponibles.angle(s), 1e-9);
    }

    @Test
    void leServeurFermeUnStylePuisLeRouvre() {
        assertFalse(Disponibles.message(new byte[] {60, 1, 7}));
        assertEquals(List.of(3, 4), parcourus(8));
        roueJuste(List.of(3, 4));
        assertEquals(0, Disponibles.dernier(7), "la touche de combat ne le reprend plus");
        assertEquals(7, Disponibles.style(7), "les autres joueurs le portent toujours à l'écran");
        assertFalse(Disponibles.message(new byte[] {60, 0}));
        assertEquals(List.of(3, 4, 7), parcourus(8));
        assertTrue(Disponibles.message(new byte[] {3, 1, 7}), "les messages du moteur passent");
        assertFalse(Disponibles.message(new byte[] {60, 9, 3}), "nombre faux : on lit ce qui est là");
        assertEquals(List.of(4, 7), parcourus(8));
    }

    @Test
    void lesNouvellesTechniquesSontToutesConnuesDAbord() {
        Set<String> connues = new HashSet<>(Set.of("dash_y"));
        assertEquals(List.of("juken_64", "juken_kaiten"), List.copyOf(Disponibles.nouvelles(Set.of("juken_kaiten", "dash_y", "juken_64"), connues)));
        assertEquals(Set.of("dash_y", "juken_kaiten", "juken_64"), connues);
        assertEquals(Set.of(), Disponibles.nouvelles(Set.of("dash_y"), connues));
    }

    @Test
    void toutFermeNeCassePasLaRoue() {
        Disponibles.message(new byte[] {60, 3, 3, 4, 7});
        assertEquals(List.of(), parcourus(8));
        assertEquals(0, Disponibles.secteur(1.2));
        assertEquals(0, Disponibles.cible(40, 40));
    }
}
