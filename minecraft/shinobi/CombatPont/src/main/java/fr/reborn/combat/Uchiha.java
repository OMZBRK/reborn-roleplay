package fr.reborn.combat;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Uchiha {
    /* Privés dans le moteur, ouverts par l'adaptateur. */
    static final Set<UUID> OUVERTS = Set.of();
    static final Map<UUID, ?> COPIES = Map.of(), REGARDS = Map.of(), EMPRUNTS = Map.of();
    static final Map<UUID, Vu> VUS = Map.of();
    record Vu(String id, int style, long quand) { }
    private Uchiha() { }
    static LivingEntity vise(Player p) { return null; }
    static boolean ouvert(Player p) { return false; }
    static boolean captif(LivingEntity e) { return false; }
    static boolean jutsuEnCours(Combat c) { return false; }
    /** Privé dans le moteur, ouvert par l'adaptateur. */
    static int style(LivingEntity e) { return 0; }
}
