package com.reborn.shinobicore.panel;

import com.google.gson.JsonObject;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.PontPanel;
import fr.reborn.console.pont.ResultatOrdre;
import io.papermc.paper.plugin.configuration.PluginMeta;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PontStaffTest {

    private final List<String> journal = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private static <T> T faux(Class<T> type, Map<String, Function<Object[], Object>> reponses) {
        return (T) Proxy.newProxyInstance(PontStaffTest.class.getClassLoader(), new Class<?>[]{type},
                (o, m, a) -> reponses.get(m.getName()).apply(a));
    }

    private static Plugin plugin(PontPanel pont) {
        ServicesManager services = faux(ServicesManager.class, Map.of("load", a -> pont));
        Server serveur = faux(Server.class, Map.of("getServicesManager", a -> services));
        PluginMeta meta = faux(PluginMeta.class, Map.of("getVersion", a -> "1.0.0-SNAPSHOT"));
        return faux(Plugin.class, Map.of("getServer", a -> serveur, "getPluginMeta", a -> meta));
    }

    private static final ModuleStaff MODULE = new ModuleStaff() {
        @Override public String nom() { return "essai"; }
        @Override public JsonObject etat() { return new JsonObject(); }
        @Override public String empreinte() { return "1-0"; }
        @Override public JsonObject detail() { return new JsonObject(); }
        @Override public CompletionStage<Issue> executer(String action, JsonObject d, String acteur) {
            return CompletableFuture.completedFuture(switch (action) {
                case "compter" -> Issue.faite("Compté jusqu'à " + Champs.entier(d, "n", 1, 9) + ".");
                case "ecrire" -> Issue.enregistree(false, "Écrit.");
                default -> Issue.inconnue(action);
            });
        }
    };

    @Test
    void traduitLesIssuesEtJournaliseChaqueOrdre() {
        assertFalse(PontStaff.brancher(plugin(null), List.of(MODULE), null), "RebornConsole 1.0.0");
        ModulePanel[] m = {null};
        PontPanel pont = faux(PontPanel.class, Map.of("brancher", a -> m[0] = (ModulePanel) a[1]));
        assertTrue(PontStaff.brancher(plugin(pont), List.of(MODULE), (module, acteur, detail) ->
                journal.add(module + " " + acteur + " " + detail)));
        assertEquals("essai", m[0].nom());
        assertEquals("1.0.0-SNAPSHOT", m[0].version());

        JsonObject n = new JsonObject();
        n.addProperty("n", 3);
        assertEquals(ResultatOrdre.faite("Compté jusqu'à 3."), envoyer(m[0], "compter", n));
        assertEquals(ResultatOrdre.malEcrite("n : de 1 à 9."), envoyer(m[0], "compter", new JsonObject()));
        assertEquals(ResultatOrdre.inconnue("danser"), envoyer(m[0], "danser", new JsonObject()));
        assertEquals(ResultatOrdre.Etat.ERREUR, envoyer(m[0], "ecrire", new JsonObject()).etat());
        assertEquals(List.of("essai Pseudo Compté jusqu'à 3. (compter {\"n\":3})", "essai Pseudo n : de 1 à 9. (compter {})",
                "essai Pseudo Ordre inconnu de ce serveur : danser. (danser {})",
                "essai Pseudo Fait, mais perdu au redémarrage : le fichier n'a pas pu être écrit. Écrit. (ecrire {})"), journal);
    }

    private static ResultatOrdre envoyer(ModulePanel m, String action, JsonObject d) {
        return m.executer(new OrdrePanel("1", action, d, "Pseudo")).toCompletableFuture().join();
    }
}
