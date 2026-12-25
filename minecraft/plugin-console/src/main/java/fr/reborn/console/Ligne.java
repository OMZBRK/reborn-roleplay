package fr.reborn.console;

/** Une ligne de console prête à partir. Les noms des champs sont ceux du contrat (PANEL_V3 §6.1). */
record Ligne(long n, long t, String niveau, String source, String texte) {}
