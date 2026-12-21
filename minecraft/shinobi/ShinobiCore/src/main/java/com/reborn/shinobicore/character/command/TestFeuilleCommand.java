package com.reborn.shinobicore.character.command;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.ChakraAffinity;
import com.reborn.shinobicore.character.LeafTestManager;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.journal.Journal;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * {@code /testfeuille} — ouvre le popup de confirmation du test de la feuille
 * (même flux que le clic droit sur l'item « Test de la Feuille »).
 * {@code /testfeuille give [joueur]} (staff) — donne l'item physique.
 * {@code /testfeuille reset [joueur]} (staff, 21/12) — retire toutes les natures du personnage actif (journalisé).
 *
 * <p>Toute la logique vit dans {@link com.reborn.shinobicore.character.LeafTestManager} ;
 * cette classe n'est que le shim Bukkit.
 */
public class TestFeuilleCommand implements TabExecutor {

    private final ShinobiCore plugin;

    public TestFeuilleCommand(ShinobiCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd,
                             @NotNull String label, @NotNull String[] args) {
        boolean give = args.length >= 1 && args[0].equalsIgnoreCase("give");
        boolean reset = args.length >= 1 && args[0].equalsIgnoreCase("reset");
        if (give || reset) {
            if (!LeafTestManager.staff(sender)) {
                sender.sendMessage(Component.text("Réservé au staff.", NamedTextColor.RED));
                return true;
            }
            Player target;
            if (args.length >= 2) {
                target = com.reborn.shinobicore.character.PlayerIds.online(sender, args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("Joueur introuvable : " + args[1], NamedTextColor.RED));
                    return true;
                }
            } else if (sender instanceof Player p) {
                target = p;
            } else {
                sender.sendMessage(Component.text("Usage : /testfeuille " + (give ? "give" : "reset") + " <joueur>", NamedTextColor.RED));
                return true;
            }
            if (give) {
                plugin.leafTest().giveItem(target);
                if (target != sender) {
                    sender.sendMessage(Component.text("Feuille de test donnée à " + target.getName() + ".", NamedTextColor.GREEN));
                }
            } else {
                reset(sender, target);
            }
            return true;
        }

        if (!(sender instanceof Player p)) {
            sender.sendMessage(Component.text("Réservé aux joueurs.", NamedTextColor.RED));
            return true;
        }
        plugin.leafTest().beginConfirm(p);
        return true;
    }

    private void reset(CommandSender sender, Player target) {
        ShinobiCharacter c = plugin.characters().getActive(target.getUniqueId());
        if (c == null) {
            sender.sendMessage(Component.text("Pas de personnage actif.", NamedTextColor.RED));
            return;
        }
        List<ChakraAffinity> avant = plugin.leafTest().resetNatures(c);
        if (avant.isEmpty()) {
            sender.sendMessage(Component.text(c.name() + " n'a aucune nature éveillée.", NamedTextColor.YELLOW));
            return;
        }
        String detail = avant.stream().map(ChakraAffinity::displayName).collect(Collectors.joining(", "));
        Journal.entree(Categorie.STAFF, "RESET_NATURES").acteur(sender).cible(target).detail(detail).ecrire();
        sender.sendMessage(Component.text(c.name() + " : natures retirées (" + detail + ").", NamedTextColor.GREEN));
        if (target != sender) {
            target.sendMessage(Component.text("Tes natures de chakra ont été remises à zéro.", NamedTextColor.YELLOW));
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label,
                                      @NotNull String[] args) {
        if (!LeafTestManager.staff(s)) return List.of();
        String debut = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> choix = args.length == 1 ? List.of("give", "reset")
                : args.length == 2 ? Bukkit.getOnlinePlayers().stream().map(Player::getName).toList() : List.of();
        return choix.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(debut)).toList();
    }
}
