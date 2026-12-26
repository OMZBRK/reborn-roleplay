package fr.reborn.console;

import com.google.gson.JsonObject;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.ResultatOrdre;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Un module d'essai : il note ce qu'on lui demande et répond ce qu'on lui a dit. */
class FauxModule implements ModulePanel {

    final List<OrdrePanel> recus = new CopyOnWriteArrayList<>();
    String nom = "creatures";
    String empreinte = "12-1";
    JsonObject etat = objet("pause", "oui");
    JsonObject detail = objet("regles", "toutes");
    int etatsLus;
    int detailsLus;
    Function<OrdrePanel, CompletionStage<ResultatOrdre>> reponse =
            o -> CompletableFuture.completedFuture(ResultatOrdre.faite("Apparitions en pause."));

    static JsonObject objet(String cle, String valeur) {
        JsonObject o = new JsonObject();
        o.addProperty(cle, valeur);
        return o;
    }

    @Override
    public String nom() {
        return nom;
    }

    @Override
    public String version() {
        return "1.0.0";
    }

    @Override
    public JsonObject etat() {
        etatsLus++;
        return etat;
    }

    @Override
    public String empreinte() {
        return empreinte;
    }

    @Override
    public JsonObject detail() {
        detailsLus++;
        return detail;
    }

    @Override
    public CompletionStage<ResultatOrdre> executer(OrdrePanel ordre) {
        recus.add(ordre);
        return reponse.apply(ordre);
    }
}
