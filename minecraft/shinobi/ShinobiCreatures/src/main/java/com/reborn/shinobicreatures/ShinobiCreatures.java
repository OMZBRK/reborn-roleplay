package com.reborn.shinobicreatures;

import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.ia.Cibles;
import com.reborn.shinobicreatures.ia.Coups;
import com.reborn.shinobicreatures.ia.Milieu;
import com.reborn.shinobicreatures.monde.Apparitions;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Joueurs;
import com.reborn.shinobicreatures.monde.MemoireZones;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.monde.Troupe;
import com.reborn.shinobicreatures.monde.Veille;
import com.reborn.shinobicreatures.panel.EtatPanel;
import com.reborn.shinobicreatures.panel.Ordres;
import com.reborn.shinobicreatures.panel.PontCreatures;
import com.reborn.shinobicreatures.regles.GestionRegles;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.SauvegardeRegles;
import com.reborn.shinobicreatures.reseau.Diffusion;
import com.reborn.shinobicreatures.reseau.MessageCreature;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * La faune du serveur (docs/technique/CREATURES.md). Livré éteint : tant qu'aucun monde n'est autorisé sur le panel, rien
 * n'apparaît tout seul. Ne touche jamais à une entité qui n'est pas à lui.
 */
public final class ShinobiCreatures extends JavaPlugin implements Listener {

    private static final String CONSOLE = "RebornConsole";
    private static final List<String> ORIGINE = List.of("sanglier", "loup_blanc");

    private Reglages reglages;
    private Catalogue catalogue = Catalogue.vide();
    /** Augmente quand les espèces ou les mondes changent : le panel sait alors qu'il doit relire le détail. */
    private int lecture = 1;
    private int tick;

    private ExecutorService disque;
    private GestionRegles gestion;
    private Registre registre;
    private MemoireZones zones;
    private Troupe troupe;
    private Veille veille;
    private Apparitions apparitions;
    private Diffusion diffusion;
    private EtatPanel etatPanel;
    private Ordres ordres;

    @Override
    public void onEnable() {
        relireLesFichiers();
        disque = Executors.newSingleThreadExecutor(r -> new Thread(r, "ShinobiCreatures-disque"));
        gestion = new GestionRegles(new SauvegardeRegles(getDataFolder().toPath(), getLogger()::warning), disque,
                this::surLeFilPrincipal, System::currentTimeMillis, getLogger()::warning);

        registre = new Registre();
        Joueurs joueurs = new Joueurs();
        zones = new MemoireZones(() -> ThreadLocalRandom.current().nextDouble(), tick);
        troupe = new Troupe(registre, zones);
        Cibles cibles = new Cibles(EtatService::get, getServer().getPluginManager()::callEvent);
        Coups coups = new Coups();
        troupe.milieu(new Milieu(() -> reglages, gestion::regles, registre, joueurs, cibles, coups));
        veille = new Veille(registre, joueurs, troupe, () -> reglages, gestion::regles, System::currentTimeMillis);
        apparitions = new Apparitions(registre, joueurs, zones, troupe, troupe::retirer, () -> reglages, () -> catalogue,
                gestion::regles, (w, x, y, z) -> w.getBiome(x, y, z).getKey().getKey());
        gestion.ecouter((avant, apres) -> Apparitions.changement(zones, avant, apres, tick));
        diffusion = new Diffusion(this, registre);
        etatPanel = new EtatPanel(gestion, registre, () -> catalogue, () -> lecture, System.currentTimeMillis());
        ordres = new Ordres(gestion, registre, troupe, troupe, () -> catalogue, () -> reglages, EtatService::get,
                System::currentTimeMillis);

        getServer().getMessenger().registerOutgoingPluginChannel(this, MessageCreature.CANAL);
        getServer().getPluginManager().registerEvents(
                new Ecouteur(this, registre, troupe, diffusion, cibles, coups, () -> tick), this);
        getServer().getPluginManager().registerEvents(this, this);
        int restes = troupe.ramasser();
        if (restes > 0) getLogger().info(restes + " créature(s) sans maître retirée(s).");
        getServer().getScheduler().runTaskTimer(this, this::vivre, 1, 1);
        brancherLePanel();

        Regles r = gestion.regles();
        getLogger().info(catalogue.toutes().size() + " espèce(s). Apparitions "
                + (r.pause() ? "en pause" : "en marche dans " + r.mondes().size() + " monde(s)") + ".");
    }

