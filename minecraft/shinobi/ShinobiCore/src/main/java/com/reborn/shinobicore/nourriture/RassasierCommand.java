package com.reborn.shinobicore.nourriture;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.PlayerIds;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /rassasier [joueur] [pourcentage]} (staff, 20/12) : met la satiété du personnage actif à {@code pourcentage}
 * (100 % par défaut), sur soi par défaut. Même droit que les outils de {@code /nourriture}
 * ({@link NourritureCommand#PERM}, opérateur ou Modérateur du Poste de garde), journalisé (Staff, {@code RASSASIER}).
 * Un seul argument : un pourcentage s'il se lit comme tel et qu'aucun joueur en ligne ne porte ce nom, sinon un joueur.
 */
public final class RassasierCommand implements TabExecutor {

    private final ShinobiCore plugin;
    private final NourritureModule module;

    RassasierCommand(ShinobiCore plugin, NourritureModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    /**
     * Lit un pourcentage ({@code 75}, {@code 75%}, {@code 62,5}) borné à 0..100 ; {@code NaN} s'il ne se lit pas.
     */
    static double lirePourcentage(String arg) {
        if (arg == null) return Double.NaN;
        String t = arg.trim().replace(',', '.');
        if (t.endsWith("%")) t = t.substring(0, t.length() - 1).trim();
        if (t.isEmpty()) return Double.NaN;
        try {
            double v = Double.parseDouble(t);
            if (Double.isNaN(v) || Double.isInfinite(v)) return Double.NaN;
            return Math.max(0, Math.min(100, v));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, @NotNull String[] a) {
        if (!NourritureCommand.staff(s)) { err(s, "Réservé au staff."); return true; }
        if (a.length > 2) { err(s, "/rassasier [joueur] [pourcentage]"); return true; }
        Player cible = s instanceof Player p ? p : null;
        double pct = 100;
        if (a.length == 1) {
            Player nomme = PlayerIds.online(s, a[0]);
            double v = lirePourcentage(a[0]);
            if (nomme != null || Double.isNaN(v)) cible = nomme;
            else pct = v;
            if (nomme == null && Double.isNaN(v)) { err(s, "Joueur introuvable : " + a[0]); return true; }
        } else if (a.length == 2) {
            cible = PlayerIds.online(s, a[0]);
            if (cible == null) { err(s, "Joueur introuvable : " + a[0]); return true; }
            pct = lirePourcentage(a[1]);
            if (Double.isNaN(pct)) { err(s, "Pourcentage ? (0 à 100)"); return true; }
        }
        if (cible == null) { err(s, "/rassasier <joueur> [pourcentage] depuis la console."); return true; }
        ShinobiCharacter c = plugin.characters().getActive(cible.getUniqueId());
        if (c == null) { err(s, "Pas de personnage actif."); return true; }

        double avant = module.satiete().satiete(cible);
        module.satiete().fixer(c.id(), pct);
        String detail = Math.round(avant) + " % → " + Math.round(pct) + " %";
        Journal.entree(Categorie.STAFF, "RASSASIER").acteur(s).cible(cible).detail(detail).ecrire();
        ok(s, c.name() + " : satiété " + detail + ".");
        if (cible != s) module.info(cible, "repas", "Rassasié", "satiété " + Math.round(pct) + " %");
        return true;
    }

    private static void ok(CommandSender s, String m) { s.sendMessage(Component.text(m, NamedTextColor.GREEN)); }

    private static void err(CommandSender s, String m) { s.sendMessage(Component.text(m, NamedTextColor.RED)); }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command c, @NotNull String al, @NotNull String[] a) {
        List<String> r = new ArrayList<>();
        if (!NourritureCommand.staff(s)) return r;
        if (a.length == 1) {
            Bukkit.getOnlinePlayers().forEach(p -> r.add(p.getName()));
            r.addAll(List.of("100", "75", "50"));
        } else if (a.length == 2) {
            r.addAll(List.of("100", "90", "75", "50", "15", "0"));
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        r.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return r;
    }
}
