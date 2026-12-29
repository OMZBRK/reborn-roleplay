package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import fr.reborn.combat.pont.Regles;
import fr.reborn.combat.pont.Tiers;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Le réglage {@code contenu-tiers} de config.yml. Éteint (par défaut), le serveur refuse les styles, les coups, les
 * techniques et les PNJ dont les animations viennent d'Epic Fight ou de Nightfall, et joue des sons à nous : le mod
 * livré sans ces fichiers ne sait rien en faire, et un mod qui les a n'y donne pas droit non plus. Branché par
 * {@code RefusTiers} de tools/combat-adapter ; la liste elle-même est dans {@link Tiers}.
 */
final class ContenuTiers {

    static final String CLE = "contenu-tiers";
    private static final Set<String> PNJ = Set.of("pnj", "bete"), PNJ_PERMIS = Set.of("jambes", "danseur", "retirer", "remove"),
            COUP = Set.of("coup", "move"), CAUCHEMAR = Set.of("cauchemar", "royaume");

    /** Faux tant que le réglage n'est pas lu : le doute refuse. */
    private static boolean ouvert;
    private static Map<Integer, List<Techniques.Tech>> complet;

    private ContenuTiers() { }

    /** Fin de {@code loadSettings} : au démarrage, avant que {@code combat} n'existe, puis à chaque {@code /combat reload}. */
    static void charger(RebornCombat plugin, Combat combat) {
        boolean avant = ouvert;
        ouvert = plugin.getConfig().getBoolean(CLE, false);
        int retirees = catalogue();
        plugin.getLogger().info(ouvert
                ? CLE + " : true. Tous les styles sont ouverts : il faut le mod complet, pas le mod « sans-tiers »."
                : CLE + " : false. Styles ouverts : " + ouverts() + " ; " + retirees + " techniques fermées (animations tierces).");
        if (combat == null) return;   // premier passage : MoteurReborn.demarrer annoncera les techniques
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!ouvert && !Tiers.style(Weapon.style(p))) combat.setStyle(p, 0, true);
            if (plugin.hasMod(p)) Proto.send(p, Techniques.catalogue());
        }
        if (avant && !ouvert) combat.bete.removeAll();
        MoteurReborn.annoncer();
    }

    /**
     * Avant que le moteur ne relise ses coûts : il n'en donne qu'aux techniques qu'il voit. Celles que {@code contenu-tiers}
     * vient de rouvrir seraient restées gratuites. {@link #charger} trie ensuite.
     */
    static void rouvrir() {
        if (complet == null) return;   // premier passage : rien n'est encore fermé
        Techniques.PAR_STYLE.clear();
        Techniques.PAR_STYLE.putAll(complet);
    }

    /** Le catalogue envoyé au mod et lu par l'arbre ne garde que ce qui se joue. Rend le nombre de techniques retirées. */
    private static int catalogue() {
        if (complet == null) {
            complet = new LinkedHashMap<>();
            Techniques.PAR_STYLE.forEach((s, l) -> complet.put(s, List.copyOf(l)));
        }
        Map<String, List<String>> retirees = new HashMap<>();
        if (!ouvert) complet.forEach((s, l) -> l.forEach(t -> { if (!jouable(s, t)) retirees.put(t.id(), t.requis()); }));
        Techniques.PAR_STYLE.clear();
        complet.forEach((s, l) -> {
            if (!ouvert && !Tiers.style(s)) return;
            List<Techniques.Tech> garde = new ArrayList<>();
            for (Techniques.Tech t : l) if (!retirees.containsKey(t.id())) garde.add(new Techniques.Tech(t.id(), t.nom(),
                    t.recharge(), t.ou(), t.cout(), t.col(), t.ligne(), Tiers.requis(t.requis(), retirees), t.desc()));
            Techniques.PAR_STYLE.put(s, garde);
        });
        return retirees.size();
    }

    /** Le Sharingan et les auras n'ont pas de mouvement, donc pas d'animation à fermer. */
    private static boolean jouable(int style, Techniques.Tech t) {
        Move m = Move.get(t.id());
        return Tiers.style(style) && (m == null ? Regles.clan(t.id()) || Regles.aura(t.id()) : Tiers.clip(m.anim));
    }

    /** Remplace {@code Techniques.get} dans la remise à zéro de l'arbre : une technique fermée rend aussi ses points. */
    static Techniques.Tech technique(String id) {
        for (List<Techniques.Tech> l : complet.values()) for (Techniques.Tech t : l) if (t.id().equals(id)) return t;
        return null;
    }

    private static String ouverts() {
        StringBuilder l = new StringBuilder();
        for (int s = 1; s < Weapon.NOMS.length; s++) if (Tiers.style(s)) l.append(l.isEmpty() ? "" : ", ").append(Weapon.NOMS[s]);
        return l.isEmpty() ? "aucun" : l.toString();
    }

    /** Vrai si ce style est ouvert sur ce serveur. */
    static boolean permis(int style) { return ouvert || Tiers.style(style); }

    /** Tête de {@code setStyle}, par où passent la roue, la commande et le retour d'un mur : faux = refusé. */
    static boolean style(Player p, int style) {
        if (permis(style)) return true;
        String nom = style > 0 && style < Weapon.NOMS.length ? Weapon.NOMS[style] : "?";
        avis(p, "Style " + nom + " fermé sur ce serveur.");
        return false;
    }

    /**
     * Tête de {@code start} : faux = refusé. Le coup permis en cours va à son terme ; un coup fini ou fermé est effacé, sinon
     * le moteur redemanderait la suite à chaque tick et le joueur resterait figé.
     */
    static boolean coup(LivingEntity e, PState s, Move m, String clip) {
        if (ouvert || m == null || Tiers.clip(m.anim) && !clip.startsWith("slash/")) return true;
        if (s.move != null && (s.moveTick >= s.move.duration || !Tiers.clip(s.move.anim))) s.move = null;
        s.bufferedInput = null;
        s.pendingY = null;
        s.yHeld = false;
        if (e instanceof Player p) avis(p, "Coup fermé sur ce serveur.");
        return false;
    }

    private static void avis(Player p, String texte) { p.sendActionBar(Component.text(texte, NamedTextColor.GRAY)); }

    /** Remplace {@code Reglages.commande} : vrai = la commande est traitée. */
    static boolean commande(RebornCombat plugin, CommandSender qui, String[] args) {
        String tete = args.length == 0 ? "give" : args[0].toLowerCase(Locale.ROOT);
        int ou = tete.equals("style") ? 1 : 0;
        int style = Weapon.styleParNom(ou == 0 ? tete : args.length > 1 ? args[1] : "");
        if (!ouvert) {
            String type = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
            Move coup = COUP.contains(tete) ? Move.get(type) : null;
            String refus = style > 0 && !Tiers.style(style) ? "Style " + Weapon.NOMS[style] + " fermé"
                    : coup != null && !Tiers.clip(coup.anim) ? "Coup " + type + " fermé"
                    : PNJ.contains(tete) && !PNJ_PERMIS.contains(type) ? "Seul le PNJ jambes est ouvert (/combat pnj jambes)" : null;
            if (refus != null) {
                qui.sendMessage(Component.text(refus + " : ses animations sont tierces (" + CLE + " dans config.yml).", NamedTextColor.RED));
                return true;
            }
        }
        // Le moteur répondrait « Untel : Shikotsumyaku » alors que setStyle vient de refuser.
        Player pour = args.length > ou + 1 ? Bukkit.getPlayerExact(args[ou + 1]) : qui instanceof Player p ? p : null;
        String reserve = style > 0 && pour != null ? StylesReserves.refus(pour, style) : null;
        if (reserve != null) {
            qui.sendMessage(Component.text(pour.getName() + " : " + reserve + " (" + StylesReserves.CLE + " dans config.yml)", NamedTextColor.RED));
            return true;
        }
        return Reglages.commande(plugin, qui, args);
    }

    /**
     * Remplace {@code Tomoe.commande}, qui passe avant toutes les autres. Le nombre de tomoe ne se règle plus ici : c'est le
     * stade écrit dans la fiche du personnage. Le Royaume Cauchemardesque reste un essai du staff.
     */
    static boolean commandeTomoe(RebornCombat plugin, CommandSender qui, String[] args) {
        String tete = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (CAUCHEMAR.contains(tete) && !qui.hasPermission(StylesReserves.PASSE)) {
            qui.sendMessage(Component.text("Réservé au staff.", NamedTextColor.RED));
            return true;
        }
        if (!tete.equals("tomoe")) return Tomoe.commande(plugin, qui, args);
        Player pour = args.length > 1 ? Bukkit.getPlayerExact(args[args.length - 1]) : qui instanceof Player p ? p : null;
        CombatService service = CombatService.get();
        if (pour == null || service == null) {
            qui.sendMessage(Component.text("/combat tomoe [joueur en ligne]", NamedTextColor.RED));
            return true;
        }
        int stade = service.dojutsu(pour, "sharingan");
        qui.sendMessage(Component.text(pour.getName() + " : " + (stade == 0 ? "pas de Sharingan éveillé" : stade + " tomoe")
                + ". Le stade est dans la fiche du personnage : /fiche edit " + pour.getName() + " dojutsu <stade>", NamedTextColor.YELLOW));
        return true;
    }

    /** Remplace {@code Tomoe.completion}. */
    static List<String> completionTomoe(List<String> propositions, String[] args) {
        if (args.length < 2 || !args[0].equalsIgnoreCase("tomoe")) return Tomoe.completion(propositions, args);
        return args.length > 2 ? List.of() : Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
    }

    /** Remplace {@code Juken.completion}. */
    static List<String> completionJuken(List<String> propositions, String[] args) { return ouvertes(Juken.completion(propositions, args), args); }

    /** Remplace {@code Debug.completion}. */
    static List<String> completion(List<String> propositions, String[] args) { return ouvertes(Debug.completion(propositions, args), args); }

    /** Ne pas proposer ce qui sera refusé. */
    private static List<String> ouvertes(List<String> l, String[] args) {
        if (ouvert || l == null || args.length == 0) return l;
        boolean coup = args.length == 2 && COUP.contains(args[0].toLowerCase(Locale.ROOT));
        return l.stream().filter(x -> coup ? Move.get(x) == null || Tiers.clip(Move.get(x).anim) : Tiers.style(Math.max(0, Weapon.styleParNom(x)))).toList();
    }

    /** Remplace {@code World.playSound}. */
    static void son(World w, Location l, String son, SoundCategory c, float volume, float hauteur) {
        String s = ouvert ? son : Tiers.son(son);
        if (s != null) w.playSound(l, s, c, volume, hauteur);
    }

    /** Remplace {@code Player.playSound}. */
    static void son(Player p, Location l, String son, SoundCategory c, float volume, float hauteur) {
        String s = ouvert ? son : Tiers.son(son);
        if (s != null) p.playSound(l, s, c, volume, hauteur);
    }
}
