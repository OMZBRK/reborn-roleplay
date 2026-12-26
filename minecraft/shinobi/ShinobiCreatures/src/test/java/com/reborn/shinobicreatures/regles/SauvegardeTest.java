package com.reborn.shinobicreatures.regles;

import com.reborn.shinobicreatures.Issue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SauvegardeTest {

    @TempDir
    Path racine;
    private Path dossier;
    private final List<String> avis = new ArrayList<>();
    /** Le fil du disque, que l'essai fait avancer à la main. */
    private final Deque<Runnable> disque = new ArrayDeque<>();

    @BeforeEach
    void dossier() { dossier = racine.resolve("ShinobiCreatures"); }

    private SauvegardeRegles sauvegarde() { return new SauvegardeRegles(dossier, avis::add); }

    private GestionRegles gestion() {
        return new GestionRegles(sauvegarde(), disque::add, Runnable::run, () -> 1000L, avis::add);
    }

    private void ecrireToutDeSuite() {
        while (!disque.isEmpty()) disque.poll().run();
    }

    private static Issue issue(CompletionStage<Issue> s) {
        CompletableFuture<Issue> f = s.toCompletableFuture();
        assertTrue(f.isDone(), "pas encore de réponse");
        return f.join();
    }

    private List<String> fichiers() throws IOException {
        try (Stream<Path> s = Files.list(dossier)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    /* ================================================================ fichiers */

    @Test
    void premierDemarrageSansFichier() {
        SauvegardeRegles.Chargement c = sauvegarde().charger();
        assertEquals(Regles.origine(), c.regles());
        assertNull(c.alerte());
    }

    @Test
    void laCopieEstLAvantDernierReglage() throws Exception {
        SauvegardeRegles s = sauvegarde();
        s.charger();
        Regles un = Regles.origine().avecPlafonds(1, 10), deux = Regles.origine().avecPlafonds(2, 20);
        s.ecrire(un);
        s.ecrire(deux);
        assertEquals(List.of(SauvegardeRegles.COPIE, SauvegardeRegles.FICHIER), fichiers());
        assertEquals(deux, FormatRegles.lire(Files.readString(dossier.resolve(SauvegardeRegles.FICHIER))));
        assertEquals(un, FormatRegles.lire(Files.readString(dossier.resolve(SauvegardeRegles.COPIE))));
        assertEquals(deux, sauvegarde().charger().regles());
    }

    @Test
    void fichierAbimeLaCopieSert() throws Exception {
        SauvegardeRegles s = sauvegarde();
        s.charger();
        Regles un = Regles.origine().avecPlafonds(1, 10);
        s.ecrire(un);
        s.ecrire(Regles.origine().avecPlafonds(2, 20));
        Path f = dossier.resolve(SauvegardeRegles.FICHIER);
        String texte = Files.readString(f);
        Files.writeString(f, texte.substring(0, texte.length() / 2));

        SauvegardeRegles relu = sauvegarde();
        SauvegardeRegles.Chargement c = relu.charger();
        assertEquals(un, c.regles());
        assertNotNull(c.alerte());
        assertTrue(fichiers().stream().anyMatch(n -> n.startsWith("regles.abime-")), fichiers().toString());
        // L'enregistrement suivant ne doit pas écraser la bonne copie par un fichier abîmé.
        relu.ecrire(un.avecPlafonds(3, 30));
        assertEquals(un, FormatRegles.lire(Files.readString(dossier.resolve(SauvegardeRegles.COPIE))));
        assertNull(sauvegarde().charger().alerte());
    }

    @Test
    void lesDeuxAbimesLeServeurDemarreSansCreatures() throws Exception {
        Files.createDirectories(dossier);
        Files.writeString(dossier.resolve(SauvegardeRegles.FICHIER), "{");
        Files.writeString(dossier.resolve(SauvegardeRegles.COPIE), "\"joueur\": 900");
        SauvegardeRegles.Chargement c = sauvegarde().charger();
        assertEquals(Regles.origine(), c.regles());
        assertTrue(c.regles().pause() && c.regles().mondes().isEmpty());
        assertNotNull(c.alerte());
        assertEquals(2, fichiers().stream().filter(n -> n.startsWith("regles.abime-")).count());
    }

    @Test
    void coupurePendantLEcriture() throws Exception {
        SauvegardeRegles s = sauvegarde();
        s.charger();
        Regles bon = Regles.origine().avecPlafonds(4, 40);
        s.ecrire(bon);
        // Le courant saute au milieu de l'écriture suivante : seul le fichier d'à côté est coupé.
        Files.writeString(dossier.resolve(SauvegardeRegles.FICHIER + ".tmp"), "{ \"schema\": 1, \"vers");
        SauvegardeRegles.Chargement c = sauvegarde().charger();
        assertEquals(bon, c.regles());
        assertNull(c.alerte());
    }

    /* ================================================================ changements */

    @Test
    void unChangementEstEcritAvantDEtreAnnonce() {
        GestionRegles g = gestion();
        CompletionStage<Issue> r = g.changer(1, "Pseudo", x -> x.avecPlafonds(3, 30), x -> "ok " + x.version());
        assertFalse(r.toCompletableFuture().isDone());
        assertEquals(3, g.regles().plafondJoueur());   // déjà appliqué
        ecrireToutDeSuite();
        assertEquals(Issue.faite("ok 2"), issue(r));
        assertEquals(2, g.regles().version());
        assertEquals("Pseudo", g.regles().modifiePar());
        assertEquals(1000, g.regles().modifieA());
        assertEquals(g.regles(), sauvegarde().charger().regles());
    }

    @Test
    void leDeuxiemeEstPrevenu() {
        GestionRegles g = gestion();
        CompletionStage<Issue> a = g.changer(1, "A", x -> x.avecPlafonds(3, 30), x -> "a");
        CompletionStage<Issue> b = g.changer(1, "B", x -> x.avecPlafonds(9, 90), x -> "b");
        ecrireToutDeSuite();
        assertEquals(Issue.Genre.FAITE, issue(a).genre());
        assertEquals(Issue.refusee("Quelqu'un a changé les réglages entre-temps. Recharge la page."), issue(b));
        assertEquals(3, g.regles().plafondJoueur());
    }

    @Test
    void laPauseNeChangePasLaVersion() {
        GestionRegles g = gestion();
        assertTrue(g.regles().pause());
        CompletionStage<Issue> r = g.pause(false);
        assertFalse(g.regles().pause());   // tout de suite, sans attendre le disque
        ecrireToutDeSuite();
        assertEquals(Issue.faite("Apparitions relancées."), issue(r));
        assertEquals(1, g.regles().version());
        assertEquals("", g.regles().modifiePar());
        r = g.pause(true);
        ecrireToutDeSuite();
        assertEquals(Issue.faite("Apparitions en pause."), issue(r));
        assertTrue(sauvegarde().charger().regles().pause());
    }

    @Test
    void disquePleinLAncienReglageRevient() throws Exception {
        GestionRegles g = gestion();
        Files.writeString(dossier, "un fichier à la place du dossier");   // toute écriture échoue
        CompletionStage<Issue> r = g.changer(1, "Pseudo", x -> x.avecPlafonds(3, 30), x -> "ok");
        g.pause(false);   // demandée pendant l'écriture : elle doit survivre au retour en arrière
        ecrireToutDeSuite();
        assertEquals(Issue.erreur("Réglages non enregistrés : le fichier n'a pas pu être écrit."), issue(r));
        assertEquals(Regles.origine().avecPause(false), g.regles());
        assertNotNull(g.alerte());

        Files.delete(dossier);   // le disque revient : tout remarche
        r = g.changer(1, "Pseudo", x -> x.avecPlafonds(3, 30), x -> "ok");
        ecrireToutDeSuite();
        assertEquals(Issue.faite("ok"), issue(r));
        assertNull(g.alerte());
    }

    @Test
    void lArretFinitLEcritureEnAttente() {
        GestionRegles g = gestion();
        g.changer(1, "Pseudo", x -> x.avecPlafonds(3, 30), x -> "ok");
        g.arreter();
        assertEquals(3, sauvegarde().charger().regles().plafondJoueur());
    }

    @Test
    void lEcouteVoitLAvantEtLApres() {
        GestionRegles g = gestion();
        List<String> vus = new ArrayList<>();
        g.ecouter((avant, apres) -> vus.add(avant.pause() + ">" + apres.pause()));
        g.pause(true);    // déjà en pause : rien ne change
        g.pause(false);
        assertEquals(List.of("true>false"), vus);
    }
}
