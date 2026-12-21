package com.reborn.shinobicore.corde;

import com.reborn.shinobicore.ShinobiCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>Corde de ligotage, outil d'essai visuel</b> (20/12) : {@code /ligoter <joueur> <haut|complet|off>} pose un état
 * <b>en mémoire</b> (perdu au redémarrage et à la déconnexion du ligoté) que le mod dessine (couche CordeLayer, pose
 * CordePose). <b>Aucun effet de jeu</b> : rien n'est bloqué, ni déplacement, ni action, ni technique.
 *
 * <p>Diffusion par {@link CordeProtocole#CANAL} : chaque seconde (et tout de suite après un changement), chaque joueur
 * dont le mod écoute le canal reçoit la liste complète des ligotés de son monde à moins de {@link #PORTEE} blocs, lui
 * compris, seulement si elle a changé depuis le dernier envoi (arrivée à portée, départ, changement, déconnexion).
 */
public final class LigoterService implements Listener {

    /** Au-delà de la distance de suivi des joueurs (48 par défaut sur Paper) : un identifiant en trop ne coûte rien. */
    static final double PORTEE = 96;

    private final ShinobiCore plugin;
    private final Map<UUID, CordeProtocole.Mode> liens = new ConcurrentHashMap<>();
    /** Dernière liste envoyée à chaque joueur (absent : rien d'envoyé, ou liste vide). */
    private final Map<UUID, Map<Integer, CordeProtocole.Mode>> envoye = new HashMap<>();
    private BukkitTask tache;

    public LigoterService(ShinobiCore plugin) {
        this.plugin = plugin;
    }

    public void demarrer() {
        var m = Bukkit.getMessenger();
        if (!m.isOutgoingChannelRegistered(plugin, CordeProtocole.CANAL)) {
            m.registerOutgoingPluginChannel(plugin, CordeProtocole.CANAL);
        }
        // un rechargement à chaud : les clients gardent les cordes d'avant ; la liste vide les libère (à l'arrêt, le
        // plugin est déjà désactivé et ne peut plus rien envoyer)
        byte[] vide = CordeProtocole.json(new TreeMap<>()).getBytes(StandardCharsets.UTF_8);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getListeningPluginChannels().contains(CordeProtocole.CANAL)) continue;
            try { p.sendPluginMessage(plugin, CordeProtocole.CANAL, vide); } catch (Exception ignored) { }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        PluginCommand c = plugin.getCommand("ligoter");
        if (c != null) {
            LigoterCommand ex = new LigoterCommand(this);
            c.setExecutor(ex);
            c.setTabCompleter(ex);
        } else plugin.getLogger().warning("Command 'ligoter' is not declared in plugin.yml.");
        tache = Bukkit.getScheduler().runTaskTimer(plugin, this::diffuser, 40L, 20L);
    }

    public void arreter() {
        if (tache != null) { tache.cancel(); tache = null; }
        HandlerList.unregisterAll(this);
        liens.clear();
        envoye.clear();
    }

    /** Variante portée par ce joueur, {@code null} s'il n'est pas ligoté. */
    public CordeProtocole.Mode mode(UUID compte) { return liens.get(compte); }

    public Map<UUID, CordeProtocole.Mode> liens() { return Collections.unmodifiableMap(liens); }

    /** Ligote ({@code mode} non nul) ou libère ({@code null}) ; diffusé tout de suite. */
    public void poser(Player p, CordeProtocole.Mode mode) {
        if (mode == null) liens.remove(p.getUniqueId());
        else liens.put(p.getUniqueId(), mode);
        diffuser();
    }

    /** Envoie à chaque joueur à l'écoute la liste qu'il doit voir, si elle a changé. */
    void diffuser() {
        if (liens.isEmpty() && envoye.isEmpty()) return;   // personne de ligoté, rien d'envoyé à retirer
        Map<Player, Location> ligotes = new HashMap<>();
        for (UUID id : liens.keySet()) {
            Player l = Bukkit.getPlayer(id);
            if (l != null && l.isOnline()) ligotes.put(l, l.getLocation());
        }
        for (Player v : Bukkit.getOnlinePlayers()) {
            if (!v.getListeningPluginChannels().contains(CordeProtocole.CANAL)) continue;
            Location lv = v.getLocation();
            Map<Integer, CordeProtocole.Mode> vue = new TreeMap<>();
            for (Map.Entry<Player, Location> e : ligotes.entrySet()) {
                Location ll = e.getValue();
                if (ll.getWorld() == null || !ll.getWorld().equals(lv.getWorld())) continue;
                if (!CordeProtocole.aPortee(ll.getX() - lv.getX(), ll.getY() - lv.getY(), ll.getZ() - lv.getZ(), PORTEE)) continue;
                CordeProtocole.Mode m = liens.get(e.getKey().getUniqueId());
                if (m != null) vue.put(e.getKey().getEntityId(), m);
            }
            Map<Integer, CordeProtocole.Mode> avant = envoye.get(v.getUniqueId());
            if (avant == null ? vue.isEmpty() : avant.equals(vue)) continue;
            try {
                v.sendPluginMessage(plugin, CordeProtocole.CANAL, CordeProtocole.json(vue).getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {
                continue;   // canal pas encore déclaré : on réessaie à la seconde suivante
            }
            if (vue.isEmpty()) envoye.remove(v.getUniqueId());
            else envoye.put(v.getUniqueId(), vue);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent ev) {
        UUID id = ev.getPlayer().getUniqueId();
        envoye.remove(id);
        if (liens.remove(id) != null) {
            // après la sortie effective, pour que le partant ne soit plus compté parmi les joueurs en ligne
            Bukkit.getScheduler().runTask(plugin, this::diffuser);
        }
    }
}
