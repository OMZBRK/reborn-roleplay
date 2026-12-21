package fr.reborn.hud.combat;

import net.minecraft.util.Util;

/**
 * Fondus de la <b>jauge de charge</b> du saut chargé, lus par {@link SautHud} : apparition au début de la charge,
 * effacement à la relâche, charge montrée pendant l'effacement.
 *
 * <p><b>Plus rien dans le monde depuis le 20/12.</b> La trajectoire en poussière violette et l'anneau d'arrivée (0.4.64,
 * repris au 6e tour du 10/11) sont retirés à la demande du propriétaire : « le trait en particule gêne, juste avoir le
 * chargement c'est bien ». Le saut part le long de la caméra, sans aperçu ; le retour du départ et de la réception (son,
 * poussière du sol) est joué par le serveur, vu de tous. La classe ne garde que les fondus de la jauge.
 */
public final class SautApercu {

    /** Violet chakra de la jauge (celui de la poussière de 0.4.64). */
    static final int VIOLET = 0x9B7FE0;

    /* fondus (temps réel) */
    private static final long APPARITION_MS = 100L, FIN_MS = 150L;
    private static long chargeVue = -1, finVue = -1;
    private static float aBarre, aBarreFin, cBarre;

    private SautApercu() {}

    /** Met les fondus à jour (sans effet de bord si on l'appelle deux fois dans la même image). */
    static void maj() {
        long now = Util.getMillis();
        ChakraJump j = ChakraJump.INSTANCE;
        if (j.phase() == ChakraJump.Phase.CHARGE) {
            if (chargeVue < 0) { chargeVue = now; finVue = -1; }
            cBarre = (float) j.charge();
            aBarre = Math.min(1f, (now - chargeVue) / (float) APPARITION_MS);
            return;
        }
        if (chargeVue >= 0) {
            chargeVue = -1;
            finVue = now;
            aBarreFin = aBarre;
        }
        float f = finVue < 0 ? 0f : 1f - (now - finVue) / (float) FIN_MS;
        if (f <= 0f) { finVue = -1; f = 0f; }
        aBarre = aBarreFin * f;
    }

    /** Opacité de la jauge maintenant (0 = rien). */
    static float barre() { return aBarre; }

    /** Charge montrée par la jauge (celle de la relâche pendant l'effacement). */
    static float chargeBarre() { return cBarre; }
}
