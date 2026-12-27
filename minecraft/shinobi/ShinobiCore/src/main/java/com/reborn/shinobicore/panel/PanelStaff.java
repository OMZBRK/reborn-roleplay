package com.reborn.shinobicore.panel;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.lumieres.LumieresModule;
import com.reborn.shinobicore.meteo.MeteoCommand;
import com.reborn.shinobicore.meteo.MeteoService;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Ce que le staff pose dans le monde, en jeu ou depuis le panel : météo et lumières (docs/technique/LUMIERES_POSEES.md).
 * Tient le fil qui écrit leurs fichiers et les branche sur RebornConsole.
 */
public final class PanelStaff implements Listener {

    private static final String CONSOLE = "RebornConsole";

    private final ShinobiCore plugin;
    private final ExecutorService disque = Executors.newSingleThreadExecutor(r -> new Thread(r, "ShinobiCore-poses"));
    private final MeteoService meteo;
    private final List<ModuleStaff> modules;

    public PanelStaff(ShinobiCore plugin) {
        this.plugin = plugin;
        meteo = new MeteoService(plugin, fichier("meteo-zones.json"));
        PluginCommand c = plugin.getCommand("meteo");
        if (c != null) {
            MeteoCommand ex = new MeteoCommand(plugin, meteo);
            c.setExecutor(ex);
            c.setTabCompleter(ex);
        } else plugin.getLogger().warning("Command 'meteo' is not declared in plugin.yml.");
        modules = List.of(meteo.panel(), LumieresModule.demarrer(plugin, fichier("lumieres.json"), this::surLeFilPrincipal));
        Bukkit.getPluginManager().registerEvents(this, plugin);
        brancher();
    }

    public MeteoService meteo() { return meteo; }

    /** Les dernières écritures finissent avant l'arrêt. */
    public void arreter() {
        disque.shutdown();
        try {
            if (!disque.awaitTermination(5, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("L'écriture de la météo ou des lumières traîne.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private FichierJson fichier(String nom) {
        return new FichierJson(plugin.getDataFolder().toPath().resolve(nom), disque, plugin.getLogger()::warning);
    }

    /** Depuis le fil du disque. Pendant l'arrêt, plus personne n'attend la réponse. */
    private void surLeFilPrincipal(Runnable r) {
        try {
            Bukkit.getScheduler().runTask(plugin, r);
        } catch (IllegalPluginAccessException arret) {
            plugin.getLogger().fine("Réponse abandonnée : le plugin s'arrête.");
        }
    }

    private void brancher() {
        if (!Bukkit.getPluginManager().isPluginEnabled(CONSOLE)) return;   // tout reste réglable en jeu
        try {
            if (PontStaff.brancher(plugin, modules, (module, acteur, detail) -> Journal
                    .entree(Categorie.STAFF, module.toUpperCase(Locale.ROOT)).acteurPanel(acteur).detail(detail).ecrire())) return;
        } catch (LinkageError ancienne) {
            plugin.getLogger().fine(ancienne.toString());
        }
        plugin.getLogger().warning(CONSOLE + " est trop ancien pour la météo et les lumières du panel : il faut la version 1.1.0.");
    }

    /** RebornConsole relancé à chaud : son service est neuf. */
    @EventHandler
    public void pluginActif(PluginEnableEvent e) {
        if (e.getPlugin().getName().equals(CONSOLE)) brancher();
    }
}
