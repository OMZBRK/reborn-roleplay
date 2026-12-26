package fr.reborn.console.pont;

import com.google.gson.JsonObject;
import java.util.concurrent.CompletionStage;

/** Ce qu'un plugin montre au panel, et les ordres qu'il accepte. Toutes les méthodes : fil principal, sans attente. */
public interface ModulePanel {

    /** Nom du module dans l'échange : {@code [a-z][a-z0-9_]{1,31}}. Ne change jamais. */
    String nom();

    /** Version du plugin, 32 caractères au plus. */
    String version();

    /** État léger, 16 Ko au plus. Appelé une fois par seconde au plus, seulement si quelqu'un regarde. */
    JsonObject etat();

    /** Change dès que {@link #detail()} change. 64 caractères au plus. */
    String empreinte();

    /** Réglages et catalogue, 48 Ko au plus. Appelé seulement si l'API n'a pas cette empreinte. */
    JsonObject detail();

    /**
     * Exécute un ordre ni expiré ni déjà vu. Le résultat peut arriver plus tard, de n'importe quel fil. Une exception, ou
     * rien au bout de 10 s, devient {@code erreur}.
     */
    CompletionStage<ResultatOrdre> executer(OrdrePanel ordre);
}
