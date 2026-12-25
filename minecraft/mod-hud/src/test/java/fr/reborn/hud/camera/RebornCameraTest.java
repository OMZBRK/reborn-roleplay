package fr.reborn.hud.camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RebornCameraTest {

    @Test
    void laVueNeSuitQuUnVraiRetournement() {
        assertTrue(RebornCamera.retourne(0f, -180f), "Pas de l'ombre : dans le dos de la cible");
        assertTrue(RebornCamera.retourne(-90f, 45f));
        assertFalse(RebornCamera.retourne(0f, 0f));
        assertFalse(RebornCamera.retourne(0f, 25f), "le joueur tournait pendant l'aller-retour");
        assertFalse(RebornCamera.retourne(179f, -179f), "deux degrés, de part et d'autre du sud");
        assertFalse(RebornCamera.retourne(725f, 10f), "un cap jamais ramené entre −180 et 180");
    }
}
