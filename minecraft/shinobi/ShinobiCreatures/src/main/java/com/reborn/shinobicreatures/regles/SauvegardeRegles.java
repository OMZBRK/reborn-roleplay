package com.reborn.shinobicreatures.regles;

import com.reborn.shinobicreatures.ValeurInvalide;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * {@code regles.json} et sa copie {@code regles.bonne.json}. Une coupure au milieu d'une écriture ne peut abîmer aucun des
 * deux : on écrit toujours à côté, on force l'écriture sur le disque, puis on renomme d'un seul coup.
 */
public final class SauvegardeRegles {

    public static final String FICHIER = "regles.json";
    public static final String COPIE = "regles.bonne.json";
    private static final long TAILLE_MAX = 1024 * 1024;

    /** @param alerte phrase pour le panel, ou null si tout va bien */
    public record Chargement(Regles regles, String alerte) {}

    private final Path dossier;
    private final Consumer<String> avis;
    /** Vrai si {@code regles.json} est bon : il mérite alors de devenir la copie. */
    private boolean disqueBon;

    public SauvegardeRegles(Path dossier, Consumer<String> avis) {
        this.dossier = dossier;
        this.avis = avis;
    }

    /** Ne lève jamais : au pire, le contenu d'origine, donc sans créatures. */
    public synchronized Chargement charger() {
        Path fichier = dossier.resolve(FICHIER);
        Path copie = dossier.resolve(COPIE);
        if (!Files.exists(fichier) && !Files.exists(copie)) return new Chargement(Regles.origine(), null);
        boolean absent = !Files.exists(fichier);
        if (!absent) {
            try {
                Regles r = lire(fichier);
                disqueBon = true;
                return new Chargement(r, null);
            } catch (IOException | ValeurInvalide e) {
                avis.accept(FICHIER + " abîmé (" + e.getMessage() + ")" + ecarter(fichier));
            }
        }
        if (Files.exists(copie)) {
            try {
                Regles r = lire(copie);
                return new Chargement(r, absent
                        ? "Le fichier des réglages avait disparu : la dernière bonne copie est utilisée."
                        : "Le fichier des réglages était abîmé : la dernière bonne copie est utilisée.");
            } catch (IOException | ValeurInvalide e) {
                avis.accept(COPIE + " abîmé (" + e.getMessage() + ")" + ecarter(copie));
            }
        }
        return new Chargement(Regles.origine(),
                "Les réglages étaient illisibles : retour au contenu d'origine, sans apparitions.");
    }

    public synchronized void ecrire(Regles r) throws IOException {
        Files.createDirectories(dossier);
        Path fichier = dossier.resolve(FICHIER);
        Path tmp = ecrireACote(dossier.resolve(FICHIER + ".tmp"), FormatRegles.ecrire(r).getBytes(StandardCharsets.UTF_8));
        if (disqueBon && Files.exists(fichier)) {
            renommer(ecrireACote(dossier.resolve(COPIE + ".tmp"), Files.readAllBytes(fichier)), dossier.resolve(COPIE));
        }
        renommer(tmp, fichier);
        disqueBon = true;
    }

    private static Regles lire(Path p) throws IOException {
        if (Files.size(p) > TAILLE_MAX) throw new ValeurInvalide("fichier trop gros");
        return FormatRegles.lire(Files.readString(p, StandardCharsets.UTF_8));
    }

    private static Path ecrireACote(Path p, byte[] octets) throws IOException {
        try (FileChannel c = FileChannel.open(p, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer b = ByteBuffer.wrap(octets);
            while (b.hasRemaining()) c.write(b);
            c.force(true);
        }
        return p;
    }

    private static void renommer(Path de, Path vers) throws IOException {
        try {
            Files.move(de, vers, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(de, vers, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Garde le fichier abîmé sous un autre nom : rien n'est perdu, et il ne sera pas relu. */
    private String ecarter(Path p) {
        String base = p.getFileName().toString().replace(".bonne.json", "").replace(".json", "");
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        Path vers = dossier.resolve(base + ".abime-" + date + (p.endsWith(COPIE) ? "-copie" : "") + ".json");
        try {
            Files.move(p, vers, StandardCopyOption.REPLACE_EXISTING);
            return ", gardé sous le nom " + vers.getFileName() + ".";
        } catch (IOException e) {
            return ", impossible à renommer : " + e.getMessage();
        }
    }
}
