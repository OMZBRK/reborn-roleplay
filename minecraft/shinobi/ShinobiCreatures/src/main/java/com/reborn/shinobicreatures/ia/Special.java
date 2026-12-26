package com.reborn.shinobicreatures.ia;

/** Une attaque spéciale en cours. Elle a la main sur la créature jusqu'à sa fin. */
interface Special {

    enum Suite {
        ENCORE, FINI,
        /** Elle a percuté un mur : sonnée un moment. */
        SONNEE,
        /** La cible est partie, à terre, ou n'a plus le droit d'être attaquée. */
        CIBLE_PERDUE
    }

    Suite tick(int maintenant);

    /** Vrai si le coup a porté : elle n'est donc pas en train de poursuivre quelqu'un hors d'atteinte. */
    boolean aTouche();
}
