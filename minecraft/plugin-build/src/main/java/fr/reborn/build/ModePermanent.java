package fr.reborn.build;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Créatif à la connexion, à la reconnexion, à chaque changement de monde et à la réapparition.
 *
 * <p>Deux mécanismes, parce que les retours en survie ont deux origines : Multiverse demande le mode du monde un tick
 * après l'arrivée (un événement, donc refusable), alors que le mode par défaut de server.properties est donné à un
 * nouveau joueur sans aucun événement (il faut donc le corriger après coup).
 */
final class ModePermanent implements Listener {

    private static final Component REFUS =
            Component.text("Le serveur build reste en créatif.", NamedTextColor.GOLD);

    /** Ticks sans message après une connexion, un changement de monde ou une réapparition. */
    private static final int SILENCE = 10;

    private final Plugin plugin;
    /** Tick de la dernière arrivée de chaque joueur en ligne. */
    private final Map<UUID, Integer> arrivees = new HashMap<>();

    ModePermanent(Plugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void changementDeMode(PlayerGameModeChangeEvent e) {
        if (RegleMode.permis(e.getNewGameMode())) return;
        e.setCancelled(true);
        // Multiverse et /gamemode d'Essentials ont la même cause (PLUGIN) : on se tait juste après une arrivée, où c'est
        // Multiverse ; le reste du temps le joueur l'a demandé, et Essentials lui annonce un changement qui n'a pas eu lieu.
        // Pas d'arrivée connue : le joueur se connecte encore, rien ne peut lui être envoyé.
        Integer arrivee = arrivees.get(e.getPlayer().getUniqueId());
        if (arrivee != null && plugin.getServer().getCurrentTick() - arrivee >= SILENCE) e.getPlayer().sendActionBar(REFUS);
    }

    @EventHandler
    public void depart(PlayerQuitEvent e) {
        arrivees.remove(e.getPlayer().getUniqueId());
    }

    /** À la connexion : toujours le créatif, même pour qui est parti en spectateur. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void connexion(PlayerJoinEvent e) {
        e.getPlayer().setGameMode(GameMode.CREATIVE);
        verifierApres(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void changementDeMonde(PlayerChangedWorldEvent e) {
        verifierApres(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reapparition(PlayerRespawnEvent e) {
        verifierApres(e.getPlayer());
    }

    /** Deux ticks plus tard : après Multiverse, qui agit au tick suivant. */
    void verifierApres(Player joueur) {
        arrivees.put(joueur.getUniqueId(), plugin.getServer().getCurrentTick());
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> verifier(joueur), 2L);
    }

    private void verifier(Player joueur) {
        if (joueur.isOnline() && !RegleMode.permis(joueur.getGameMode())) joueur.setGameMode(GameMode.CREATIVE);
    }
}
