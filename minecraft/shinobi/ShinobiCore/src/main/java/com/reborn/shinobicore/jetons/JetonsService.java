package com.reborn.shinobicore.jetons;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.PlayerIdRegistry;
import com.reborn.shinobicore.character.PlayerIds;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.jetons.JetonsRegles.Type;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.staff.panel.StaffGrades;
import com.reborn.shinobicore.stats.RespecTokens;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Le seul endroit où le staff donne ou reprend des jetons : le Poste de garde, {@code /emplacements jeton} et
 * {@code /stats jeton} passent tous par ici. Chaque changement laisse <b>une</b> entrée au journal universel (qui, à qui,
 * quoi, combien, avant et après, quand), prévient le joueur et met sa fiche à jour.
 */
public final class JetonsService {

    public static final String RESERVE = "Réservé au staff (" + StaffGrades.name(JetonsRegles.GRADE_MIN) + " et plus).";

    private final ShinobiCore plugin;

    public JetonsService(ShinobiCore plugin) { this.plugin = plugin; }

    /** @param ok faux : rien n'a changé, {@code message} dit pourquoi */
    public record Don(boolean ok, String message, int avant, int apres) {
        static Don refus(String m) { return new Don(false, m, 0, 0); }
    }

    /**
     * Qui est visé. {@code compte} null : personne, voir {@code refus}. {@code perso} null avec un compte : le joueur a
     * plusieurs personnages (ou aucun), {@code refus} dit lesquels ; un jeton de stats, lié au compte, passe quand même.
     */
    public record Cible(UUID compte, ShinobiCharacter perso, String refus) { }

    /** La console, la permission de la commande, ou un grade du Poste de garde à partir de {@link JetonsRegles#GRADE_MIN}. */
    public static boolean peut(CommandSender s, String permission) {
        return !(s instanceof Player p) || p.hasPermission(permission) || StaffGrades.of(p) >= JetonsRegles.GRADE_MIN;
    }

    /**
     * {@code #N°}, pseudo, nom RP ou UUID du compte, en ligne ou non. Un nom RP porté deux fois n'est jamais deviné.
     *
     * <p>Un même mot peut être le pseudo de l'un et le nom RP du personnage d'un autre. Un jeton de stats va au compte : le
     * pseudo l'emporte (c'est la commande que la boutique lancera). Un jeton de technique va au personnage : on refuse et on
     * demande le numéro.
     */
    public Cible cible(CommandSender s, String arg, Type type) {
        if (PlayerIds.isRef(arg)) {
            var r = PlayerIds.character(s, arg);
            return r == null ? personne("Aucun personnage ne porte le numéro " + arg + ".") : new Cible(r.ownerId(), r.character(), null);
        }
        Player p = Bukkit.getPlayerExact(arg);
        if (p != null) {
            ShinobiCharacter c = plugin.characters().getActive(p.getUniqueId());
            return new Cible(p.getUniqueId(), c, c == null ? p.getName() + " n'a pas encore choisi son personnage. Vise-le par son numéro (#00042)." : null);
        }
        UUID compte = compteHorsLigne(arg);
        if (plugin.playerIds() != null && (compte == null || type == Type.TECHNIQUE)) {
            List<PlayerIdRegistry.Entry> l = plugin.playerIds().entries().stream()
                    .filter(e -> !e.deleted() && arg.equalsIgnoreCase(e.name())).toList();
            if (l.size() > 1) return personne("Plusieurs personnages s'appellent " + arg + " : "
                    + l.stream().map(e -> "#" + PlayerIds.format(e.number())).collect(Collectors.joining(", ")) + ".");
            var r = l.isEmpty() ? null : plugin.characters().findByPlayerId(l.getFirst().number());
            if (r != null && compte != null && !compte.equals(r.ownerId())) return personne(arg + " est le pseudo d'un joueur et le nom du"
                    + " personnage " + PlayerIds.prefix(r.character()).trim() + " d'un autre. Vise-le par son numéro.");
            if (r != null) return new Cible(r.ownerId(), r.character(), null);
        }
        if (compte == null) return personne("Joueur inconnu du serveur : " + arg + ".");
        List<ShinobiCharacter> persos = plugin.characters().getAll(compte).stream().filter(c -> !c.dead()).toList();
        if (persos.size() == 1) return new Cible(compte, persos.getFirst(), null);
        return new Cible(compte, null, persos.isEmpty() ? arg + " n'a aucun personnage vivant." : arg + " a plusieurs personnages : "
                + persos.stream().map(c -> PlayerIds.prefix(c) + c.name()).collect(Collectors.joining(", ")) + ". Vise-le par son numéro.");
    }

