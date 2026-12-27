package fr.reborn.console;

import fr.reborn.console.carte.ModuleCarte;
import fr.reborn.console.pont.PontPanel;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Relie la console du serveur au panel staff (docs/design/PANEL_V3.md §6). Le serveur appelle l'API : aucun port ouvert,
 * aucun RCON. Aucune dépendance à ShinobiCore, dont seul le {@code config.yml} est lu.
 *
 * <p>Les autres plugins peuvent s'y brancher par {@link PontPanel}, un service de Bukkit (docs/technique/CREATURES.md §4).
 */
public final class RebornConsole extends JavaPlugin {

    private static final long UNE_SECONDE = 20;

    private Reglages reglages;
    /** Pourquoi le plugin ne fait rien, ou null s'il est en marche. */
    private String probleme;
    private ReglesCommande regles;
    private Masquage masquage;
    private Lanceur lanceur;
    private Capture capture;
    private Liaison liaison;
    private Modules modules;
    /** Null si {@code carte.actif} est faux. */
    private ModuleCarte carte;
    private volatile Etat etat;

    @Override
    public void onEnable() {
        // En premier : un module se branche même si la liaison n'est pas configurée.
        modules = new Modules(getLogger());
        getServer().getPluginManager().registerEvents(modules, this);
        getServer().getServicesManager().register(PontPanel.class, modules, this, ServicePriority.Normal);

        saveDefaultConfig();
        probleme = lireReglages();
        if (probleme != null) {
            getLogger().warning("Console non reliée au panel : " + probleme + ".");
            return;
        }
        if (reglages.enClair()) {
            getLogger().warning("api-url est en http : les lignes de la console voyagent en clair. Passer en https.");
        }

        regles = new ReglesCommande(reglages.commandes(), reglages.toujoursRefusees());
        masquage = new Masquage(List.of(reglages.secret()));
        lanceur = new Lanceur(texte -> getServer().dispatchCommand(getServer().getConsoleSender(), texte), masquage,
                getLogger());
        getServer().getPluginManager().registerEvents(lanceur, this);
        Tampon tampon = new Tampon(masquage);
        capture = new Capture(tampon);
        capture.brancher();
        Pont pont = new Pont(modules, reglages.commandes(), masquage,
                tache -> getServer().getScheduler().runTask(this, tache), getLogger());
        modules.suivre(pont::relie);
        getServer().getScheduler().runTaskTimer(this, () -> {
            etat = Etat.lire(getServer());
            pont.relever();
        }, UNE_SECONDE, UNE_SECONDE);
        etat = Etat.lire(getServer());
        liaison = new Liaison(reglages, regles, tampon, () -> etat, this::programmer, pont, getLogger());
        liaison.demarrer();
        if (reglages.carte()) {
            carte = new ModuleCarte(getServer(), getPluginMeta().getVersion(), getDataPath().resolve("carte"),
                    new ApiJeu(reglages.serveur(), reglages.secret()), reglages.adresseTuiles(), getLogger());
            modules.brancher(this, carte);
            getServer().getScheduler().runTaskTimer(this, carte::tic, 1, 1);
        }
        getLogger().info("Liaison avec le panel : serveur « " + reglages.serveur() + " », commandes "
                + (reglages.commandes() ? "acceptées." : "coupées."));
    }

    @Override
    public void onDisable() {
        if (carte != null) carte.arreter();
        if (liaison != null) liaison.arreter();
        if (capture != null) capture.debrancher();
    }

    /** Remplit {@link #reglages} ; rend ce qui empêche de démarrer, ou null. */
    private String lireReglages() {
        YamlConfiguration siens;
        try {
            siens = charger(new File(getDataFolder(), "config.yml"));
        } catch (IOException e) {
            return e.getMessage();
        }
        // Un config.yml de ShinobiCore cassé ne gêne que si l'on a besoin de lui.
        YamlConfiguration shinobi = new YamlConfiguration();
        String remarque = "";
        try {
            shinobi = charger(new File(getDataFolder().getParentFile(), "ShinobiCore/config.yml"));
        } catch (IOException e) {
            remarque = " ; " + e.getMessage();
        }
        reglages = Reglages.lire(siens, shinobi, System::getenv);
        return reglages.probleme() == null ? null : reglages.probleme() + remarque;
    }

    /**
     * Fichier absent : réglages vides. L'erreur du lecteur YAML n'est jamais recopiée : elle cite la ligne fautive, et
     * donc peut-être le secret.
     */
    private static YamlConfiguration charger(File fichier) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        if (!fichier.isFile()) return yaml;
        try {
            yaml.load(fichier);
            return yaml;
        } catch (InvalidConfigurationException e) {
            throw new IOException(fichier.getParentFile().getName() + "/config.yml illisible (YAML invalide)");
        } catch (IOException e) {
            throw new IOException(fichier.getParentFile().getName() + "/config.yml impossible à lire");
        }
    }

    /** Appelé par le fil d'échange : la commande part au prochain tic du fil principal. */
    private void programmer(Commande c) {
        getServer().getScheduler().runTask(this, () -> liaison.rendre(lancer(c)));
    }

    private Resultat lancer(Commande c) {
        // Relu ici : le serveur a pu rester figé plus longtemps que la vie de la commande, et son vrai nom ne se lit
        // que sur ce fil.
        String refus = regles.refus(c, System.nanoTime(), this::vraiNom);
        if (refus != null) return Resultat.refusee(c, refus);

        String texte = c.commande().strip().replaceFirst("^/", "");
        getLogger().info(masquage.appliquer("[panel] " + Commande.nomCourt(c.acteur()) + " : /") + masquage.commande(texte));
        return lanceur.lancer(c, texte);
    }

    /** Le nom de la commande du serveur qui répond à ce nom, ou null. */
    private String vraiNom(String ecrit) {
        Command commande = getServer().getCommandMap().getCommand(ecrit);
        return commande == null ? null : commande.getName();
    }

    @Override
    public boolean onCommand(CommandSender qui, Command commande, String label, String[] args) {
        if (args.length != 1 || !args[0].equalsIgnoreCase("etat")) return false;
        qui.sendMessage("RebornConsole " + getPluginMeta().getVersion() + " : " + resume());
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender qui, Command commande, String label, String[] args) {
        return args.length == 1 ? List.of("etat") : List.of();
    }

    private String resume() {
        if (probleme != null) return "non relié, " + probleme + ".";
        Liaison.Suivi s = liaison.suivi();
        String liaisonDite = s.echecs() > 0 ? "coupé, " + s.raison()
                : s.derniereReponse() == 0 ? "connexion en cours"
                : s.ecoute() ? "relié, panel ouvert" : "relié, personne ne regarde";
        String derniere = s.derniereReponse() == 0 ? "aucune réponse reçue"
                : "dernière réponse il y a " + (System.currentTimeMillis() - s.derniereReponse()) / 1000 + " s";
        return liaisonDite + " ; " + derniere + " ; serveur « " + reglages.serveur() + " » ; commandes et ordres "
                + (reglages.commandes() ? "acceptés" : "coupés") + " ; " + modules.resume() + ".";
    }
}
