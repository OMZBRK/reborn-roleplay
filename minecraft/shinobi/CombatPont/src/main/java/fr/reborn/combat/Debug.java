package fr.reborn.combat;

import java.util.List;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Debug {
    /** Privé dans le moteur, ouvert par l'adaptateur : nombre de rapports demandés depuis le démarrage. */
    static int demande;

    private Debug() { }
    static List<String> completion(List<String> propositions, String[] args) { return null; }
}
