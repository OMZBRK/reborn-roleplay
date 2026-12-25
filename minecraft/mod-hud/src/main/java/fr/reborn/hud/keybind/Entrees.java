package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

/**
 * Lecture directe du clavier et de la souris. Minecraft 26.3 est passé de GLFW à <b>SDL 3</b> : GLFW n'est plus livré avec
 * le jeu, et tous les codes ont changé (docs/technique/MIGRATION_26.3.md §2). À retenir :
 * <ul>
 *   <li>une touche est un <b>scancode SDL</b> ({@code InputConstants.KEY_*}) : une <b>position</b>, nommée comme sur un
 *       clavier US, comme l'étaient les codes GLFW — mais plus jamais un caractère ASCII (A = 4, pas 65), et {@code KEY_0}
 *       vient <b>après</b> {@code KEY_9}, {@code KEY_F13} ne suit pas {@code KEY_F12} ;</li>
 *   <li>boutons de souris : gauche 1, molette 2, droit 3 (GLFW : 0, 2, 1) ;</li>
 *   <li>« aucune touche » vaut {@code InputConstants.UNKNOWN} (0). Jamais -1 : {@code KeyMapping.setAll()} lirait le
 *       clavier hors de son tableau, et le jeu planterait à la première prise de la souris.</li>
 * </ul>
 */
public final class Entrees {

    /** La touche des raccourcis (copier, coller, annuler…) : Cmd sur Mac, Ctrl ailleurs, comme dans les champs du jeu. */
    public static final String RACCOURCI = InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? "Cmd" : "Ctrl";

    /** Au-dessus : touches sans caractère (SDLK_SCANCODE_MASK : F1, flèches, Maj…). */
    private static final int SANS_CARACTERE = 1 << 30;

    /**
     * La touche que lit {@code Screen#keyPressed} est-elle rejouée parce qu'on la tient ? {@code KeyEvent} ne le dit pas : posé par
     * {@code mixin/KeyboardMudraMixin} avant chaque lecture.
     */
    public static boolean repetee;

    private Entrees() {}

    /** La touche (scancode) est-elle physiquement enfoncée ? Faux pour « aucune touche ». */
    public static boolean touche(int scancode) {
        return scancode > 0 && InputConstants.isKeyDown(scancode);
    }

    /** Le bouton de souris ({@code InputConstants.MOUSE_BUTTON_*}) est-il physiquement enfoncé ? */
    public static boolean bouton(int bouton) {
        return bouton > 0 && bouton <= 32 && (SDLMouse.SDL_GetMouseState(null, null) & (1 << (bouton - 1))) != 0;
    }

    /** Code du caractère que la touche porte sur le clavier du joueur, sans Maj ({@code KeyEvent.keycode()}). */
    public static int keycode(int scancode) {
        return SDLKeyboard.SDL_GetKeyFromScancode(scancode, (short) 0, false);
    }

    /**
     * Ce qu'affiche la touche sur le clavier du joueur (« a » pour la position US Q en AZERTY), en minuscule ; null si elle
     * ne porte pas de caractère imprimable. Remplace {@code glfwGetKeyName}.
     */
    public static String nom(int scancode) {
        int c = keycode(scancode);
        if (c <= ' ' || c == 127 || c >= SANS_CARACTERE || !Character.isValidCodePoint(c)) return null;
        return Character.toString(c);
    }

    /** La touche des raccourcis ({@link #RACCOURCI}) est-elle enfoncée ? Pour un événement : {@code hasControlDownWithQuirk()}. */
    public static boolean raccourciTenu() {
        return InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY
            ? touche(InputConstants.KEY_LGUI) || touche(InputConstants.KEY_RGUI)
            : touche(InputConstants.KEY_LCONTROL) || touche(InputConstants.KEY_RCONTROL);
    }

    /**
     * Pour les raccourcis à lettre : {@code KEY_A} si la touche porte un « a » sur le clavier du joueur, où qu'elle soit (en
     * AZERTY, la position {@code KEY_A} porte un « q », et Cmd+Q quitte le jeu sur Mac). Les autres touches reviennent telles quelles.
     */
    public static int lettre(int scancode) {
        return lettre(scancode, scancode > 0 ? keycode(scancode) : 0);
    }

    /** Sans SDL, pour les tests : {@code caractere} = ce que porte la touche. */
    static int lettre(int scancode, int caractere) {
        return caractere >= 'a' && caractere <= 'z' ? InputConstants.KEY_A + (caractere - 'a') : scancode;
    }

    /** Événement clavier fabriqué (bancs) : même contenu que celui de {@code SDLEventHandler}. */
    public static KeyEvent evenement(int scancode, int modificateurs) {
        return new KeyEvent(scancode, keycode(scancode), modificateurs);
    }

    /** Position du curseur dans la fenêtre (coordonnées de {@code MouseHandler}, avant l'échelle d'interface). */
    public static void curseur(double[] x, double[] y) {
        try (MemoryStack pile = MemoryStack.stackPush()) {
            FloatBuffer fx = pile.mallocFloat(1), fy = pile.mallocFloat(1);
            SDLMouse.SDL_GetMouseState(fx, fy);
            x[0] = fx.get(0);
            y[0] = fy.get(0);
        }
    }

    /** Pose le curseur dans la fenêtre du jeu. */
    public static void poserCurseur(double x, double y) {
        SDLMouse.SDL_WarpMouseInWindow(Minecraft.getInstance().getWindow().handle(), (float) x, (float) y);
    }

    /** Pixels par point de fenêtre : 2 sur un écran Retina (la souris bouge en points, l'interface compte en pixels), 1 sous Windows. */
    public static double densite() {
        double d = Minecraft.getInstance().getWindow().getPixelDensity();
        return d > 0 ? d : 1;
    }

    /** Cache ou montre le curseur, sans le capturer. */
    public static void montrerCurseur(boolean visible) {
        if (visible) SDLMouse.SDL_ShowCursor();
        else SDLMouse.SDL_HideCursor();
    }
}
