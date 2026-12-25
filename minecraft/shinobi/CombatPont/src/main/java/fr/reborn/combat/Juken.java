package fr.reborn.combat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Juken {
    /** Privé dans le moteur, ouvert par l'adaptateur. */
    static final Map<UUID, ?> ONDES = Map.of();

    private Juken() { }
    static List<String> completion(List<String> propositions, String[] args) { return null; }
}
