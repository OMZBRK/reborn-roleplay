package com.reborn.shinobicore.util;

import com.reborn.shinobicore.character.repository.FichiersPersonnages;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Écriture de {@code ko-state.yml} et {@code ata-state.yml} hors du fil principal. */
@Timeout(20)
class FichierDiffereTest {

    @TempDir Path tmp;
    private Path fichier;

    /** Tâches de fond qui attendent que le test les lance. */
    private final Queue<Runnable> taches = new ArrayDeque<>();
    /** Textes posés sur le disque, dans l'ordre. */
    private final List<String> poses = Collections.synchronizedList(new ArrayList<>());
    private final List<String> avis = Collections.synchronizedList(new ArrayList<>());
    private final Logger log = Logger.getAnonymousLogger();
    private ExecutorService fils;

    @BeforeEach
    void preparer() {
        fichier = tmp.resolve("etat.yml");
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { avis.add(r.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        });
    }

    @AfterEach
    void ranger() {
        if (fils != null) fils.shutdownNow();
    }

    private FichierDiffere ouvrir(Path cible, Executor fond) {
        return new FichierDiffere(cible, fond, log, (f, texte) -> {
            FichiersPersonnages.ecritureAtomique(f, texte);
            poses.add(texte);
        });
    }

    private void lancerTout() {
        for (Runnable r; (r = taches.poll()) != null; ) r.run();
    }

    private String lire() throws Exception { return Files.readString(fichier); }

    @Test
    void rafale_uneSeuleEcriture_laDerniereVersion() throws Exception {
        FichierDiffere f = ouvrir(fichier, taches::add);
        for (int i = 1; i <= 50; i++) f.ecrire("v" + i);
        assertEquals(1, taches.size(), "une seule tâche de fond pour toute la rafale");
        assertFalse(Files.exists(fichier), "rien n'est écrit sur le fil qui demande");

        lancerTout();
        assertEquals(List.of("v50"), poses);
        assertEquals("v50", lire());
        assertFalse(Files.exists(tmp.resolve("etat.yml.tmp")), "le fichier temporaire ne reste pas");

        f.ecrire("v51");
        lancerTout();
        assertEquals("v51", lire(), "la rafale finie, la suivante repart");
    }

