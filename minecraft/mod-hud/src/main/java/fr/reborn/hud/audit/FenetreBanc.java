package fr.reborn.hud.audit;

import net.minecraft.client.Minecraft;

/**
 * Taille de la fenêtre dans les bancs de captures. Depuis 26.3, {@code Window.setWindowed} change la taille du rendu
 * aussitôt, mais l'échelle d'interface n'est recalculée qu'à l'événement suivant de la fenêtre : entre les deux, une
 * découpe tombe hors du rendu et {@code renderpearl} arrête le jeu (« Scissor size must be >0 »). On recalcule tout de
 * suite.
 */
public final class FenetreBanc {

    private FenetreBanc() {}

    public static void taille(Minecraft mc, int largeur, int hauteur) {
        mc.getWindow().setWindowed(largeur, hauteur);
        mc.framebufferSizeChanged();
    }
}
