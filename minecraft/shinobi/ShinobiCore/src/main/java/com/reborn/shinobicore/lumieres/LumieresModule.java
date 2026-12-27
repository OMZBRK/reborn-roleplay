package com.reborn.shinobicore.lumieres;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.panel.FichierJson;
import com.reborn.shinobicore.panel.ModuleStaff;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;

import java.util.concurrent.Executor;

/** Démarrage des lumières posées : registre, {@code /lumiere}, module du panel. */
public final class LumieresModule {

    private LumieresModule() {}

    /** @param principal exécute sur le fil principal du serveur */
    public static ModuleStaff demarrer(ShinobiCore plugin, FichierJson fichier, Executor principal) {
        Lumieres lumieres = new Lumieres(new BlocsServeur(), fichier, principal, System::currentTimeMillis);
        PluginCommand c = plugin.getCommand("lumiere");
        if (c != null) {
            LumiereCommand ex = new LumiereCommand(plugin, lumieres, (p, detail) -> Journal.entree(Categorie.STAFF, "LUMIERES")
                    .acteur(p).detail(detail).lieu(p.getLocation()).ecrire());
            c.setExecutor(ex);
            c.setTabCompleter(ex);
        } else plugin.getLogger().warning("Command 'lumiere' is not declared in plugin.yml.");
        return new LumieresPanel(lumieres, uuid -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) return null;
            Location t = p.getEyeLocation();
            return new Endroit(t.getWorld().getName(), t.getBlockX(), t.getBlockY(), t.getBlockZ());
        }, System.currentTimeMillis());
    }
}
