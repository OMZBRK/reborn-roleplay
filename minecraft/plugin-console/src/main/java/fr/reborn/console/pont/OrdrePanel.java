package fr.reborn.console.pont;

import com.google.gson.JsonObject;

/** Un ordre du panel. {@code donnees} n'est jamais null ; il vient du réseau et reste à contrôler. */
public record OrdrePanel(String id, String action, JsonObject donnees, String acteur) {}
