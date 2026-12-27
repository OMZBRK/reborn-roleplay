package fr.reborn.build;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/** Le créatif permanent du serveur build. Ne fait rien sur un serveur roleplay. */
public final class RebornBuild extends JavaPlugin {

    @Override
    public void onEnable() {
        // ShinobiCore n'est installé que sur les serveurs roleplay : là, le mode de jeu appartient au RP. Son dossier suffit :
        // un ShinobiCore qui n'a pas pu se charger est inconnu de Paper, et ne doit pas ouvrir le créatif à tous les joueurs.
        if (getServer().getPluginManager().getPlugin("ShinobiCore") != null
                || new File(getDataFolder().getAbsoluteFile().getParentFile(), "ShinobiCore").isDirectory()) {
            getLogger().warning("ShinobiCore est installé : ce serveur est un serveur roleplay. RebornBuild ne fait rien.");
            return;
        }
        ModePermanent regle = new ModePermanent(this);
        getServer().getPluginManager().registerEvents(regle, this);
        getServer().getOnlinePlayers().forEach(regle::verifierApres);
        getLogger().info("Créatif permanent actif sur ce serveur.");
    }
}
