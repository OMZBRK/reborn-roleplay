package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.character.repository.FichiersPersonnages;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Places;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Reglages;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * {@code techniques.yml} : les valeurs livrées dans le jar, et par-dessus le fichier du serveur, qui ne contient que ce
 * que le staff change. Une mise à jour du plugin peut donc régler une nouvelle technique sans toucher aux choix du serveur.
 */
final class ReglagesTechniques {

    static final String FICHIER = "techniques.yml";

    private final File fichier;
    private final YamlConfiguration livre;
    private final Logger log;
    private YamlConfiguration serveur = new YamlConfiguration();

    ReglagesTechniques(File dossier, String livre, Logger log) {
        this.fichier = new File(dossier, FICHIER);
        this.log = log;
        this.livre = new YamlConfiguration();
        try {
            this.livre.loadFromString(livre);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException(FICHIER + " du jar illisible", e);
        }
    }

    /** Relit le fichier du serveur. Illisible : faux, et les réglages d'avant restent. */
    boolean relire() {
        YamlConfiguration y = new YamlConfiguration();
        try {
            if (fichier.isFile()) y.loadFromString(Files.readString(fichier.toPath(), StandardCharsets.UTF_8));
        } catch (IOException | InvalidConfigurationException e) {
            log.log(Level.SEVERE, FICHIER + " illisible : corrige-le puis /sc reload. Rien n'y sera écrit d'ici là.", e);
            return false;
        }
        serveur = y;
        return true;
    }

    /**
     * Range un réglage du serveur ({@code valeur} null = revenir à la valeur livrée). Le fichier est relu avant : une
     * retouche à la main n'est jamais écrasée. Faux si rien n'a été écrit.
     */
    boolean ecrire(String cle, Object valeur) {
        if (!relire()) return false;
        if (serveur.options().getHeader().isEmpty()) serveur.options().setHeader(List.of(
                "Réglages propres à ce serveur. Une clé absente prend la valeur livrée dans ShinobiCore.",
                "« emplacements » : un nombre (tous rangs), ou une répartition par rang à écrire en entier.",
                "Commandes : /emplacements systeme <on|off>, /emplacements rang <technique> <rang|auto>."));
        serveur.set(cle, valeur);
        try {
            FichiersPersonnages.ecritureAtomique(fichier.toPath(), serveur.saveToString());
            return true;
        } catch (IOException e) {
            log.log(Level.SEVERE, FICHIER + " : écriture impossible.", e);
            relire();
            return false;
        }
    }

    Reglages reglages() { return fusionner(livre, serveur, m -> log.warning(FICHIER + " : " + m)); }

    /** Le serveur d'abord, clé par clé ; une valeur absurde est signalée et cède à la valeur livrée. */
    static Reglages fusionner(ConfigurationSection livre, ConfigurationSection serveur, Consumer<String> alerte) {
        Object voulus = serveur.get("emplacements");
        Places places = places(voulus);
        if (places == null) {
            if (voulus != null) alerte.accept("emplacements « " + (voulus instanceof ConfigurationSection l ? l.getValues(false) : voulus)
                    + " » refusés (un nombre de 1 à " + EmplacementsRegles.MAX + ", ou tant par rang et " + EmplacementsRegles.MAX
                    + " en tout au plus) : valeur livrée.");
            places = places(livre.get("emplacements"));
        } else if (voulus instanceof ConfigurationSection l) {
            String sans = Arrays.stream(Rang.values()).filter(r -> l.getKeys(false).stream().noneMatch(c -> Rang.lire(c) == r))
                    .map(Rang::name).collect(Collectors.joining(", "));
            if (!sans.isEmpty()) alerte.accept("emplacements : rien d'écrit pour " + sans + ", donc aucun emplacement de ce rang.");
        }
        Double delai = nombre(serveur, "changement.delai-jours", alerte);
        if (delai != null && !EmplacementsRegles.delaiValide(delai)) {
            alerte.accept("changement.delai-jours " + delai + " refusé : valeur livrée.");
            delai = null;
        }
        Double jetons = nombre(serveur, "changement.jetons-depart", alerte);
        if (jetons != null && !EmplacementsRegles.jetonsValides(jetons.intValue())) {
            alerte.accept("changement.jetons-depart " + jetons.intValue() + " refusé : valeur livrée.");
            jetons = null;
        }
        Map<String, Rang> rangs = new LinkedHashMap<>();
        lireRangs(livre, rangs, alerte);
        lireRangs(serveur, rangs, alerte);
        return new Reglages(serveur.getBoolean("actif", livre.getBoolean("actif")), places,
                delai == null ? livre.getDouble("changement.delai-jours") : delai,
                jetons == null ? livre.getInt("changement.jetons-depart") : jetons.intValue(), Map.copyOf(rangs));
    }

    /**
     * Un nombre : autant d'emplacements libres. Une section « D: 2, C: 2… » : répartis par rang, un rang absent n'en a aucun.
     * Null si c'est autre chose, ou si un seul élément est de travers : une répartition à moitié lue surprendrait.
     */
    private static Places places(Object v) {
        if (entier(v)) {
            int n = ((Number) v).intValue();
            return n >= 1 && n <= EmplacementsRegles.MAX ? new Places(n, Map.of()) : null;
        }
        if (!(v instanceof ConfigurationSection l)) return null;
        Map<Rang, Integer> nombre = new EnumMap<>(Rang.class);
        for (String cle : l.getKeys(false)) {
            Rang r = Rang.lire(cle);
            if (r == null || !entier(l.get(cle))) return null;
            nombre.put(r, l.getInt(cle));
        }
        return EmplacementsRegles.nombreValide(nombre) ? new Places(0, Map.copyOf(nombre)) : null;
    }

    private static boolean entier(Object v) { return v instanceof Number n && n.doubleValue() == n.intValue(); }

    private static Double nombre(ConfigurationSection s, String cle, Consumer<String> alerte) {
        Object v = s.get(cle);
        if (v instanceof Number n) return n.doubleValue();
        if (v != null) alerte.accept(cle + " « " + v + " » n'est pas un nombre : valeur livrée.");
        return null;
    }

    private static void lireRangs(ConfigurationSection s, Map<String, Rang> rangs, Consumer<String> alerte) {
        ConfigurationSection l = s.getConfigurationSection("rangs");
        if (l == null) return;
        for (String id : l.getKeys(false)) {
            Rang r = Rang.lire(String.valueOf(l.get(id)));
            if (r == null) alerte.accept("rang « " + l.get(id) + " » de " + id + " inconnu (D, C, B, A ou S) : ignoré.");
            else rangs.put(id.toLowerCase(Locale.ROOT), r);
        }
    }
}
