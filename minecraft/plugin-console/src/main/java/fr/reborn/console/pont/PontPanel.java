package fr.reborn.console.pont;

import org.bukkit.plugin.Plugin;

/** Relais vers le panel, trouvé par le ServicesManager de Bukkit. Toutes les méthodes : fil principal. */
public interface PontPanel {

    /** Branche un module. Un module du même nom est remplacé. Débranché tout seul si le plugin s'arrête. */
    void brancher(Plugin proprietaire, ModulePanel module);

    void debrancher(ModulePanel module);

    /** Vrai si la dernière réponse de l'API est valable et contenait un pont. */
    boolean relie();
}
