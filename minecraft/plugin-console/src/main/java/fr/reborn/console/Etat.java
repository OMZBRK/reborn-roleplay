package fr.reborn.console;

import org.bukkit.Server;

import java.lang.management.ManagementFactory;

/** Santé du serveur, envoyée à chaque échange. Les noms des champs sont ceux du contrat (PANEL_V3 §6.1). */
record Etat(double tps, double mspt, int joueurs, int joueursMax, long memoireMo, long memoireMaxMo, String version,
            long demarreA) {

    private static final long MO = 1024 * 1024;

    /** À appeler sur le fil principal. */
    static Etat lire(Server serveur) {
        Runtime memoire = Runtime.getRuntime();
        return new Etat(
                // Paper rattrape un retard au-dessus de 20 ; au-delà, le chiffre n'apprend rien.
                arrondi(Math.min(20, serveur.getTPS()[0])),
                arrondi(serveur.getAverageTickTime()),
                serveur.getOnlinePlayers().size(),
                serveur.getMaxPlayers(),
                (memoire.totalMemory() - memoire.freeMemory()) / MO,
                memoire.maxMemory() / MO,
                serveur.getName() + " " + serveur.getMinecraftVersion(),
                ManagementFactory.getRuntimeMXBean().getStartTime());
    }

    private static double arrondi(double valeur) {
        return Double.isFinite(valeur) ? Math.round(valeur * 100) / 100.0 : 0;
    }
}
