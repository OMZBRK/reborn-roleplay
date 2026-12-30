package com.reborn.shinobicore.inventory;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.LeafTestManager;
import com.reborn.shinobicore.character.repository.FichiersPersonnages;
import com.reborn.shinobicore.concentration.plaque.PlaqueRegles;
import com.reborn.shinobicore.journal.Journal;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Placements <b>par défaut pour tous</b> des objets portés (29/12) : le staff règle un modèle dans l'écran de
 * repositionnement, tout le monde le voit ainsi, sauf qui a réglé le sien. Fichier {@code placements.yml} ; table entière
 * envoyée sur {@value #CANAL} à la connexion et à chaque changement. Le droit est vérifié ici, jamais cru sur parole.
 */
final class PlacementsServeur implements Listener, TabExecutor {

    static final String CANAL = "reborn:placements";
    /** Au-delà, ce n'est plus un réglage d'objets : la table part en entier à chaque joueur. */
    static final int MAX = 500;
    private static final int JSON_MAX = 512;
    private static final String FICHIER = "placements.yml";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    record Entree(Placement placement, String par, String le) {}

    private final ShinobiCore plugin;
    private final Map<String, Entree> table = new TreeMap<>();
    private final PlaqueRegles.Limiteur<UUID> debit = new PlaqueRegles.Limiteur<>(5, 1000);

    PlacementsServeur(ShinobiCore plugin) { this.plugin = plugin; }

    void demarrer() {
        charger();
        var m = Bukkit.getMessenger();
        if (!m.isOutgoingChannelRegistered(plugin, CANAL)) m.registerOutgoingPluginChannel(plugin, CANAL);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("placements");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    /* ================================================================ fichier */

    private void charger() {
        table.clear();
        Path f = plugin.getDataFolder().toPath().resolve(FICHIER);
        if (!Files.isRegularFile(f)) return;
        List<String> refuses = new ArrayList<>();
        try {
            table.putAll(lire(Files.readString(f, StandardCharsets.UTF_8), refuses));
        } catch (IOException | InvalidConfigurationException e) {
            refuses.add("fichier illisible : " + e.getMessage());
        }
        if (refuses.isEmpty()) {
            plugin.getLogger().info("[placements] " + table.size() + " placement(s) par défaut.");
            return;
        }
        // Le prochain enregistrement réécrit le fichier : ce qui n'a pas été compris est mis de côté d'abord.
        plugin.getLogger().warning("[placements] Ignoré dans " + FICHIER + " (copie dans " + FICHIER + ".a-corriger) : " + String.join(" ; ", refuses));
        try {
            Files.copy(f, f.resolveSibling(FICHIER + ".a-corriger"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().warning("[placements] Copie impossible : " + e.getMessage());
        }
    }

    static Map<String, Entree> lire(String yaml, List<String> refuses) throws InvalidConfigurationException {
        Map<String, Entree> r = new LinkedHashMap<>();
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(yaml);
        // Tout ce qui n'est pas compris est signalé : le prochain enregistrement réécrit le fichier.
        List<?> l = y.getList("placements");
        if (l == null) {
            refuses.add(yaml.isBlank() ? "fichier vide" : "pas de liste « placements: »");
            return r;
        }
        for (Object e : l) {
            if (!(e instanceof Map<?, ?> m)) {
                refuses.add("ligne qui n'est pas un placement : " + e);
                continue;
            }
            String modele = texte(m.get("modele"));
            Placement p = Placement.cle(modele) ? Placement.lireMap(m) : null;
            if (p == null || r.size() >= MAX) refuses.add(modele.isEmpty() ? "entrée sans modèle" : modele);
            else r.put(modele, new Entree(p, texte(m.get("par")), texte(m.get("le"))));
        }
        return r;
    }

    static String ecrire(Map<String, Entree> table) {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of(
            "Placements par défaut des objets portés, réglés en jeu par le staff (écran de repositionnement).",
            "Écrit par ShinobiCore. Après une retouche à la main : /placements recharger.",
            "modele : suivi de @tete pour un objet porté sur la tête (masque, bandeau, chapeau).",
            "ancre : " + String.join(", ", new java.util.TreeSet<>(Placement.ANCRES)) + " ; position en blocs (-4 à 4) ;",
            "rotation en degrés ; taille de 0.05 à 5."));
        List<Map<String, Object>> l = new ArrayList<>();
        table.forEach((modele, e) -> {
            Placement p = e.placement();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("modele", modele);
            m.put("ancre", p.ancre());
            m.put("position", List.of(p.x(), p.y(), p.z()));
            m.put("rotation", List.of(p.rx(), p.ry(), p.rz()));
            m.put("taille", p.taille());
            if (!e.par().isEmpty()) m.put("par", e.par());
            if (!e.le().isEmpty()) m.put("le", e.le());
            l.add(m);
        });
        y.set("placements", l);
        return y.saveToString();
    }

    private static String texte(Object o) { return o == null ? "" : o.toString(); }

    /* ================================================================ réception */

    /** Ordre lu dans un message du mod. {@code placement} null = oublier. */
    record Ordre(String modele, Placement placement) {}

    /** {@code placement:defaut:<modele>:<json>} ou {@code placement:oublier:<modele>} ; null si irrecevable. */
    static Ordre lireOrdre(String msg) {
        if (msg.startsWith("placement:oublier:")) {
            String modele = msg.substring("placement:oublier:".length()).trim();
            return Placement.cle(modele) ? new Ordre(modele, null) : null;
        }
        if (!msg.startsWith("placement:defaut:")) return null;
        int j = msg.indexOf(":{");   // l'id contient lui-même un « : »
        if (j < "placement:defaut:".length() || msg.length() - j > JSON_MAX) return null;
        String modele = msg.substring("placement:defaut:".length(), j).trim();
        Placement p = Placement.lireJson(msg.substring(j + 1));
        return p == null || !Placement.cle(modele) ? null : new Ordre(modele, p);
    }

    void recevoir(Player p, String msg) {
        if (!debit.essayer(p.getUniqueId(), System.currentTimeMillis())) return;
        if (!LeafTestManager.staff(p)) {
            Notifs.msg(p, "refus", null, "Réservé au staff", null);
            return;
        }
        Ordre o = lireOrdre(msg);
        if (o == null) {
            Notifs.msg(p, "refus", null, "Placement refusé", "valeur illisible ou hors limites");
            return;
        }
        String refus = appliquer(p, o);
        if (refus != null) Notifs.msg(p, "refus", null, "Placement refusé", refus);
        else Notifs.msg(p, "info", null, o.placement() == null ? "Placement oublié" : "Placement par défaut enregistré", o.modele());
    }

    /** Applique, enregistre, journalise et envoie à tous ; renvoie la raison d'un refus, ou null. */
    private String appliquer(CommandSender s, Ordre o) {
        if (o.placement() == null) {
            if (table.remove(o.modele()) == null) return "aucun placement par défaut pour ce modèle";
        } else {
            if (table.size() >= MAX && !table.containsKey(o.modele())) return "déjà " + MAX + " modèles réglés";
            table.put(o.modele(), new Entree(o.placement(), s.getName(), LocalDateTime.now().format(DATE)));
        }
        try {   // réglage rare du staff, petit fichier : écrit tout de suite
            FichiersPersonnages.ecritureAtomique(plugin.getDataFolder().toPath().resolve(FICHIER), ecrire(table));
        } catch (IOException e) {
            plugin.getLogger().warning("[placements] " + FICHIER + " non écrit (réglage gardé jusqu'au redémarrage) : " + e.getMessage());
        }
        String action = o.placement() == null ? "PLACEMENT_OUBLIE" : "PLACEMENT_DEFAUT";
        String detail = o.modele() + (o.placement() == null ? "" : " → " + o.placement().compact());
        Journal.entree(Categorie.STAFF, action).acteur(s).detail(detail).ecrire();
        if (s instanceof Player p && plugin.staffPanel() != null) plugin.staffPanel().log(p, "staff", action, detail);
        envoyerATous();
        return null;
    }

    /* ================================================================ envoi */

    /** Table au format du mod ; {@code staff} : ce joueur peut régler (affichage du bouton seulement). */
    static String json(Map<String, Entree> table, boolean staff) {
        JsonObject o = new JsonObject();
        if (staff) o.addProperty("@staff", true);
        table.forEach((k, e) -> o.add(k, e.placement().json()));
        return o.toString();
    }

    private void envoyer(Player p) {
        if (p.isOnline() && p.getListeningPluginChannels().contains(CANAL)) {
            p.sendPluginMessage(plugin, CANAL, json(table, LeafTestManager.staff(p)).getBytes(StandardCharsets.UTF_8));
        }
    }

    private void envoyerATous() {
        for (Player p : Bukkit.getOnlinePlayers()) envoyer(p);
    }

    @EventHandler
    public void onCanal(PlayerRegisterChannelEvent e) {
        if (CANAL.equals(e.getChannel())) envoyer(e.getPlayer());
    }

    /** Filet : canal déjà annoncé avant l'entrée en jeu (pas d'évènement), ou droits posés juste après. */
    @EventHandler
    public void onArrivee(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> envoyer(p), 30L);
    }

    @EventHandler
    public void onDepart(PlayerQuitEvent e) { debit.oublier(e.getPlayer().getUniqueId()); }

    /* ================================================================ commande */

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!LeafTestManager.staff(s)) {
            s.sendMessage("§cRéservé au staff.");
            return true;
        }
        switch (a.length == 0 ? "liste" : a[0].toLowerCase(Locale.ROOT)) {
            case "liste" -> {
                if (table.isEmpty()) s.sendMessage("§7Aucun placement par défaut : l'écran de repositionnement les règle.");
                table.forEach((k, e) -> s.sendMessage("§f" + k + " §7" + e.placement().compact()
                    + (e.par().isEmpty() ? "" : " §8(" + e.par() + ", " + e.le() + ")")));
            }
            case "oublier" -> {
                String refus = a.length < 2 ? "usage : /placements oublier <modele>" : appliquer(s, new Ordre(a[1], null));
                s.sendMessage(refus == null ? "§aPlacement oublié : " + a[1] : "§c" + refus);
            }
            case "recharger" -> {
                charger();
                envoyerATous();
                s.sendMessage("§a" + table.size() + " placement(s) par défaut relus et envoyés.");
            }
            default -> s.sendMessage("§7/placements [liste | oublier <modele> | recharger]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!LeafTestManager.staff(s)) return List.of();
        if (a.length == 1) return List.of("liste", "oublier", "recharger").stream().filter(x -> x.startsWith(a[0].toLowerCase(Locale.ROOT))).toList();
        if (a.length == 2 && a[0].equalsIgnoreCase("oublier")) return table.keySet().stream().filter(x -> x.contains(a[1].toLowerCase(Locale.ROOT))).toList();
        return List.of();
    }
}
