package fr.reborn.console;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/**
 * Écoute tout le journal du serveur (Log4j2) et le range dans le {@link Tampon}, sans attendre ni écrire nulle part.
 * N'écrit jamais au journal, même en cas d'erreur : le message reviendrait ici, sans fin.
 */
final class Capture extends AbstractAppender {

    private final Tampon tampon;

    Capture(Tampon tampon) {
        super("RebornConsole", null, null, true, Property.EMPTY_ARRAY);
        this.tampon = tampon;
    }

    void brancher() {
        start();
        ((Logger) LogManager.getRootLogger()).addAppender(this);
    }

    void debrancher() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    @Override
    public void append(LogEvent e) {
        try {
            // Texte figé tout de suite : Log4j réutilise l'objet message après l'appel.
            tampon.deposer(new Evenement(e.getTimeMillis(), e.getLevel().getStandardLevel().name(),
                    source(e.getLoggerName()), e.getMessage().getFormattedMessage(), e.getThrown()));
        } catch (RuntimeException ignoree) {
            // Un message mal formé : il reste au journal du serveur, il manque au panel.
        }
    }

    /** « net.minecraft.server.MinecraftServer » → « MinecraftServer » ; un nom de plugin reste tel quel. */
    static String source(String journal) {
        String nom = journal == null ? "" : journal.substring(journal.lastIndexOf('.') + 1);
        return Tampon.couper(nom, 64);
    }
}
