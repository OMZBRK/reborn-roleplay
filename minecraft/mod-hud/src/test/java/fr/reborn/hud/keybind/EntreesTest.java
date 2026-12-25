package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Raccourcis à lettre : la lettre écrite sur la touche, pas sa position sur un clavier américain. */
class EntreesTest {

    @Test
    void lesLettresSeSuiventDansLesCodesSdl() {
        assertEquals(25, InputConstants.KEY_Z - InputConstants.KEY_A);
        assertEquals(InputConstants.KEY_M, Entrees.lettre(InputConstants.KEY_M, 'm'));
    }

    @Test
    void azertyLaTouchePorteSaLettre() {
        assertEquals(InputConstants.KEY_A, Entrees.lettre(InputConstants.KEY_Q, 'a'));   // Cmd+A, pas Cmd+Q
        assertEquals(InputConstants.KEY_Q, Entrees.lettre(InputConstants.KEY_A, 'q'));
        assertEquals(InputConstants.KEY_Z, Entrees.lettre(InputConstants.KEY_W, 'z'));
        assertEquals(InputConstants.KEY_M, Entrees.lettre(InputConstants.KEY_SEMICOLON, 'm'));
    }

    @Test
    void lesAutresTouchesNeChangentPas() {
        assertEquals(InputConstants.KEY_RETURN, Entrees.lettre(InputConstants.KEY_RETURN, '\r'));
        assertEquals(InputConstants.KEY_LEFT, Entrees.lettre(InputConstants.KEY_LEFT, (1 << 30) | InputConstants.KEY_LEFT));
        assertEquals(InputConstants.KEY_1, Entrees.lettre(InputConstants.KEY_1, '&'));
        assertEquals(0, Entrees.lettre(0, 0));
    }
}
