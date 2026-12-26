package com.reborn.shinobicreatures;

/** Une valeur refusée. Le message est une phrase en français, montrée telle quelle au staff. */
public final class ValeurInvalide extends RuntimeException {

    public ValeurInvalide(String message) {
        super(message, null, false, false);   // pas de trace : c'est une réponse, pas une panne
    }
}
