package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.sdl.SDLScancode;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nom court d'une touche pour les rappels du bas-droite (lot 2, brief §4.3, maquette c3) : « Clic G », « Clic D »,
 * « Clic M », « Souris 4 », « Maj », « Ctrl », « Alt », « Alt Gr », « Espace », « Entrée », « Retour », « Tab »,
 * « Échap », « Pav 1 », « F7 »… ; une touche imprimable s'affiche telle que le clavier du joueur la nomme (en AZERTY,
 * Animations = « ; », MOD_HUD §2) ; une touche non liée n'a pas de nom (la ligne se masque). Les boutons de la souris
 * et la barre d'espace ont un pictogramme (case de 22 px, LISEZMOI v2).
 *
 * <p>Chaque ligne garde un {@link Nom} : il ne se recalcule que si la liaison change ({@link KeyMapping#saveString()},
 * le nom interne de la touche, est le même objet tant qu'elle ne change pas) — rien n'est alloué à chaque image. Les
 * six copies de {@code touche(KeyMapping)} des invites (duel, faction, radio…) ne sont pas reprises ici (hors lot).
 */
public final class NomTouche {

    /** Clavier Apple : Option et Cmd, pas Alt et Win. */
    private static final boolean MAC = net.minecraft.client.input.InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY;

    /** Contenu de la case : du texte, ou un pictogramme (souris : bouton gauche, droit, molette ; barre d'espace). */
    public static final int TEXTE = 0, SOURIS_G = 1, SOURIS_D = 2, SOURIS_M = 3, ESPACE = 4;

    /** Banc : nom imposé d'une touche ({@code saveString} → nom affiché), ex. « ; » d'un clavier AZERTY. */
    public static final Map<String, String> DEBUG_NOMS = new ConcurrentHashMap<>();
    /** Génération des noms : {@link #invalider()} fait tout recalculer (banc, changement de disposition). */
    private static int generation;

    private NomTouche() {}

    /** Oublie les noms calculés (le banc vient de changer {@link #DEBUG_NOMS}). */
    public static void invalider() { generation++; }

    /** Nom d'une liaison, gardé par la ligne qui l'affiche. */
    public static final class Nom {
        private String vu;
        private int gen = -1;
        private String texte;
        private int picto;

        /** Relit la liaison (sans rien allouer si elle n'a pas changé) ; faux si elle est absente ou non liée. */
        public boolean lire(KeyMapping km) {
            if (km == null || km.isUnbound()) return false;
            String s = km.saveString();
            if (s != vu || gen != generation) {
                vu = s;
                gen = generation;
                calculer(km, this);
            }
            return texte != null;
        }

        /** Nom affiché (« H », « Maj », « Clic M »…). */
        public String texte() { return texte; }

        /** {@link #TEXTE} ou le pictogramme de la case. */
        public int picto() { return picto; }
    }

    private static void calculer(KeyMapping km, Nom n) {
        n.picto = TEXTE;
        InputConstants.Key k = KeyMappingHelper.getBoundKeyOf(km);
        String impose = DEBUG_NOMS.get(k.getName());
        if (impose != null) {
            n.texte = impose;
            return;
        }
        int v = k.getValue();
        if (k.getType() == InputConstants.Type.MOUSE) {
            switch (v) {
                case InputConstants.MOUSE_BUTTON_LEFT -> { n.texte = "Clic G"; n.picto = SOURIS_G; }
                case InputConstants.MOUSE_BUTTON_RIGHT -> { n.texte = "Clic D"; n.picto = SOURIS_D; }
                case InputConstants.MOUSE_BUTTON_MIDDLE -> { n.texte = "Clic M"; n.picto = SOURIS_M; }
                default -> n.texte = "Souris " + v;
            }
            return;
        }
        String special = k.getType() == InputConstants.Type.KEYBOARD ? special(v) : null;
        if (special != null) {
            n.texte = special;
            if (v == InputConstants.KEY_SPACE) n.picto = ESPACE;
            return;
        }
        // imprimable : le nom que le clavier du joueur lui donne (comme les Commandes de Minecraft)
        String s = km.getTranslatedKeyMessage().getString();
        n.texte = s == null || s.isBlank() ? "?" : s.toUpperCase(Locale.ROOT);
    }

    /** Touches nommées en français court ; null pour une touche imprimable. */
    private static String special(int v) {
        // scancodes SDL : F13 ne suit pas F12, et le 0 du pavé vient après le 9
        if (v >= InputConstants.KEY_F1 && v <= InputConstants.KEY_F12) return "F" + (v - InputConstants.KEY_F1 + 1);
        if (v >= InputConstants.KEY_F13 && v <= InputConstants.KEY_F24) return "F" + (v - InputConstants.KEY_F13 + 13);
        if (v >= InputConstants.KEY_NUMPAD1 && v <= InputConstants.KEY_NUMPAD9) return "Pav " + (v - InputConstants.KEY_NUMPAD1 + 1);
        if (v == InputConstants.KEY_NUMPAD0) return "Pav 0";
        return switch (v) {
            case InputConstants.KEY_SPACE -> "Espace";
            case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> "Maj";
            case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> "Ctrl";
            case InputConstants.KEY_LALT -> MAC ? "Option" : "Alt";
            case InputConstants.KEY_RALT -> MAC ? "Option" : "Alt Gr";
            case InputConstants.KEY_LGUI, InputConstants.KEY_RGUI -> MAC ? "Cmd" : "Win";
            case InputConstants.KEY_RETURN -> "Entrée";
            case InputConstants.KEY_BACKSPACE -> "Retour";
            case InputConstants.KEY_TAB -> "Tab";
            case InputConstants.KEY_ESCAPE -> "Échap";
            case InputConstants.KEY_UP -> "Haut";
            case InputConstants.KEY_DOWN -> "Bas";
            case InputConstants.KEY_LEFT -> "Gauche";
            case InputConstants.KEY_RIGHT -> "Droite";
            case InputConstants.KEY_INSERT -> "Inser";
            case InputConstants.KEY_DELETE -> "Suppr";
            case InputConstants.KEY_HOME -> "Début";
            case InputConstants.KEY_END -> "Fin";
            case InputConstants.KEY_PAGEUP -> "Pg préc";
            case InputConstants.KEY_PAGEDOWN -> "Pg suiv";
            case InputConstants.KEY_CAPSLOCK -> "Verr Maj";
            case InputConstants.KEY_NUMLOCK -> "Verr Num";
            case InputConstants.KEY_SCROLLLOCK -> "Arrêt défil";
            case InputConstants.KEY_PRINTSCREEN -> "Impr";
            case InputConstants.KEY_PAUSE -> "Pause";
            case SDLScancode.SDL_SCANCODE_APPLICATION -> "Menu";
            case SDLScancode.SDL_SCANCODE_KP_PERIOD -> "Pav ,";
            case SDLScancode.SDL_SCANCODE_KP_DIVIDE -> "Pav /";
            case InputConstants.KEY_MULTIPLY -> "Pav *";
            case SDLScancode.SDL_SCANCODE_KP_MINUS -> "Pav -";
            case InputConstants.KEY_ADD -> "Pav +";
            case InputConstants.KEY_NUMPADENTER -> "Pav Entrée";
            case InputConstants.KEY_NUMPADEQUALS -> "Pav =";
            default -> null;
        };
    }
}
