package com.reborn.shinobicreatures.panel;

import com.google.gson.JsonObject;
import com.reborn.shinobicreatures.Issue;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.PontPanel;
import fr.reborn.console.pont.ResultatOrdre;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletionStage;

/**
 * Le branchement sur RebornConsole. SEULE classe du plugin qui cite {@code fr.reborn.console.pont} : elle n'est chargée que
 * si RebornConsole est là. Sans lui, le plugin marche avec ses fichiers.
 */
public final class PontCreatures implements ModulePanel {

    private final String version;
    private final EtatPanel etat;
    private final Ordres ordres;

    private PontCreatures(String version, EtatPanel etat, Ordres ordres) {
        this.version = version;
        this.etat = etat;
        this.ordres = ordres;
    }

    /** @return faux si RebornConsole n'offre pas encore ce service (version 1.0.0) */
    public static boolean brancher(Plugin plugin, EtatPanel etat, Ordres ordres) {
        PontPanel pont = plugin.getServer().getServicesManager().load(PontPanel.class);
        if (pont == null) return false;
        pont.brancher(plugin, new PontCreatures(plugin.getPluginMeta().getVersion(), etat, ordres));
        return true;
    }

    @Override
    public String nom() { return "creatures"; }

    @Override
    public String version() { return version.length() > 32 ? version.substring(0, 32) : version; }

    @Override
    public JsonObject etat() { return etat.etat(); }

    @Override
    public String empreinte() { return etat.empreinte(); }

    @Override
    public JsonObject detail() { return etat.detail(); }

    @Override
    public CompletionStage<ResultatOrdre> executer(OrdrePanel ordre) {
        return ordres.executer(ordre.action(), ordre.donnees(), ordre.acteur()).thenApply(PontCreatures::traduire);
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
