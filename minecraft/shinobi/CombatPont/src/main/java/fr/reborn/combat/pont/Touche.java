package fr.reborn.combat.pont;

/**
 * La touche de recharge du joueur. Deux mods l'envoient (le combat avec un style, l'interface sans) : un message répété ne
 * change rien. Une recharge finie attend que la touche soit relâchée, sinon une technique entretenue, qui débite un peu à
 * chaque tick, relancerait sans arrêt le départ et l'éclat final.
 */
public final class Touche {

    private boolean tenue, finie;

    /** Message du mod. Vrai si la touche vient d'être enfoncée. */
    public boolean recue(boolean enfoncee) {
        boolean appui = enfoncee && !tenue;
        if (appui || !enfoncee) finie = false;
        tenue = enfoncee;
        return appui;
    }

    /** Vrai tant que le joueur demande à recharger. */
    public boolean active() { return tenue && !finie; }

    /** La recharge est allée au bout, ou n'a plus lieu d'être : rien avant le prochain appui. */
    public void finir() { finie = tenue; }
}
