package fr.reborn.combat;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Combat {
    Bete bete;
    PState state(LivingEntity e) { return null; }
    PState peek(LivingEntity e) { return null; }
    long now() { return 0; }
    boolean stunned(LivingEntity e) { return false; }
    void setStyle(Player p, int style, boolean son) { }
    void lowerGuard(LivingEntity e, PState s) { }
    void closeBlade(Player p, PState s, boolean fin) { }
    /** Le corps d'origine de {@code damage}, renommé par l'adaptateur. */
    boolean degatsMoteur(LivingEntity p, LivingEntity t, float montant) { return false; }
}
