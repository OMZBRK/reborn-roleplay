package fr.reborn.console;

import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.PontPanel;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Les modules branchés par les autres plugins (docs/technique/CREATURES.md §4.8). Fil principal seulement, comme tout le
 * service.
 *
 * <p>Existe dès le début du démarrage, avant les réglages : un module se branche même si la liaison n'est pas configurée.
 */
final class Modules implements PontPanel, Listener {

    /** Ce que l'API lit au plus dans un échange. */
    static final int MAX = 8;
    private static final Pattern NOM = Pattern.compile("[a-z][a-z0-9_]{1,31}");

    record Branche(String nom, Plugin proprietaire, ModulePanel module) {}

    private final Map<String, Branche> branches = new LinkedHashMap<>();
    private final Logger journal;
    private BooleanSupplier relie = () -> false;

    Modules(Logger journal) {
        this.journal = journal;
    }

    /** Dit au service où lire l'état de la liaison, une fois celle-ci créée. */
    void suivre(BooleanSupplier relie) {
        this.relie = relie;
    }

    @Override
    public void brancher(Plugin proprietaire, ModulePanel module) {
        String nom = module.nom();
        if (nom == null || !NOM.matcher(nom).matches()) {
            throw new IllegalArgumentException("nom de module invalide : " + nom);
        }
        if (branches.size() >= MAX && !branches.containsKey(nom)) {
            journal.warning("Module « " + nom + " » non branché au panel : " + MAX + " au plus.");
            return;
        }
        branches.put(nom, new Branche(nom, proprietaire, module));
    }

    @Override
    public void debrancher(ModulePanel module) {
        branches.values().removeIf(b -> b.module() == module);
    }

    @Override
    public boolean relie() {
        return relie.getAsBoolean();
    }

    @EventHandler
    public void arretDUnPlugin(PluginDisableEvent e) {
        debrancherTout(e.getPlugin());
    }

    void debrancherTout(Plugin proprietaire) {
        branches.values().removeIf(b -> b.proprietaire() == proprietaire);
    }

    Collection<Branche> tous() {
        return List.copyOf(branches.values());
    }

    /** Le module de ce nom, ou null. */
    ModulePanel trouver(String nom) {
        Branche b = branches.get(nom);
        return b == null ? null : b.module();
    }

    /** Pour {@code /rebornconsole etat}. */
    String resume() {
        return branches.isEmpty() ? "aucun module" : "modules : " + String.join(", ", branches.keySet());
    }
}
