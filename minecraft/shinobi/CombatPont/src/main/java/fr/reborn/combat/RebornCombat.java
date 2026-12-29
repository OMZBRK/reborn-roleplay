package fr.reborn.combat;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
public final class RebornCombat extends JavaPlugin {
    int arbreXpKillJoueur;
    boolean endurance;
    float auraConso;
    final float[] enduranceM1 = {}, enduranceR = {};
    Combat combat;
    Arbre arbre;
    final Map<String, Integer> energieCout = Map.of();
    static RebornCombat get() { return null; }
    boolean hasMod(Player p) { return false; }
}
