package fr.reborn.outil.combat;

/** Les noms Reborn, à un seul endroit (repris dans docs/technique/INTEGRATION_COMBAT.md). */
final class Noms {

    /** Identifiant du mod, espace de ressources et dossier du jeu. */
    static final String ESPACE = "reborn-combat";
    static final String MOD = "Reborn Combat", PLUGIN = "RebornCombat", AUTEUR = "Reborn Team";
    /** Espace des clés enregistrées et racine des permissions. */
    static final String CLE = "reborncombat";
    /** Canal des deux sens ; « reborn:combat » est déjà pris par reborn-hud. */
    static final String CANAL = "reborn:armes";
    static final String P = "fr/reborn/combat/", C = P + "client/";
    /** Trace laissée dans les jars de sortie : un second passage ne refait rien. */
    static final String MARQUE = "META-INF/reborn-combat-adaptateur.txt";
    static final String MINECRAFT = ">=26.3 <26.4";

    private Noms() { }
}
