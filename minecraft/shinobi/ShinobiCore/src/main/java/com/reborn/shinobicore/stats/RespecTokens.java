package com.reborn.shinobicore.stats;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.character.repository.FichiersPersonnages;
import com.reborn.shinobicore.jetons.JetonsRegles;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Level;

/**
 * <b>Jetons de réinitialisation</b> des stats — un compteur par <b>compte joueur</b>
 * (UUID Minecraft), pas par personnage : un jeton acheté sert au perso de son choix.
 *
 * <p>Persisté dans {@code plugins/ShinobiCore/respec-tokens.yml}. Aucune dépendance
 * à la boutique : le staff et la console créditent par
 * {@link com.reborn.shinobicore.jetons.JetonsService} (Poste de garde ou {@code /stats jeton give}).
 *
 * <p>Un fichier illisible n'est <b>jamais</b> réécrit : tant qu'il n'est pas réparé, tout changement est refusé,
 * au lieu de remplacer les soldes de tout le monde par un fichier vide.
 *
 * <p>Mode ({@code stats.respec}) : {@code TOKEN} (défaut, un jeton par respec),
 * {@code FREE} (phase de test) ou {@code STAFF} (réservé au staff). Le staff
 * ({@code shinobicore.stats.admin}) réinitialise toujours gratuitement.
 */
public final class RespecTokens {

    public enum Mode { TOKEN, FREE, STAFF }

    public static final String ILLISIBLE = "Le fichier des jetons est illisible : rien n'a changé (détail dans la console).";

    private final ShinobiCore plugin;
    private final File file;
    private final YamlConfiguration yaml = new YamlConfiguration();
    private final boolean lisible;

    /** @param ok faux : le fichier n'a pas pu être écrit, le solde est resté à {@code avant} */
    public record Changement(boolean ok, int avant, int apres) { }

    public RespecTokens(ShinobiCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "respec-tokens.yml");
        this.lisible = charger();
    }

    private boolean charger() {
        if (!file.isFile()) return true;
        try {
            yaml.load(file);
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getLogger().log(Level.SEVERE, "respec-tokens.yml est illisible : les jetons de réinitialisation sont"
                    + " bloqués et le fichier n'est pas touché. Répare-le puis redémarre.", e);
            return false;
        }
    }

    public boolean lisible() { return lisible; }

    public Mode mode() {
        String raw = plugin.getConfig().getString("stats.respec", "TOKEN");
        try {
            return Mode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Mode.TOKEN;
        }
    }

    public int get(UUID player) {
        return Math.max(0, yaml.getInt(player.toString(), 0));
    }

    /** Écrit le solde ; {@link JetonsRegles#solde} fixe les limites. */
    public Changement fixer(UUID player, int n) {
        int avant = get(player), apres = Math.max(0, n);
        if (!lisible) return new Changement(false, avant, avant);
        yaml.set(player.toString(), apres == 0 ? null : apres);
        try {
            FichiersPersonnages.ecritureAtomique(file.toPath(), yaml.saveToString());
        } catch (IOException e) {
            yaml.set(player.toString(), avant == 0 ? null : avant);
            plugin.getLogger().log(Level.WARNING, "respec-tokens.yml : sauvegarde impossible, solde inchangé", e);
            return new Changement(false, avant, avant);
        }
        return new Changement(true, avant, apres);
    }

    /** Consomme un jeton s'il y en a un ; faux si le solde est vide ou n'a pas pu être écrit. */
    public boolean tryConsume(UUID player) {
        int have = get(player);
        return have > 0 && fixer(player, have - 1).ok();
    }
}
