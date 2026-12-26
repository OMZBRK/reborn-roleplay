package fr.reborn.console;

import com.google.gson.JsonObject;

/**
 * Un ordre du panel pour un module (docs/technique/CREATURES.md §4.1). {@code finNs} : valeur de
 * {@link System#nanoTime()} où il ne part plus. {@code donnees} n'est jamais null.
 */
record Ordre(String id, String module, String action, JsonObject donnees, String acteur, long finNs) {

    boolean expire(long maintenantNs) {
        return maintenantNs - finNs >= 0;
    }
}