    @Override
    public void onDisable() {
        if (disque != null) {
            disque.shutdown();
            try {
                if (!disque.awaitTermination(10, TimeUnit.SECONDS)) getLogger().warning("L'écriture des réglages traîne.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            gestion.arreter();
        }
        if (troupe != null) troupe.retirer(c -> true);
    }

    /* ================================================================ un tick */

    /** La seule boucle du plugin. Sans créature ni monde autorisé, elle ne fait presque rien. */
    private void vivre() {
        int t = ++tick;
        troupe.tick(t);
        if (t % 20 == 0) veille.passer(t);
        List<Creature> eveillees = veille.eveillees();
        for (int i = 0; i < eveillees.size(); i++) {
            Creature c = eveillees.get(i);
            if (c.morte() || c.enPanne() || !c.corps().isValid()) continue;
            try {
                c.cerveau().tick(t);
            } catch (RuntimeException e) {   // une créature en panne ne doit pas arrêter les autres
                c.panne();
                getLogger().log(Level.SEVERE, "Créature « " + c.espece().id() + " » arrêtée après une erreur.", e);
            }
        }
        apparitions.tick(t);
        diffusion.vider(t);
    }

    /** Depuis le fil du disque. Pendant l'arrêt, plus rien à prévenir : {@code onDisable} finit le travail. */
    private void surLeFilPrincipal(Runnable r) {
        try {
            getServer().getScheduler().runTask(this, r);
        } catch (IllegalPluginAccessException arret) {
            getLogger().fine("Réponse abandonnée : le plugin s'arrête.");
        }
    }

    /* ================================================================ fichiers */

    private void relireLesFichiers() {
        Path dossier = getDataFolder().toPath();
        saveDefaultConfig();
        reglages = Reglages.lire(lire(dossier.resolve("config.yml")), a -> getLogger().warning("config.yml, " + a));
        Path especes = dossier.resolve("creatures");
        if (!Files.exists(especes)) ORIGINE.forEach(id -> saveResource("creatures/" + id + ".yml", false));
        catalogue = Catalogue.lire(especes, getLogger()::warning);
    }

    private String lire(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            getLogger().warning(p.getFileName() + " illisible, valeurs d'origine utilisées : " + e.getMessage());
            return "";
        }
    }

    /* ================================================================ panel */

    private void brancherLePanel() {
        if (!getServer().getPluginManager().isPluginEnabled(CONSOLE)) {
            getLogger().info("Sans " + CONSOLE + " : pas de réglage depuis le panel.");
            return;
        }
        try {
            if (PontCreatures.brancher(this, etatPanel, ordres)) return;
        } catch (LinkageError ancienne) {
            getLogger().fine(ancienne.toString());
        }
        getLogger().warning(CONSOLE + " est trop ancien pour régler les créatures : il faut la version 1.1.0.");
    }

    /** RebornConsole relancé à chaud : son service est neuf. */
    @EventHandler
    public void pluginActif(PluginEnableEvent e) {
        if (e.getPlugin().getName().equals(CONSOLE)) brancherLePanel();
    }

    @EventHandler
    public void mondeCharge(WorldLoadEvent e) { lecture++; }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void mondeDecharge(WorldUnloadEvent e) {
        lecture++;
        troupe.retirer(c -> c.corps().getWorld().equals(e.getWorld()));
        zones.mondeParti(e.getWorld().getName());
    }

    /* ================================================================ commande */

    @Override
    public boolean onCommand(CommandSender qui, Command commande, String nom, String[] args) {
        if (args.length != 1) return false;
        switch (args[0]) {
            case "recharger" -> {
                relireLesFichiers();
                lecture++;
                qui.sendMessage("Créatures relues : " + catalogue.toutes().size() + " espèce(s).");
                catalogue.toutes().values().forEach(r -> { if (r.probleme() != null) qui.sendMessage("- " + r.probleme()); });
                qui.sendMessage("Les créatures déjà présentes gardent leurs anciens réglages.");
            }
            case "etat" -> {
                Regles r = gestion.regles();
                qui.sendMessage("Créatures : " + registre.auto() + " apparue(s) sur " + r.plafondServeur() + ", "
                        + registre.staff() + " posée(s) par le staff.");
                qui.sendMessage("Apparitions " + (r.pause() ? "en pause" : "en marche") + ", mondes : "
                        + (r.mondes().isEmpty() ? "aucun" : String.join(", ", r.mondes())) + ".");
                if (gestion.alerte() != null) qui.sendMessage(gestion.alerte());
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender qui, Command commande, String nom, String[] args) {
        return args.length != 1 ? List.of()
                : List.of("recharger", "etat").stream().filter(s -> s.startsWith(args[0])).toList();
    }
}
