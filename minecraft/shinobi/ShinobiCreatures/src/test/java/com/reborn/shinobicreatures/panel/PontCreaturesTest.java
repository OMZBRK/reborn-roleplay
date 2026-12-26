package com.reborn.shinobicreatures.panel;

import com.google.gson.JsonObject;
import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.regles.GestionRegles;
import com.reborn.shinobicreatures.regles.SauvegardeRegles;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.PontPanel;
import fr.reborn.console.pont.ResultatOrdre;
import io.papermc.paper.plugin.configuration.PluginMeta;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PontCreaturesTest {

    @TempDir
    Path dossier;
    private ModulePanel module;

    private static Plugin plugin(PontPanel pont) {
        ServicesManager services = Faux.objet(ServicesManager.class, Map.of("load", a -> pont));
        Server serveur = Faux.objet(Server.class, Map.of("getServicesManager", a -> services));
        PluginMeta meta = Faux.objet(PluginMeta.class, Map.of("getVersion", a -> "1.0.0-SNAPSHOT"));
        return Faux.objet(Plugin.class, Map.of("getServer", a -> serveur, "getPluginMeta", a -> meta));
    }

    @Test
    void leModuleSeBrancheEtTraduitSesReponses() {
        GestionRegles g = new GestionRegles(new SauvegardeRegles(dossier, a -> {}), Runnable::run, Runnable::run, () -> 0,
                a -> {});
        Registre r = new Registre();
        EtatPanel etat = new EtatPanel(g, r, Catalogue::vide, () -> 1, 0);
        Ordres ordres = new Ordres(g, r, null, null, Catalogue::vide, Faux::reglages, () -> null, () -> 0);
        PontPanel pont = Faux.objet(PontPanel.class, Map.of("brancher", a -> { module = (ModulePanel) a[1]; return null; }));

        assertFalse(PontCreatures.brancher(plugin(null), etat, ordres));   // RebornConsole 1.0.0
        assertTrue(PontCreatures.brancher(plugin(pont), etat, ordres));
        assertEquals("creatures", module.nom());
        assertEquals("1.0.0-SNAPSHOT", module.version());
        assertEquals("1-1-0", module.empreinte());

        assertEquals(ResultatOrdre.inconnue("danser"), envoyer("danser", new JsonObject()));
        assertEquals(ResultatOrdre.Etat.MAL_ECRITE, envoyer("pause", new JsonObject()).etat());
        JsonObject pause = new JsonObject();
        pause.addProperty("pause", false);
        assertEquals(ResultatOrdre.faite("Apparitions relancées."), envoyer("pause", pause));
    }

    private ResultatOrdre envoyer(String action, JsonObject d) {
        return module.executer(new OrdrePanel("1", action, d, "Pseudo")).toCompletableFuture().join();
    }
}