    @Test
    void rafaleSurDeVraisFils_ordreGarde_puisArret() throws Exception {
        fils = Executors.newFixedThreadPool(4);
        FichierDiffere f = ouvrir(fichier, fils);
        for (int i = 1; i <= 2000; i++) f.ecrire(String.valueOf(i));
        f.fermer("2001");
        assertEquals("2001", lire(), "complet dès que fermer rend la main");
        fils.shutdown();
        assertTrue(fils.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals("2001", lire(), "aucune écriture en retard");
        List<Integer> ordre = poses.stream().map(Integer::valueOf).toList();
        assertEquals(ordre.stream().sorted().toList(), ordre, "jamais une version plus ancienne après une plus récente");
    }

    @Test
    void arretPendantUneEcriture_attendPuisEcritLaDerniere() throws Exception {
        CountDownLatch commencee = new CountDownLatch(1), libre = new CountDownLatch(1);
        fils = Executors.newFixedThreadPool(2);
        FichierDiffere f = new FichierDiffere(fichier, fils, log, (cible, texte) -> {
            if (texte.equals("v1")) {
                commencee.countDown();
                try { libre.await(); } catch (InterruptedException e) { throw new RuntimeException(e); }
            }
            FichiersPersonnages.ecritureAtomique(cible, texte);
            poses.add(texte);
        });
        f.ecrire("v1");
        assertTrue(commencee.await(5, TimeUnit.SECONDS));
        f.ecrire("v2");                              // ne bloque pas, alors que le disque est occupé

        Thread arret = new Thread(() -> f.fermer("fin"));
        arret.start();
        arret.join(200);
        assertTrue(arret.isAlive(), "l'arrêt attend l'écriture en cours");
        libre.countDown();
        arret.join(5000);
        assertFalse(arret.isAlive());
        assertEquals("fin", lire());

        fils.shutdown();
        assertTrue(fils.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals("fin", lire());
        assertEquals(List.of("v1", "fin"), poses);
    }

    @Test
    void tacheEnRetardApresLArret_nEcraseRien() throws Exception {
        FichierDiffere f = ouvrir(fichier, taches::add);
        f.ecrire("v1");
        f.fermer("fin");
        assertEquals("fin", lire());
        // Le plugin est rechargé : une nouvelle instance a repris le fichier.
        Files.writeString(fichier, "nouvelle instance");
        lancerTout();
        assertEquals("nouvelle instance", lire());
    }

    @Test
    void doubleArret_leSecondNEcritPas() throws Exception {
        FichierDiffere f = ouvrir(fichier, taches::add);
        f.fermer("fin");
        Files.writeString(fichier, "nouvelle instance");
        f.fermer("fin bis");
        assertEquals("nouvelle instance", lire());
    }

    @Test
    void demandeApresLArret_ecriteSurPlace() throws Exception {
        FichierDiffere f = ouvrir(fichier, taches::add);
        f.fermer("fin");
        f.ecrire("changement pendant onDisable");
        assertTrue(taches.isEmpty());
        assertEquals("changement pendant onDisable", lire());
    }

    @Test
    void tachesDeFondRefusees_ecritSurPlace() throws Exception {
        FichierDiffere f = ouvrir(fichier, tache -> { throw new RejectedExecutionException("plugin arrêté"); });
        f.ecrire("v1");
        assertEquals("v1", lire());
        f.ecrire("v2");
        assertEquals("v2", lire(), "un refus ne bloque pas les demandes suivantes");
    }

    @Test
    void dossierAbsent_cree() throws Exception {
        Path loin = tmp.resolve("plugins/ShinobiCore/ko-state.yml");
        FichierDiffere f = ouvrir(loin, taches::add);
        f.ecrire("v1");
        lancerTout();
        assertEquals("v1", Files.readString(loin));
        assertTrue(avis.isEmpty());
    }

    @Test
    void echec_signale_ancienFichierIntact_puisReprise() throws Exception {
        Files.writeString(fichier, "ancien");
        Path obstacle = Files.createDirectory(tmp.resolve("etat.yml.tmp"));   // le fichier temporaire ne peut pas s'ouvrir
        FichierDiffere f = ouvrir(fichier, taches::add);
        f.ecrire("v1");
        lancerTout();
        assertEquals(List.of("Écriture de etat.yml impossible"), avis);
        assertEquals("ancien", lire());

        Files.delete(obstacle);
        f.ecrire("v2");
        lancerTout();
        assertEquals("v2", lire());
    }

    @Test
    void echecPuisArret_leDernierEtatEstEcrit() throws Exception {
        Path obstacle = Files.createDirectory(tmp.resolve("etat.yml.tmp"));
        FichierDiffere f = ouvrir(fichier, taches::add);
        f.ecrire("v1");
        lancerTout();
        assertFalse(Files.exists(fichier));
        Files.delete(obstacle);
        f.fermer("fin");
        assertEquals("fin", lire());
    }

    @Test
    void memesOctetsQuYamlConfigurationSave() throws Exception {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("ko.a.loc.world", "Vallée de l'épée");
        cfg.set("ko.a.loc.yaw", -12.5f);
        cfg.set("ko.a.start", 1_798_000_000_000L);
        cfg.set("ko.a.attackers", List.of("x", "y"));
        Path avant = tmp.resolve("avant.yml");
        cfg.save(avant.toFile());

        FichierDiffere f = ouvrir(fichier, taches::add);
        f.fermer(cfg.saveToString());
        assertArrayEquals(Files.readAllBytes(avant), Files.readAllBytes(fichier));
    }
}
