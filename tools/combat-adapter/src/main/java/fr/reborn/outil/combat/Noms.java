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
    /**
     * Révision Reborn, ajoutée au numéro du développeur. À monter à chaque fois que des jars déjà publiés changent sans
     * nouvelle livraison : sinon deux contenus différents portent le même numéro. La première publication (24/12) n'en a pas.
     * Elle repart de 1 avec la livraison 1.209 / 2.248 ; la 2 (Kaminari ouverte) ne change que le plugin, le mod reste en r1.
     */
    static final int REVISION = 2;

    private Noms() { }

    /** « 2.45.0+r2 » : après un « + », Fabric n'en tient pas compte pour comparer deux versions. */
    static String versionClient(String recue) { return recue + "+r" + REVISION; }

    /** « 1.32.0-r2 ». */
    static String versionPlugin(String recue) { return recue + "-r" + REVISION; }

    /** Nom du jar : sans « + », qui change de forme dans une adresse de téléchargement. */
    static String fichier(String base, String version, String suffixe) { return base + "-" + version.replace('+', '-') + suffixe + ".jar"; }
}
