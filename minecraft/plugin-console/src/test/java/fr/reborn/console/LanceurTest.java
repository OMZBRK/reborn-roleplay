package fr.reborn.console;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandException;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.command.UnknownCommandEvent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class LanceurTest {

    private static final Component INCOMPLETE = Component.text("Unknown or incomplete command. See below for error")
            .appendNewline().append(Component.text("time set<--[HERE]"));

    private final List<LogRecord> alertes = new ArrayList<>();
    private Lanceur lanceur;

    @Test
    void faiteOuInconnue() {
        assertEquals(new Resultat("1", "faite", ""), lancer("list", t -> true));
        assertEquals("inconnue", lancer("spark healt", t -> false).etat());
        assertEquals(List.of(), alertes);
    }

    /** « gamemode creatif » : le serveur refuse par une exception, comme CraftServer.dispatchCommand. */
    @Test
    void fauteDeFrappeSansAlerteNiErreur() {
        Resultat r = lancer("gamemode creatif", t -> {
            throw new CommandException("Unhandled exception executing 'gamemode creatif'", faute(t));
        });
        assertEquals(new Resultat("1", "mal_ecrite", "Unknown game mode ...de creatif<--[HERE]"), r);
        assertEquals(List.of(), alertes);
    }

    /** « time set » : pas d'exception, le serveur le dit par un événement et répond quand même « connue ». */
    @Test
    void commandeIncompletePasFaite() {
        Resultat r = lancer("time  set", t -> dire(console(), "time set", INCOMPLETE));
        assertEquals(new Resultat("1", "mal_ecrite", "Unknown or incomplete command. time set<--[HERE]"), r);
        assertEquals("mal_ecrite", lancer("time set", t -> dire(console(), t, null)).etat());
        // La suivante n'en garde rien.
        assertEquals("faite", lancer("list", t -> true).etat());
    }

    @Test
    void laFauteDUneAutreCommandeNeComptePas() {
        assertEquals("faite", lancer("sa reload", t -> dire(console(), "time set", INCOMPLETE)).etat());
        assertEquals("faite", lancer("time set", t -> dire(sender(Player.class), t, INCOMPLETE)).etat());
        // Hors d'une commande du panel : quelqu'un tape dans la console de l'hébergeur.
        dire(console(), "time set", INCOMPLETE);
        assertEquals("faite", lancer("list", t -> true).etat());
    }

    @Test
    void unSecretNEstJamaisCite() {
        Resultat r = lancer("sudo Toto login azerty123", t -> {
            throw new CommandException("", faute(t));
        });
        assertEquals(new Resultat("1", "mal_ecrite", ""), r);
    }

    @Test
    void panneDUnPlugin() {
        IllegalStateException panne = new IllegalStateException("base fermée");
        Resultat r = lancer("nexo reload", t -> {
            throw new CommandException("Unhandled exception", panne);
        });
        assertEquals(new Resultat("1", "erreur", "IllegalStateException"), r);
        assertEquals(1, alertes.size());
        assertSame(panne, alertes.getFirst().getThrown());
    }

    private Resultat lancer(String commande, Predicate<String> serveur) {
        lanceur = new Lanceur(serveur, new Masquage(List.of()), journal());
        return lanceur.lancer(new Commande("1", commande, "Omar", true, 0), commande);
    }

    private boolean dire(CommandSender qui, String ligne, Component message) {
        CommandSourceStack source = (CommandSourceStack) faux(CommandSourceStack.class, qui);
        lanceur.incomplete(new UnknownCommandEvent(source, ligne, message));
        return true;
    }

    private static CommandSyntaxException faute(String commande) {
        StringReader lu = new StringReader(commande);
        lu.setCursor(commande.length());
        return new SimpleCommandExceptionType(() -> "Unknown game mode").createWithContext(lu);
    }

    private static CommandSender console() {
        return sender(ConsoleCommandSender.class);
    }

    private static CommandSender sender(Class<? extends CommandSender> type) {
        return (CommandSender) faux(type, null);
    }

    /** Une interface du serveur dont chaque méthode rend {@code valeur}. */
    private static Object faux(Class<?> type, Object valeur) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, args) -> valeur);
    }

    private Logger journal() {
        Logger journal = Logger.getAnonymousLogger();
        journal.setUseParentHandlers(false);
        journal.addHandler(new Handler() {
            @Override
            public void publish(LogRecord ligne) {
                alertes.add(ligne);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        return journal;
    }
}
