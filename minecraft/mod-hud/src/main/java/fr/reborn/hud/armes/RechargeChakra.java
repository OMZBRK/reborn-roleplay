package fr.reborn.hud.armes;

import fr.reborn.hud.animation.NarutoRun;
import fr.reborn.hud.keybind.TouchesArmes;
import net.minecraft.client.Minecraft;

/**
 * La touche de recharge du chakra (V, maintenue), style pris ou non : l'unique source de ce que le serveur reçoit. Le même
 * message du mod, qui ne partirait qu'avec un style, est retenu ({@code mixin/armes/EnvoiArmesMixin}). Le serveur décide du
 * reste : immobile, au sol, pas de coup en cours, réserve pas déjà pleine.
 *
 * <p>Un appui pendant la course de chakra l'arrête et recharge aussitôt. La course lancée touche tenue coupe la recharge :
 * il faut relâcher puis rappuyer.
 */
public final class RechargeChakra {

    /** Banc ({@code audit/ArmesDebug}) : la fenêtre du jeu n'est pas forcément devant. */
    public static boolean debugSansFenetre;

    private static boolean tenue, touchePrec, coupee;

    private RechargeChakra() {}

    /** Le serveur sait que la touche est tenue (elle peut attendre, en l'air ou pendant un coup). */
    public static boolean tenue() { return tenue; }

    /** Une fois par tick, après la relecture du mod ({@link ArmesRegles}). */
    static void tick(Minecraft mc) {
        if (!ArmesLien.present() || !ArmesLien.complet()) {   // plus de canal : rien à relâcher
            oublier();
            return;
        }
        boolean touche = TouchesArmes.tenue(TouchesArmes.RECHARGE);
        boolean libre = mc.gui.screen() == null && (mc.isWindowActive() || debugSansFenetre) && !ArmesRegles.gestesBloques();
        if (!touche) coupee = false;
        if (NarutoRun.INSTANCE.isActive()) {
            if (touche && !touchePrec && libre) NarutoRun.INSTANCE.arreter();
            else if (touche) coupee = true;
        }
        touchePrec = touche;
        boolean veut = touche && libre && !coupee;
        if (veut == tenue) return;
        tenue = veut;
        ArmesLien.recharger(veut);
    }

    static void oublier() {
        tenue = touchePrec = coupee = false;
    }
}
