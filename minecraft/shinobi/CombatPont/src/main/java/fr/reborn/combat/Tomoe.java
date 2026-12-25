package fr.reborn.combat;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Tomoe {
    private Tomoe() { }
    static void annonce(Player p) { }
    static boolean commande(RebornCombat plugin, CommandSender qui, String[] args) { return false; }
    static List<String> completion(List<String> propositions, String[] args) { return null; }
    /** Privé dans le moteur, ouvert par l'adaptateur. */
    static void montre(LivingEntity e) { }
}
