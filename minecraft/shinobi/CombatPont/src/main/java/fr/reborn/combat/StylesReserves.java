package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import fr.reborn.combat.pont.Regles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Le réglage {@code styles-reserves} de config.yml : un style de lignée ne se prend qu'avec un personnage du clan. Le clan
 * est celui du personnage actif ({@link CombatService#clan}), relu à chaque prise de style et à chaque tick.
 */
final class StylesReserves {

    static final String CLE = "styles-reserves";
    /** Le staff essaie tous les styles, quel que soit son personnage. */
    static final String PASSE = "reborncombat.admin";

    private static Map<Integer, List<String>> clans = Map.of();

    private StylesReserves() { }

    /** Fin de {@code loadSettings} : au démarrage, puis à chaque {@code /combat reload}. */
    static void charger(RebornCombat plugin) {
        Map<Integer, List<String>> l = new HashMap<>();
        // Style par style : un config.yml plus ancien que ce réglage prend la valeur livrée avec le plugin.
        for (int s = 1; s < Weapon.NOMS.length; s++) l.put(s, Regles.clans(plugin.getConfig().get(CLE + "." + Regles.cle(Weapon.NOMS[s]))));
        ConfigurationSection ecrits = plugin.getConfig().getConfigurationSection(CLE);
        if (ecrits != null) for (String nom : ecrits.getKeys(false)) {
            int s = Weapon.styleParNom(Regles.cle(nom));
            if (s > 0) l.put(s, Regles.clans(ecrits.get(nom)));
            else plugin.getLogger().warning(CLE + " : style inconnu « " + nom + " », ligne ignorée.");
        }
        l.values().removeIf(List::isEmpty);
        clans = l;
        l.forEach((s, c) -> plugin.getLogger().info(phrase(s, c)));
        TechniquesReservees.charger(plugin);
    }

    private static String phrase(int style, List<String> clans) { return Regles.reserve("Style " + Weapon.NOMS[style] + " réservé", clans); }

    static boolean reserve(int style) { return clans.containsKey(style); }

    /** Phrase à afficher si ce joueur n'a pas droit à ce style, ou null. */
    static String refus(Player p, int style) {
        List<String> l = clans.get(style);
        if (l == null || p.hasPermission(PASSE)) return null;
        CombatService service = CombatService.get();
        return service != null && Regles.clanPermis(l, service.clan(p)) ? null : phrase(style, l);
    }

    /** Tête de {@code setStyle}, par où passent la roue, la commande et le retour d'un mur : faux = refusé. */
    static boolean permis(Player p, int style) {
        String refus = refus(p, style);
        if (refus != null) p.sendActionBar(Component.text(refus, NamedTextColor.GRAY));
        return refus == null;
    }
}
