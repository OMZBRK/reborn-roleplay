package com.reborn.shinobicreatures;

import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** Réglages techniques de {@code config.yml} (docs/technique/CREATURES.md §3.1), gardés en mémoire. */
public record Reglages(int distanceReveil, int ticksReflexion, int zonesParTick, int distanceMin, int distanceSansVue,
                       int essais, int nouvelEssaiTicks, Set<Material> sols, Set<Material> solsSouterrains,
                       int dureeStaffMinutes) {

    private static final List<String> SOLS = List.of("GRASS_BLOCK", "DIRT", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL",
            "MYCELIUM", "MOSS_BLOCK", "MUD", "SAND", "RED_SAND", "SNOW_BLOCK");
    /** La pierre n'est permise que sous terre : à ciel ouvert, c'est souvent un toit ou une route. */
    private static final List<String> SOLS_SOUTERRAINS = List.of("STONE", "DEEPSLATE", "TUFF", "GRANITE", "DIORITE",
            "ANDESITE", "GRAVEL", "DIRT", "MOSS_BLOCK", "MUD", "SAND");

    /** Un fichier illisible ne bloque rien : valeurs d'origine, et une ligne au journal. */
    public static Reglages lire(String yaml, Consumer<String> avis) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(yaml);
            return lire(y, avis);
        } catch (InvalidConfigurationException | ValeurInvalide e) {
            avis.accept("illisible, valeurs d'origine utilisées : " + e.getMessage());
            return lire(new YamlConfiguration(), avis);
        }
    }

    private static Reglages lire(YamlConfiguration y, Consumer<String> avis) {
        Lecture l = new Lecture(y, avis);
        int min = l.entier("apparition.distance-min", 32, 24, 64);
        return new Reglages(
                l.entier("ia.distance-reveil", 48, 16, 96),
                l.entier("ia.ticks-reflexion", 10, 5, 40),
                l.entier("apparition.zones-par-tick", 3, 1, 10),
                min,
                Math.max(min, l.entier("apparition.distance-sans-vue", 64, 24, 96)),
                l.entier("apparition.essais", 12, 1, 32),
                l.entier("apparition.nouvel-essai-secondes", 30, 10, 600) * 20,
                sols(y, "sols", SOLS, avis),
                sols(y, "sols-souterrains", SOLS_SOUTERRAINS, avis),
                l.entier("staff.duree-minutes", 30, 5, 120));
    }

    private static Set<Material> sols(YamlConfiguration y, String cle, List<String> origine, Consumer<String> avis) {
        List<String> noms = y.isList(cle) ? y.getStringList(cle) : origine;
        Set<Material> sols = EnumSet.noneOf(Material.class);
        for (String nom : noms) {
            Material m = Material.getMaterial(nom.trim().toUpperCase(Locale.ROOT));
            if (m == null) avis.accept(cle + " : bloc inconnu « " + nom + " », ignoré.");
            else sols.add(m);
        }
        return sols;
    }
}
