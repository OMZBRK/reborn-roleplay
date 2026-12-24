package fr.reborn.combat;

import fr.reborn.combat.pont.Suivi;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class PState {
    /** Champ ajouté par l'adaptateur. */
    Suivi reborn;
    boolean mod;
    Move move;
    int moveTick;
    String bufferedInput, pendingY;
    boolean yHeld, guarding, guardHeld, blade, charging;
    long dodgeUntil, chargePause;
    int chargeTicks;
    float energie;
    boolean busy() { return false; }
}
