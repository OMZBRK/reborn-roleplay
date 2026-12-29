package fr.reborn.combat.pont;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Ce qui, dans le combat, vit sans fichier d'Epic Fight ni de Nightfall. Règles pures : aucun appel au serveur ni au
 * moteur, tout est testé. La liste des styles ouverts n'est pas ici : c'est la ligne « sans-tiers » de {@code styles.txt}
 * dans tools/combat-adapter, que l'outil recopie dans le mod et dans le plugin.
 */
public final class Tiers {

    /** Écrit dans le jar par tools/combat-adapter : les numéros des styles ouverts. Absent : tout est fermé. */
    static final String FICHIER = "/reborn-combat-styles.txt";
    private static final String M = "reborn-combat:poing.";

    /**
     * Animations faites pour Reborn : début de nom → style qui les joue (0 : partagées). Le début le plus long gagne : les
     * techniques Uchiha, rangées avec le Juken, partent de tous les styles. Tout autre nom est tenu pour tiers.
     */
    private static final Map<String, Integer> PROPRES = Map.of("poing/", 3, "auth/div_", 3, "jambes/", 4, "os/", 7,
            "auth/tanto_air_", 0, "poing/ken_", 8, "poing/ken_h", 9, "jk/", 10, "jk/u_", 0);

    private static Set<Integer> ouverts = livres();

    /** Son tiers → son du mod ou de Minecraft. Provisoire : à remplacer par des sons faits pour Reborn. */
    private static final Map<String, String> SONS = Map.ofEntries(
            Map.entry("efn:circulate_qi", "reborn-combat:futon.amas"),
            Map.entry("efn:dmc5_jc1", "reborn-combat:raiton.claque"),
            Map.entry("efn:magic1", "reborn-combat:raiton.arme"),
            Map.entry("efn:parry", "minecraft:item.trident.hit_ground"),
            Map.entry("efn:whoosh_heavy_1", M + "souffle_lourd"),
            Map.entry("efn:whoosh_heavy_2", M + "souffle_lourd"),
            Map.entry("efn:whoosh_heavy_3", M + "souffle_puissant"),
            Map.entry("efn:whoosh_heavy_4", M + "souffle_puissant"),
            Map.entry("efn:whoosh_light_1", M + "souffle_leger"),
            Map.entry("efn:whoosh_light_2", M + "souffle_leger"),
            Map.entry("efn:whoosh_light_3", M + "souffle_leger"),
            Map.entry("efn:whoosh_light_4", M + "souffle_leger"),
            Map.entry("epicfight:entity.hit.blade_rush_last", M + "impact_final"),
            Map.entry("epicfight:entity.hit.blunt", M + "impact_leger"),
            Map.entry("epicfight:entity.hit.blunt_hard", M + "impact_lourd"),
            Map.entry("epicfight:entity.hit.clash", "minecraft:item.shield.block"),
            Map.entry("epicfight:entity.weapon.whoosh", M + "souffle_leger"),
            Map.entry("epicfight:entity.weapon.whoosh_hard", M + "souffle_lourd"),
            Map.entry("epicfight:entity.weapon.whoosh_rod", M + "souffle_tourne"),
            Map.entry("epicfight:entity.weapon.whoosh_small", M + "souffle_leger"),
            Map.entry("epicfight:sfx.big_entity_move", M + "souffle_tourne"),
            Map.entry("epicfight:sfx.entity_move", M + "souffle_leger"),
            Map.entry("epicfight:sfx.neutralize_mobs", "minecraft:item.shield.break"),
            Map.entry("epicfight:sfx.slam_heavy", M + "sol"),
            Map.entry("epicfight:sfx.slam_light", M + "impact_lourd"),
            Map.entry("epicfight:skill.roll", M + "souffle_tourne"),
            Map.entry("epicfight:skill.technician", M + "souffle_puissant"));

    private Tiers() { }

    private static Set<Integer> livres() {
        try (InputStream in = Tiers.class.getResourceAsStream(FICHIER)) {
            return in == null ? Set.of() : lire(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return Set.of();
        }
    }

    static Set<Integer> lire(String numeros) {
        Set<Integer> l = new TreeSet<>();
        for (String n : numeros.trim().split("\\s+")) if (n.matches("\\d{1,3}")) l.add(Integer.parseInt(n));
        return l;
    }

    static void ouvrir(String numeros) { ouverts = lire(numeros); }

    /** Hors combat (0) et les styles de la liste ; un style que personne n'a classé est fermé. */
    public static boolean style(int style) { return style == 0 || ouverts.contains(style); }

    public static boolean clip(String nom) {
        String debut = Regles.debut(PROPRES.keySet(), nom);
        return debut != null && style(PROPRES.get(debut));
    }

    /** Le son à jouer sans contenu tiers ; null : aucun (son d'un style refusé). */
    public static String son(String son) {
        if (son == null || !son.startsWith("efn:") && !son.startsWith("epicfight:")) return son;
        return SONS.get(son);
    }

    /**
     * Prérequis d'une technique gardée : ceux d'une technique retirée prennent sa place, sinon « Trois temps »
     * attendrait pour toujours une Roue que personne ne peut apprendre.
     *
     * @param retirees prérequis de chaque technique retirée
     */
    public static List<String> requis(List<String> requis, Map<String, List<String>> retirees) {
        List<String> l = new ArrayList<>();
        ajouter(requis, retirees, l, Set.of());
        return List.copyOf(l);
    }

    private static void ajouter(List<String> requis, Map<String, List<String>> retirees, List<String> l, Set<String> vues) {
        for (String r : requis) {
            if (!retirees.containsKey(r)) {
                if (!l.contains(r)) l.add(r);
            } else if (!vues.contains(r)) {
                Set<String> plus = new java.util.HashSet<>(vues);
                plus.add(r);
                ajouter(retirees.get(r), retirees, l, plus);
            }
        }
    }
}
