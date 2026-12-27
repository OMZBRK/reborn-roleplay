package com.reborn.shinobicore.lumieres;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.Issue;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.type.Light;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/** {@code /lumiere poser <niveau> [nom] | retirer | liste | montrer} : les lumières, là où se tient le staff. */
final class LumiereCommand implements TabExecutor {

    private static final double PORTEE_RETIRER = 6, PORTEE_MONTRER = 96;
    private static final int REPERES_MAX = 64, LIGNES_MAX = 15;
    /** Un repère du jeu vit 80 tics : huit envois tous les 75 tics font 30 secondes sans trou. */
    private static final int REPERES_TICS = 75, REPERES_ENVOIS = 8;

    private final ShinobiCore plugin;
    private final Lumieres lumieres;
    private final BiConsumer<Player, String> trace;
    private final Map<UUID, BukkitTask> reperes = new HashMap<>();

    /** @param trace une ligne au journal du jeu */
    LumiereCommand(ShinobiCore plugin, Lumieres lumieres, BiConsumer<Player, String> trace) {
        this.plugin = plugin;
        this.lumieres = lumieres;
        this.trace = trace;
    }

    @Override
    public boolean onCommand(CommandSender qui, Command commande, String nom, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("liste")) {
            liste(qui);
            return true;
        }
        if (!(qui instanceof Player p)) {
            qui.sendMessage("§cDepuis la console : liste seulement.");
            return true;
        }
        Location tete = p.getEyeLocation();
        switch (action) {
            case "poser" -> {
                if (args.length < 2) return false;
                try {
                    int niveau = Integer.parseInt(args[1]);
                    if (niveau < 1 || niveau > Lumiere.NIVEAU_MAX) throw new NumberFormatException();
                    faire(p, lumieres.poser(tete.getWorld().getName(), tete.getBlockX(), tete.getBlockY(), tete.getBlockZ(), 0,
                            niveau, Champs.nom(String.join(" ", Arrays.copyOfRange(args, 2, args.length))), p.getName()));
                } catch (NumberFormatException e) {
                    p.sendMessage("§cNiveau : de 1 à " + Lumiere.NIVEAU_MAX + ".");
                } catch (Champs.Invalide e) {
                    p.sendMessage("§c" + e.getMessage());
                }
            }
            case "retirer" -> autour(p, PORTEE_RETIRER).findFirst().ifPresentOrElse(
                    l -> faire(p, lumieres.retirer(List.of(l.id())).thenApply(
                            i -> i.genre() == Issue.Genre.FAITE ? Issue.faite(l.titre() + " retirée.") : i)),
                    () -> p.sendMessage("§cAucune lumière à moins de " + (int) PORTEE_RETIRER + " blocs."));
            case "montrer" -> montrer(p);
            default -> { return false; }
        }
        return true;
    }

    private Stream<Lumiere> autour(Player p, double rayon) {
        Location l = p.getEyeLocation();
        return lumieres.autour(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), rayon);
    }

    private void faire(Player p, CompletionStage<Issue> geste) {
        geste.thenAccept(i -> {
            p.sendMessage((i.genre() == Issue.Genre.FAITE ? "§a" : "§c") + i.detail());
            // une erreur aussi : le geste peut être fait en jeu et seulement absent du disque
            if (i.genre() != Issue.Genre.REFUSEE) trace.accept(p, i.detail());
        });
    }

    private void liste(CommandSender qui) {
        int total = lumieres.toutes().size();
        qui.sendMessage("§6Lumières posées : §f" + total + " §7(" + lumieres.allumees() + " allumées)");
        List<Lumiere> vues = (qui instanceof Player p ? autour(p, Double.MAX_VALUE) : lumieres.toutes().stream())
                .limit(LIGNES_MAX).toList();
        for (Lumiere l : vues) {
            qui.sendMessage("§f" + l.titre() + " §7: " + l.ou() + ", niveau " + l.niveau() + (l.allumee() ? "" : ", éteinte"));
        }
        if (total > vues.size()) qui.sendMessage("§7… et " + (total - vues.size()) + " de plus, plus loin ou dans d'autres mondes.");
    }

    /** Le repère du bloc lumière, comme avec l'objet en main, pour ce joueur seulement. Une lumière éteinte montre 0. */
    private void montrer(Player p) {
        long n = autour(p, PORTEE_MONTRER).limit(REPERES_MAX).count();
        p.sendMessage(n == 0 ? "§cAucune lumière à moins de " + (int) PORTEE_MONTRER + " blocs."
                : "§a" + n + (n == 1 ? " lumière montrée" : " lumières montrées") + " pendant 30 secondes.");
        cacher(p.getUniqueId());
        if (n == 0) return;
        int[] envois = {0};
        reperes.put(p.getUniqueId(), Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || envois[0]++ == REPERES_ENVOIS) {
                cacher(p.getUniqueId());
                return;
            }
            autour(p, PORTEE_MONTRER).limit(REPERES_MAX).forEach(l -> {
                Light bloc = (Light) Material.LIGHT.createBlockData();
                bloc.setLevel(l.allumee() ? l.niveau() : 0);
                p.spawnParticle(Particle.BLOCK_MARKER, l.ou().x() + 0.5, l.ou().y() + 0.5, l.ou().z() + 0.5, 1, 0, 0, 0, 0,
                        bloc, true);
            });
        }, 0, REPERES_TICS));
    }

    private void cacher(UUID joueur) {
        BukkitTask t = reperes.remove(joueur);
        if (t != null) t.cancel();
    }

    @Override
    public List<String> onTabComplete(CommandSender qui, Command commande, String nom, String[] args) {
        List<String> choix = args.length == 1 ? List.of("poser", "retirer", "liste", "montrer")
                : args.length == 2 && args[0].equalsIgnoreCase("poser") ? List.of("15", "12", "8", "4") : List.of();
        return choix.stream().filter(s -> s.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
