package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Migration 2 des touches de combat (24/12) : la recharge quitte X pour V, les réglages de la voix passent de V à F10, garde
 * et esquive cèdent une touche qui sert à autre chose.
 */
class TouchesArmesTest {

    private static final int V = InputConstants.KEY_V, X = InputConstants.KEY_X, F10 = InputConstants.KEY_F10, AUCUNE = -1;

    private static final IntFunction<String> QWERTY = TouchesMigration::nomUs;
    /** Les lettres qui bougent entre QWERTY et AZERTY : ni X, ni V. */
    private static final IntFunction<String> AZERTY = clavier(Map.of(InputConstants.KEY_Q, "a", InputConstants.KEY_A, "q",
        InputConstants.KEY_W, "z", InputConstants.KEY_Z, "w", InputConstants.KEY_SEMICOLON, "m", InputConstants.KEY_M, ","));
    /** BÉPO : « v » est sur la position US U, « x » sur US C, et la position US V affiche un point... */
    private static final IntFunction<String> BEPO = clavier(Map.of(InputConstants.KEY_U, "v", InputConstants.KEY_C, "x",
        InputConstants.KEY_X, "y", InputConstants.KEY_V, "."));

    private static IntFunction<String> clavier(Map<Integer, String> differences) {
        return k -> differences.getOrDefault(k, TouchesMigration.nomUs(k));
    }

    private static Integer recharge(int actuelle, int defaut, int course, IntFunction<String> nom, Integer... prises) {
        return TouchesArmes.cibleRecharge(actuelle, defaut, course, nom, Set.of(prises)::contains);
    }

    /** Joueur déjà en version 1 : X est écrit dans son options.txt, que le mod livré ait X ou V par défaut. */
    @Test
    void lAncienDefautPasseSurV() {
        assertEquals(V, recharge(X, V, X, QWERTY));
        assertEquals(V, recharge(X, X, X, QWERTY));
        assertEquals(V, recharge(X, V, X, AZERTY));
    }

    /** La version 1 avait posé la recharge sur la touche donnée à la course de chakra : elle la quitte aussi. */
    @Test
    void laToucheDeLaCourseEstRendue() {
        assertEquals(V, recharge(InputConstants.KEY_K, V, InputConstants.KEY_K, AZERTY));
        assertEquals(V, recharge(X, V, InputConstants.KEY_K, AZERTY));
    }

    @Test
    void uneToucheChoisieNeBougePas() {
        assertNull(recharge(InputConstants.KEY_K, V, X, AZERTY));
        assertNull(recharge(InputConstants.KEY_K, X, X, AZERTY, V));
        assertNull(recharge(V, X, X, AZERTY), "mise sur V par le joueur, mod encore sur X");
        assertNull(recharge(AUCUNE, V, X, AZERTY), "sans touche : le joueur l'a voulu (migrer rend avant celle que la version 1 a retirée)");
        assertNull(recharge(AUCUNE, V, AUCUNE, AZERTY));
    }

    @Test
    void dejaSurVRienAChanger() {
        assertNull(recharge(V, V, X, QWERTY));
        assertNull(recharge(V, V, X, AZERTY));
    }

    /** V choisie par le joueur pour autre chose : on ne la lui prend pas, la recharge reste sans touche. */
    @Test
    void vPriseParLeJoueur() {
        assertEquals(AUCUNE, recharge(X, V, X, AZERTY, V));
        assertEquals(AUCUNE, recharge(V, V, X, AZERTY, V));
    }

    /** Ailleurs qu'en AZERTY ou QWERTY : la touche qui affiche « v », pas la position. */
    @Test
    void lettreAffichee() {
        int u = InputConstants.KEY_U, c = InputConstants.KEY_C;
        assertEquals(u, recharge(V, V, c, BEPO));
        assertEquals(u, recharge(X, V, c, BEPO), "ancien défaut");
        assertEquals(u, recharge(c, V, c, BEPO), "sur la course de chakra");
        assertEquals(AUCUNE, recharge(V, V, c, BEPO, u));
    }

    @Test
    void lesReglagesDeLaVoixPassentSurF10() {
        assertEquals(F10, TouchesArmes.cibleVoix(V, k -> false));
        assertEquals(AUCUNE, TouchesArmes.cibleVoix(V, k -> k == F10));
        assertNull(TouchesArmes.cibleVoix(InputConstants.KEY_K, k -> false), "choisie par le joueur");
        assertNull(TouchesArmes.cibleVoix(AUCUNE, k -> false));
    }

    /** S'accroupir sur C : la garde n'a plus de touche, le clic droit garde. Une souris (code négatif) cède pareil. */
    @Test
    void laGardeCedeLaToucheDuJoueur() {
        int c = InputConstants.KEY_C, souris4 = TouchesMigration.code(InputConstants.Type.MOUSE.getOrCreate(3));
        assertEquals(AUCUNE, TouchesArmes.cibleDefense(c, c, k -> k == c));
        assertNull(TouchesArmes.cibleDefense(souris4, c, k -> k == souris4), "choisie par le joueur : elle reste");
        assertNull(TouchesArmes.cibleDefense(c, c, k -> false), "libre : elle reste");
        assertNull(TouchesArmes.cibleDefense(AUCUNE, c, k -> true), "déjà sans touche");
    }

    @Test
    void lAvisDitCeQuiGarde() {
        assertEquals(new TouchesConflits.Avis("C te sert à t'accroupir", "garde au clic droit"),
            TouchesConflits.avisGarde("C", true, "S'accroupir", "au clic droit"));
        assertEquals(new TouchesConflits.Avis("C sert à « Zoom »", "garde au clic droit"),
            TouchesConflits.avisGarde("C", false, "Zoom", "au clic droit"));
        assertEquals("Garde n'a pas de touche", TouchesConflits.avisGarde("C", false, null, "au clic droit").gras());
        assertEquals("choisis-la dans Paramètres, Commandes", TouchesConflits.avisGarde("C", true, "S'accroupir", null).texte());
    }
}
