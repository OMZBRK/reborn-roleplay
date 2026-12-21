package com.reborn.shinobicore.corde;

import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.PlayerIds;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.staff.panel.StaffGrades;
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
import java.util.Map;
import java.util.UUID;

/**
 * {@code /ligoter <joueur> <haut|complet|off>} (staff, 20/12), sans argument : la liste des ligotés. Outil d'essai
 * visuel de la corde ({@link LigoterService}) : aucun effet de jeu, oublié au redémarrage. Journalisé (Staff,
 * {@code LIGOTER}).
 */
public final class LigoterCommand implements TabExecutor {

    public static final String PERM = "shinobicore.ligoter";

    private final LigoterService service;

    LigoterCommand(LigoterService service) {
        this.service = service;
    }

    static boolean staff(CommandSender s) {
        if (!(s instanceof Player p)) return true;
        return p.isOp() || p.hasPermission(PERM) || StaffGrades.of(p) >= StaffGrades.MODO;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, @NotNull String[] a) {
        if (!staff(s)) { err(s, "Réservé au staff."); return true; }
        if (a.length == 0) {
            if (service.liens().isEmpty()) { ok(s, "Personne n'est ligoté."); return true; }
            for (Map.Entry<UUID, CordeProtocole.Mode> e : service.liens().entrySet()) {
                Player p = Bukkit.getPlayer(e.getKey());
                s.sendMessage(Component.text("  " + (p == null ? e.getKey().toString() : p.getName()) + " · "
                        + e.getValue().id, NamedTextColor.GOLD));
            }
            return true;
        }
        if (a.length != 2) { err(s, "/ligoter <joueur> <haut|complet|off>"); return true; }
        Player cible = PlayerIds.online(s, a[0]);
        if (cible == null) { err(s, "Joueur introuvable : " + a[0]); return true; }
        CordeProtocole.Mode mode;
        try {
            mode = CordeProtocole.lireMode(a[1]);
        } catch (IllegalArgumentException e) {
            err(s, "haut, complet ou off.");
            return true;
        }
        CordeProtocole.Mode avant = service.mode(cible.getUniqueId());
        service.poser(cible, mode);
        String detail = (avant == null ? "libre" : avant.id) + " → " + (mode == null ? "libre" : mode.id);
        Journal.entree(Categorie.STAFF, "LIGOTER").acteur(s).cible(cible).detail(detail + " (essai visuel)").ecrire();
        ok(s, cible.getName() + " : " + detail + ". Essai visuel : aucun effet de jeu, oublié au redémarrage.");
        return true;
    }

    private static void ok(CommandSender s, String m) { s.sendMessage(Component.text(m, NamedTextColor.GREEN)); }

    private static void err(CommandSender s, String m) { s.sendMessage(Component.text(m, NamedTextColor.RED)); }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command c, @NotNull String al, @NotNull String[] a) {
        List<String> r = new ArrayList<>();
        if (!staff(s)) return r;
        if (a.length == 1) Bukkit.getOnlinePlayers().forEach(p -> r.add(p.getName()));
        else if (a.length == 2) r.addAll(List.of("haut", "complet", "off"));
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        r.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return r;
    }
}
