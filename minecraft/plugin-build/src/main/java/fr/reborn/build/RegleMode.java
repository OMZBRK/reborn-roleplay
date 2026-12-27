package fr.reborn.build;

import org.bukkit.GameMode;

/** Ce que le serveur build accepte comme mode de jeu. */
final class RegleMode {

    private RegleMode() {}

    /**
     * Le spectateur reste permis : un builder le choisit lui-même pour traverser une construction, et rien ne
     * l'impose tout seul. La survie et l'aventure, elles, viennent de Multiverse ou de server.properties.
     */
    static boolean permis(GameMode mode) {
        return mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR;
    }
}