    private static Cible personne(String refus) { return new Cible(null, null, refus); }

    private static UUID compteHorsLigne(String arg) {
        OfflinePlayer o = Bukkit.getOfflinePlayerIfCached(arg);
        if (o != null) return o.getUniqueId();
        try { return UUID.fromString(arg); } catch (IllegalArgumentException e) { return null; }
    }

    public int solde(Type type, UUID compte, ShinobiCharacter perso) {
        return type == Type.STATS ? plugin.statsChannel().tokens().get(compte) : plugin.emplacements().soldeJetons(perso);
    }

    /**
     * Donne ({@code n} négatif : reprend) des jetons.
     *
     * @param perso obligatoire pour {@link Type#TECHNIQUE}, ignoré pour {@link Type#STATS}
     */
    public Don changer(CommandSender acteur, Type type, UUID compte, ShinobiCharacter perso, int n, String motif) {
        if (n == 0) return Don.refus("La quantité ne peut pas être zéro.");
        if (type == Type.TECHNIQUE && perso == null) return Don.refus("Choisis d'abord le personnage.");
        if (type == Type.STATS && !plugin.statsChannel().tokens().lisible()) return Don.refus(RespecTokens.ILLISIBLE);
        String qui = type == Type.STATS ? nomCompte(compte) : PlayerIds.prefix(perso) + perso.name();
        int avant = solde(type, compte, perso), apres = JetonsRegles.solde(avant, n);
        if (apres == avant) return Don.refus(n > 0 ? qui + " a déjà le maximum : " + type.compte(avant) + "."
                : qui + " n'a aucun jeton à reprendre.");
        if (type == Type.STATS) {
            RespecTokens.Changement c = plugin.statsChannel().tokens().fixer(compte, apres);
            if (!c.ok()) return Don.refus("Le fichier des jetons n'a pas pu être écrit : rien n'a changé (détail dans la console).");
        } else if (!plugin.emplacements().jetons(perso, apres - avant))
            return Don.refus("La fiche de " + qui + " n'a pas pu être écrite : rien n'a changé (détail dans la console).");
        int fait = apres - avant;
        var entree = Journal.entree(Categorie.STAFF, fait > 0 ? "JETONS_DONNES" : "JETONS_REPRIS").acteur(acteur);
        (type == Type.STATS ? entree.cible(compte) : entree.ciblePersonnage(compte, perso.id()))
                .detail(JetonsRegles.detail(type, avant, apres, motif)).ecrire();
        prevenir(type, compte, perso, fait, apres);
        String attention = fait < 0 ? "" : type == Type.TECHNIQUE && perso.dead() ? " Attention : ce personnage est mort."
                : type == Type.TECHNIQUE && !plugin.emplacements().actif()
                ? " Attention : les emplacements sont éteints, il ne pourra pas encore s'en servir."
                : type == Type.STATS && plugin.statsChannel().tokens().mode() != RespecTokens.Mode.TOKEN
                ? " Attention : la réinitialisation ne passe pas par les jetons en ce moment." : "";
        return new Don(true, type.compte(Math.abs(fait)) + (Math.abs(fait) > 1 ? fait > 0 ? " donnés à " : " repris à " : fait > 0 ? " donné à " : " repris à ")
                + qui + " (" + apres + " en tout)." + attention, avant, apres);
    }

    /** Le joueur est prévenu s'il est en ligne et, pour un jeton de technique, s'il joue ce personnage. */
    private void prevenir(Type type, UUID compte, ShinobiCharacter perso, int fait, int solde) {
        Player p = Bukkit.getPlayer(compte);
        if (p == null) return;
        if (type == Type.STATS) plugin.statsChannel().push(p, false);
        else {
            ShinobiCharacter actif = plugin.characters().getActive(compte);
            if (actif == null || !actif.id().equals(perso.id())) return;
        }
        p.sendMessage("§6" + (fait > 0 ? "Tu as reçu " : "Le staff t'a repris ") + type.compte(Math.abs(fait)) + " (" + solde + " en tout).");
    }

    public static String nomCompte(UUID compte) {
        String n = Bukkit.getOfflinePlayer(compte).getName();
        return n == null ? compte.toString() : n;
    }
}
