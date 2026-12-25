package fr.reborn.console;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;

import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lance une commande déjà permise et dit ce qu'elle a donné. Fil principal seulement.
 *
 * <p>Une commande mal écrite n'est pas une panne : le serveur la refuse par une {@link CommandSyntaxException}
 * (« gamemode creatif ») ou, s'il en manque la fin (« time set »), par un {@link UnknownCommandEvent} sans exception.
 */
final class Lanceur implements Listener {

    /** Envoie une commande au nom de la console ; faux si le serveur ne la connaît pas. */
    private final Predicate<String> serveur;
    private final Masquage masquage;
    private final Logger journal;

    /** La commande en cours, telle que le serveur la redonne, ou null. */
    private String enCours;
    /** Ce que le serveur reproche à la commande en cours, ou null. */
    private String reproche;

    Lanceur(Predicate<String> serveur, Masquage masquage, Logger journal) {
        this.serveur = serveur;
        this.masquage = masquage;
        this.journal = journal;
    }

    Resultat lancer(Commande c, String texte) {
        enCours = espaces(texte);
        reproche = null;
        try {
            boolean connue = serveur.test(texte);
            if (reproche != null) return malEcrite(c, texte, reproche);
            return connue ? Resultat.faite(c) : Resultat.inconnue(c);
        } catch (RuntimeException e) {
            // Bukkit emballe la panne d'un plugin dans une CommandException : la vraie cause est dessous.
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof CommandSyntaxException faute) return malEcrite(c, texte, dire(faute));
            journal.log(Level.WARNING, "La commande du panel a échoué.", cause);
            return Resultat.erreur(c, cause.getClass().getSimpleName());
        } finally {
            enCours = null;
        }
    }

    /** Une autre commande, lancée par celle du panel, ne compte pas : c'est pourquoi le texte est comparé. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void incomplete(UnknownCommandEvent e) {
        if (enCours == null || !(e.getSender() instanceof ConsoleCommandSender)
                || !enCours.equals(espaces(e.getCommandLine()))) return;
        // Un autre plugin a pu retirer le message : la commande n'en est pas moins mal écrite.
        reproche = e.message() == null ? "" : PlainTextComponentSerializer.plainText().serialize(e.message());
    }

    /** Le reproche cite la fin de la commande : rien n'en est dit si elle porte un secret. */
    private Resultat malEcrite(Commande c, String texte, String detail) {
        String dit = espaces(detail).replace(" See below for error", "");
        return Resultat.malEcrite(c, masquage.commande(texte).equals(texte) ? dit : "");
    }

    /** « Unknown game mode: creatif ...de creatif<--[HERE] », comme dans la console du jeu. */
    private static String dire(CommandSyntaxException faute) {
        String ou = faute.getContext();
        return faute.getRawMessage().getString() + (ou == null ? "" : " " + ou);
    }

    private static String espaces(String texte) {
        return texte.strip().replaceAll("\\s+", " ");
    }
}
