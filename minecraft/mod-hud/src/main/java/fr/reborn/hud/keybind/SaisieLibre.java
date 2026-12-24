package fr.reborn.hud.keybind;

/**
 * Écran qui reçoit lui-même les caractères tapés ({@code charTyped}) sans passer par un champ {@code EditBox} du jeu.
 *
 * <p>Depuis 26.3 (SDL), le clavier n'envoie de caractères que lorsque la saisie de texte est ouverte, et seuls les champs
 * du jeu l'ouvrent, quand ils prennent le focus. Pour ces écrans, elle est ouverte à l'affichage et le reste quand un de
 * leurs {@code EditBox} perd le focus ({@code GuiSaisieLibreMixin}, {@code TextInputManagerMixin}) : le même comportement
 * qu'en 26.2. Un nouvel écran avec un champ dessiné à la main doit porter cette interface, sinon il reste muet.
 */
public interface SaisieLibre {}
