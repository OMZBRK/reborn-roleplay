package fr.reborn.hud.ui;

import net.minecraft.client.Minecraft;

/**
 * Fenêtre du jeu en pixels écran, pour les boîtes d'éléments mesurées en pixels puis ramenées en GUI (OST, qui parle,
 * rappels de touches). Sans client ouvert (tests), c'est la taille GUI donnée, à l'échelle 1.
 *
 * @param gs échelle d'interface du joueur
 * @param k0 échelle des distances ({@link TexteRaster#kHud()} / 2)
 */
public record Fenetre(int largeur, int hauteur, int gs, double k0) {

    public static Fenetre lire(int largeurGui, int hauteurGui) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return new Fenetre(largeurGui, hauteurGui, 1, 1.0);
        var w = mc.getWindow();
        return new Fenetre(w.getWidth(), w.getHeight(), Math.max(1, w.getGuiScale()), TexteRaster.kHud() / 2.0);
    }
}
