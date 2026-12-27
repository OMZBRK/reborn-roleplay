package fr.reborn.affinite.scene;

import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;

/**
 * Ce que le joueur demande à son PC, lu dans ses propres réglages : l'option « Particules » et le préréglage graphique, ceux que posent
 * les qualités « Petit PC » et « Rapide » de reborn-hud. L'épreuve se joue pareil partout, seuls les à-côtés s'allègent.
 */
public final class Qualite {

    private static boolean reduite, minimale;

    private Qualite() {}

    /** Une fois par tic : un changement d'option se voit tout de suite. */
    public static void relire(Minecraft mc) {
        ParticleStatus p = mc.options.particles().get();
        minimale = p == ParticleStatus.MINIMAL;
        reduite = p != ParticleStatus.ALL || mc.options.graphicsPreset().get() == GraphicsPreset.FAST;
    }

    /** « Petit PC » ou « Rapide » : ni filtre d'écran, ni manteau de chakra chez les autres. */
    public static boolean reduite() { return reduite; }

    /* Le manteau de chakra du combat couvre presque tout l'écran, vu d'aussi près. Sur une puce intégrée il coûte à lui seul 16 ms par
       image en 1920 x 1080 : on le pèse pendant qu'il se dessine, et une aura légère prend sa place si le jeu ne suit pas. */

    /** Moins de 45 images par seconde pendant ce temps, manteau compris : c'est trop. */
    private static final float LENTE = 22, PATIENCE = 0.7f;

    private static long derniere;
    private static float duree, peine, manteau = 1;
    private static boolean porte, tropLourd;

    /** À chaque image dessinée. */
    static void image(Minecraft mc) {
        long ns = System.nanoTime();
        float ms = Math.min(200, (ns - derniere) / 1e6f);
        derniere = ns;
        // Une image isolée (chargement, ouverture d'un écran) ne dit rien : c'est l'allure qui compte.
        duree += (Math.min(ms, 60) - duree) * 0.12f;
        int limite = mc.getFramerateLimitTracker().getFramerateLimit();
        boolean lent = porte && duree > Math.max(LENTE, 1250f / Math.max(1, limite));
        porte = false;
        peine = lent ? peine + ms / 1000 : Math.max(0, peine - ms / 1000);
        if (peine > PATIENCE) tropLourd = true;
        manteau = Math.clamp(manteau + (reduite || tropLourd ? -ms : ms) / 450, 0, 1);
    }

    /** De 1, le manteau du combat, à 0, l'aura légère. */
    static float manteau() { return manteau; }

    static void porter() { porte = true; }

    /** Nouvelle partie : on lui redonne sa chance. */
    static void oublier() { tropLourd = false; }

    /** Au plus tant de particules à la fois, tous élèves confondus. */
    static int plafond() { return minimale ? 120 : reduite ? 300 : 700; }

    /** Quelle part des particules d'ambiance on garde. */
    static float ambiance() { return minimale ? 0.2f : reduite ? 0.5f : 1; }
}
