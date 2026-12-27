package com.reborn.shinobicore.panel;

import com.google.gson.JsonObject;

import java.util.concurrent.CompletionStage;

/**
 * Ce qu'un système de ShinobiCore montre au panel, dans nos mots à nous : {@link PontStaff} le traduit pour RebornConsole,
 * dont les bornes sont dans docs/technique/CREATURES.md §4.8. Toutes les méthodes : fil principal.
 */
public interface ModuleStaff {

    String nom();

    /** Léger : relu chaque seconde quand quelqu'un regarde. */
    JsonObject etat();

    /** Change dès que {@link #detail()} change. */
    String empreinte();

    JsonObject detail();

    /** Rien de {@code donnees} n'est cru : un champ mal écrit lève {@link Champs.Invalide}. */
    CompletionStage<Issue> executer(String action, JsonObject donnees, String acteur);
}
