package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import fr.reborn.combat.pont.Regles;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Les techniques de lignée, à côté des styles ({@link StylesReserves}). {@code techniques-reservees} : début d'identifiant →
 * clans ; {@code techniques-fermees} : identifiants que seul le staff lance ; {@code familles-fermees} : la même chose par
 * famille (« kaminari »). Le Sharingan suit la fiche du personnage : clan ou œil greffé, et stade éveillé
 * ({@link CombatService#dojutsu}).
 */
final class TechniquesReservees {

    static final String CLE = "techniques-reservees", FERMEES = "techniques-fermees", FAMILLES = "familles-fermees", SHARINGAN = "clan_uchiha_sharingan";

    /** Repère écrit dans config.yml par {@link #ouvrirKaminari}. */
    private static final String VERSION = "version-reglages";

    private static Map<String, List<String>> clans = Map.of();
    private static Set<String> fermees = Set.of(), familles = Set.of();

    private TechniquesReservees() { }

    /**
     * Une seule fois par serveur : la 1.209.0-r1 livrait Kaminari fermée, elle est ouverte aux joueurs depuis (décision du
     * 29/12/2026), et une clé déjà écrite dans config.yml ne reçoit jamais la valeur livrée. Ensuite le repère est là : ce que le
     * staff y remet reste. Vrai s'il faut enregistrer. Un fichier illisible arrive vide : l'enregistrer l'effacerait.
     */
    static boolean ouvrirKaminari(Configuration c) {
        Configuration livres = c.getDefaults();
        if (livres == null || c.contains(VERSION, true) || c.getKeys(false).isEmpty()) return false;
        List<String> familles = new ArrayList<>(Regles.clans(c.get(FAMILLES)));
        if (familles.remove("kaminari")) {
            c.set(FAMILLES, familles);
            c.setComments(FAMILLES, livres.getComments(FAMILLES));
        }
        c.set(VERSION, 2);
        c.setComments(VERSION, livres.getComments(VERSION));
        return true;
    }

    /** Avec les styles, au démarrage puis à chaque {@code /combat reload}. */
    static void charger(RebornCombat plugin) {
        Map<String, List<String>> l = new HashMap<>();
        ConfigurationSection ecrits = plugin.getConfig().getConfigurationSection(CLE);
        if (ecrits != null) for (String debut : ecrits.getKeys(false)) l.put(debut.toLowerCase(Locale.ROOT), Regles.clans(ecrits.get(debut)));
        clans = l;
        fermees = Set.copyOf(Regles.clans(plugin.getConfig().get(FERMEES)));
        familles = Set.copyOf(Regles.clans(plugin.getConfig().get(FAMILLES)));
        l.forEach((debut, c) -> { if (!c.isEmpty()) plugin.getLogger().info(debut + " : " + phrase(c)); });
        if (!fermees.isEmpty()) plugin.getLogger().info("Techniques fermées aux joueurs : " + String.join(", ", fermees) + ".");
        if (!familles.isEmpty()) plugin.getLogger().info("Familles de techniques fermées aux joueurs : " + String.join(", ", familles) + ".");
    }

    private static String phrase(List<String> clans) { return Regles.reserve("Technique réservée", clans); }

    private static boolean fermee(String id) { return fermees.contains(id) || familles.contains(Regles.famille(id)); }

    /** Phrase à afficher si cette technique n'est pas ouverte au personnage de ce joueur, ou null. */
    static String refus(Player p, String id) {
        if (p.hasPermission(StylesReserves.PASSE)) return null;
        if (fermee(id)) return "Technique fermée sur ce serveur.";
        CombatService service = CombatService.get();
        boolean sharingan = id.equals(SHARINGAN);
        if (sharingan && service != null && service.dojutsu(p, "sharingan") > 0) return null;
        String debut = Regles.debut(clans.keySet(), id);
        if (debut != null && (service == null || !Regles.clanPermis(clans.get(debut), service.clan(p)))) return phrase(clans.get(debut));
        if (sharingan) return "Ton Sharingan n'est pas encore éveillé.";
        int style = style(id);
        return style == 0 ? null : StylesReserves.refus(p, style);
    }

    /**
     * Tenue d'un clan, par son nom ou par le style de son auteur ? La Copie de Jutsu ne la prend pas. L'auteur dit son style :
     * un simple coup n'est rangé dans aucune liste. Une technique fermée ne se prend pas non plus.
     */
    static boolean reservee(String id, int style) {
        String debut = Regles.debut(clans.keySet(), id);
        return fermee(id) || debut != null && !clans.get(debut).isEmpty() || !Regles.sansStyle(id) && StylesReserves.reserve(style);
    }

    /** Le style qui possède cette technique ; 0 si elle part de tous, ou si aucun style ne la range. */
    private static int style(String id) {
        if (!Regles.sansStyle(id)) for (Map.Entry<Integer, List<Techniques.Tech>> e : Techniques.PAR_STYLE.entrySet()) {
            for (Techniques.Tech t : e.getValue()) if (t.id().equals(id)) return e.getKey();
        }
        return 0;
    }
}
