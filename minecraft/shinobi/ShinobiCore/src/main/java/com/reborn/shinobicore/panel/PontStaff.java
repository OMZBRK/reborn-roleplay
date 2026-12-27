package com.reborn.shinobicore.panel;

import com.google.gson.JsonObject;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.PontPanel;
import fr.reborn.console.pont.ResultatOrdre;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Le branchement sur RebornConsole. SEULE classe du plugin qui cite {@code fr.reborn.console.pont} : elle n'est chargée que
 * si RebornConsole est là. Sans lui, ShinobiCore marche avec ses commandes.
 */
final class PontStaff implements ModulePanel {

    /** Une ligne au journal du jeu pour chaque ordre, refusé ou non. */
    @FunctionalInterface
    interface Trace { void noter(String module, String acteur, String detail); }

    private final String version;
    private final ModuleStaff module;
    private final Trace trace;

    private PontStaff(String version, ModuleStaff module, Trace trace) {
        this.version = version;
        this.module = module;
        this.trace = trace;
    }

    /** @return faux si RebornConsole n'offre pas encore ce service (version 1.0.0) */
    static boolean brancher(Plugin plugin, List<ModuleStaff> modules, Trace trace) {
        PontPanel pont = plugin.getServer().getServicesManager().load(PontPanel.class);
        if (pont == null) return false;
        for (ModuleStaff m : modules) pont.brancher(plugin, new PontStaff(plugin.getPluginMeta().getVersion(), m, trace));
        return true;
    }

    @Override
    public String nom() { return module.nom(); }

    @Override
    public String version() { return version.length() > 32 ? version.substring(0, 32) : version; }

    @Override
    public JsonObject etat() { return module.etat(); }

    @Override
    public String empreinte() { return module.empreinte(); }

    @Override
    public JsonObject detail() { return module.detail(); }

    @Override
    public CompletionStage<ResultatOrdre> executer(OrdrePanel o) {
        return issue(o).thenApply(i -> {
            ResultatOrdre r = traduire(i);
            trace.noter(module.nom(), o.acteur(), r.detail() + " (" + o.action() + " " + o.donnees() + ")");
            return r;
        });
    }

    private CompletionStage<Issue> issue(OrdrePanel o) {
        try {
            return module.executer(o.action(), o.donnees(), o.acteur());
        } catch (Champs.Invalide e) {   // un champ mal écrit n'est pas une panne
            return CompletableFuture.completedFuture(Issue.malEcrite(e.getMessage()));
        }
    }

    private static ResultatOrdre traduire(Issue i) {
        return switch (i.genre()) {
            case FAITE -> ResultatOrdre.faite(i.detail());
            case REFUSEE -> ResultatOrdre.refusee(i.detail());
            case INCONNUE -> ResultatOrdre.inconnue(i.detail());
            case MAL_ECRITE -> ResultatOrdre.malEcrite(i.detail());
            case ERREUR -> ResultatOrdre.erreur(i.detail());
        };
    }
}
