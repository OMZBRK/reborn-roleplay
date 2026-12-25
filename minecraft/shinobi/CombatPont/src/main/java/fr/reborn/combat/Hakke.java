package fr.reborn.combat;

import org.bukkit.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Hakke {
    /** Privé dans le moteur, ouvert par l'adaptateur. */
    static final Map<UUID, ?> RECENTS = Map.of();

    private Hakke() { }
    static boolean intouchable(Combat c, LivingEntity e) { return false; }
}
