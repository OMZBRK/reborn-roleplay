package com.reborn.shinobicore.journal;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.journal.JournalServiceImpl.Ligne;
import com.reborn.shinobicore.journal.JournalServiceImpl.Personne;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sun.reflect.ReflectionFactory;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Une ligne qui ne s'écrit pas ne doit rien coûter aux suivantes. */
class JournalFichierTest {

    @TempDir
    Path dossier;
    private JournalServiceImpl journal;

    @BeforeEach
    void preparer() throws ReflectiveOperationException {
        // un JavaPlugin ne se construit pas hors serveur
        ShinobiCore plugin = (ShinobiCore) ReflectionFactory.getReflectionFactory()
                .newConstructorForSerialization(ShinobiCore.class, Object.class.getDeclaredConstructor()).newInstance();
        Logger muet = Logger.getAnonymousLogger();
        muet.setUseParentHandlers(false);
        champ(plugin, "newConfig", new YamlConfiguration());
        champ(plugin, "dataFolder", dossier.toFile());
        champ(plugin, "logger", muet);
        journal = new JournalServiceImpl(plugin);
    }

    private static void champ(Object plugin, String nom, Object valeur) throws ReflectiveOperationException {
        Field f = JavaPlugin.class.getDeclaredField(nom);
        f.setAccessible(true);
        f.set(plugin, valeur);
    }

    private void noter(Categorie c, String detail) {
        journal.ajouter(new Ligne("1", System.currentTimeMillis(), c, "METEO", Personne.CONSOLE, null, detail, ""));
    }

    /** Ce que le Poste de garde relira. */
    private List<String> relues(Categorie c) throws IOException {
        for (File f : Objects.requireNonNullElse(dossier.resolve("logs").toFile().listFiles(), new File[0])) {
            if (!f.getName().startsWith(c.fichier())) continue;
            try (Stream<String> lignes = Files.lines(f.toPath())) {
                return lignes.map(l -> JournalServiceImpl.relire(l, c, 0)).filter(Objects::nonNull).map(Ligne::detail).toList();
            }
        }
        return List.of();
    }

    @Test
    void uneMoitieDEmojiNArretePasLeJournal() throws IOException {
        for (String detail : List.of("avant", "Quai \ud83d", "après")) noter(Categorie.STAFF, detail);
        journal.arreter();
        assertEquals(List.of("avant", "Quai ?", "après"), relues(Categorie.STAFF));
    }

    /** Disque plein un instant : seule la ligne du moment est perdue, et les autres fichiers s'écrivent. */
    @Test
    void apresUnePanneLeFichierEstRouvert() throws IOException {
        BufferedWriter enPanne = new BufferedWriter(new Writer() {
            @Override public void write(char[] c, int de, int n) throws IOException { throw new IOException("disque plein"); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        journal.ouverts.put(Categorie.STAFF, new JournalServiceImpl.Ouvert(LocalDate.now(), enPanne));
        noter(Categorie.STAFF, "perdue");
        noter(Categorie.SYSTEME, "autre fichier");
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!relues(Categorie.SYSTEME).equals(List.of("autre fichier"))) Thread.sleep(20);
        });
        noter(Categorie.STAFF, "après");
        journal.arreter();
        assertEquals(List.of("après"), relues(Categorie.STAFF));
    }

    @Test
    void leTexteTropLongNEstPasCoupeDansUnEmoji() {
        assertEquals("a".repeat(599) + "…", JournalServiceImpl.propre("a".repeat(599) + "🔥"));
        assertEquals("a".repeat(598) + "🔥…", JournalServiceImpl.propre("a".repeat(598) + "🔥b"));
    }
}
