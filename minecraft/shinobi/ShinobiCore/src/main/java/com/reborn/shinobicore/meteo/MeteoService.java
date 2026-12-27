package com.reborn.shinobicore.meteo;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.KoService;
import com.reborn.shinobicore.panel.FichierJson;
import com.reborn.shinobicore.panel.ModuleStaff;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * La météo du serveur : garde ce que {@code /meteo} et le panel ont posé ({@link Meteos}), résout celle de chaque joueur et
 * l'envoie au mod client (mod-hud {@code MeteoClient}) sur le canal {@code reborn:meteo}.
 *
 * <p><b>Paquet</b> = {@code byte type} + {@code float intensité} 0..1 (DataOutputStream, big-endian) — contrat miroir de
 * {@code MeteoPayload} côté mod (un mod plus ancien ignore les types 4 et 5). Renvoyé à la reconnexion et à chaque
 * changement de la météo effective d'un joueur (il entre dans une zone…).
 *
 * <p><b>Effets de jeu</b> (facultatifs, {@code meteo.effets.*}) : ralentissement à découvert dans le blizzard (défaut
 * -8 % à 100 %), rien pour la tempête de sable.
 *
 * <p>Seul ce que pose le panel survit à un redémarrage ({@code meteo-zones.json}).
 */
public final class MeteoService implements Listener {

    public static final String CHANNEL = "reborn:meteo";
    private static final NamespacedKey CLE_LENTEUR = new NamespacedKey("reborn", "meteo");

    private final ShinobiCore plugin;
    private final FichierJson fichier;
    private final Meteos meteos = new Meteos();
    /** Dernière météo effective envoyée à chaque joueur : {type, intensité}. */
    private final Map<UUID, float[]> envoyees = new HashMap<>();
    private final Map<UUID, Double> lenteurs = new HashMap<>();

    public MeteoService(ShinobiCore plugin, FichierJson fichier) {
        this.plugin = plugin;
        this.fichier = fichier;
        meteos.lire(fichier);
        meteos.expirer(System.currentTimeMillis());   // échéance passée pendant l'arrêt
        meteos.ecrire(fichier);
        var m = Bukkit.getMessenger();
        if (!m.isOutgoingChannelRegistered(plugin, CHANNEL)) m.registerOutgoingPluginChannel(plugin, CHANNEL);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // Résolution de la météo effective (zones, échéances, effets) deux fois par seconde.
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 10L);
    }

    Meteos meteos() { return meteos; }

    public ModuleStaff panel() {
        return new MeteoPanel(meteos, () -> Bukkit.getWorlds().stream().map(World::getName).toList(), this::appliquer,
                System::currentTimeMillis);
    }

    /** Montre tout de suite un changement aux joueurs, et écrit ce qui vient du panel ; vrai une fois sur le disque. */
    CompletableFuture<Boolean> appliquer() {
        tick();
        return meteos.ecrire(fichier);
    }

    /* ------------------------------------------------------------------ résolution */

    /**
     * Type de la météo à cet endroit ({@link Meteo#CLAIR}, {@link Meteo#PLUIE}…), celle de tout le monde : zones, monde,
     * serveur, sans les météos individuelles (invisibles des autres). Lu par les traces de pas (lot 4, étape C).
     */
    public int typeLieu(Location l) { return (int) meteos.auLieu(l.getWorld().getName(), l.getX(), l.getZ(), bord())[0]; }

    private float[] effective(Player p) {
        Location l = p.getLocation();
        return meteos.effective(p.getUniqueId(), l.getWorld().getName(), l.getX(), l.getZ(), bord());
    }

    private double bord() { return Math.max(0.01, Math.min(0.9, plugin.getConfig().getDouble("meteo.zone-bord", 0.25))); }

    private void tick() {
        if (meteos.expirer(System.currentTimeMillis())) meteos.ecrire(fichier);

        KoService ko = Bukkit.getServicesManager().load(KoService.class);
        for (Player p : Bukkit.getOnlinePlayers()) {
            float[] eff = effective(p);
            float[] avant = envoyees.get(p.getUniqueId());
            if (avant == null || avant[0] != eff[0] || Math.abs(avant[1] - eff[1]) > 0.03f
                    || (eff[1] == 0f && avant[1] != 0f)) {
                envoyees.put(p.getUniqueId(), eff);
                if (avant != null || eff[0] != Meteo.CLAIR) envoyer(p, (byte) eff[0], eff[1]);
            }
            effets(p, (byte) eff[0], eff[1], ko);
        }
    }

    /** Effets de jeu sobres : ralentissement à découvert (blizzard ; tempête de sable si réglé). */
    private void effets(Player p, byte type, float i, KoService ko) {
        double l = 0;
        if (type == Meteo.BLIZZARD) l = plugin.getConfig().getDouble("meteo.effets.blizzard-lenteur", 0.08);
        else if (type == Meteo.TEMPETE_SABLE) l = plugin.getConfig().getDouble("meteo.effets.tempete-sable-lenteur", 0.0);
        l = Math.max(0, Math.min(0.5, l)) * i;
        GameMode gm = p.getGameMode();
        if (l > 0.001 && (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR
                || (ko != null && ko.isOutOfPlay(p.getUniqueId())) || !decouvert(p))) l = 0;
        Double avant = lenteurs.get(p.getUniqueId());
        if (l <= 0.001) {
            if (avant != null) { retirerLenteur(p); lenteurs.remove(p.getUniqueId()); }
            return;
        }
        if (avant != null && Math.abs(avant - l) < 0.005) return;
        AttributeInstance a = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        retirerLenteur(p);
        a.addTransientModifier(new AttributeModifier(CLE_LENTEUR, -l, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY));
        lenteurs.put(p.getUniqueId(), l);
    }

    /** À découvert : rien au-dessus de la tête jusqu'au ciel. */
    private static boolean decouvert(Player p) {
        Location e = p.getEyeLocation();
        return e.getWorld().getHighestBlockYAt(e.getBlockX(), e.getBlockZ()) <= e.getBlockY();
    }

    private static void retirerLenteur(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        for (AttributeModifier m : a.getModifiers().toArray(new AttributeModifier[0])) {
            if (CLE_LENTEUR.equals(m.getKey())) a.removeModifier(m);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        envoyees.remove(p.getUniqueId());
        retirerLenteur(p);
        // délai : le client doit avoir fini d'annoncer ses canaux (sinon le message est ignoré)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            float[] eff = effective(p);
            envoyees.put(p.getUniqueId(), eff);
            if (eff[0] != Meteo.CLAIR) envoyer(p, (byte) eff[0], eff[1]);
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        // une météo individuelle ne survit pas à la déconnexion (on retombe sur la zone, le monde ou la globale)
        meteos.joueur(id, null);
        envoyees.remove(id);
        if (lenteurs.remove(id) != null) retirerLenteur(e.getPlayer());
    }

    /** Envoie la météo à un joueur (sans effet si son client n'a pas le mod). */
    public void envoyer(Player p, byte type, float intensite) {
        ByteArrayOutputStream b = new ByteArrayOutputStream(5);
        try (DataOutputStream out = new DataOutputStream(b)) {
            out.writeByte(type);
            out.writeFloat(intensite);
        } catch (IOException ex) {
            return;
        }
        try { p.sendPluginMessage(plugin, CHANNEL, b.toByteArray()); } catch (Exception ignored) { }
    }
}
