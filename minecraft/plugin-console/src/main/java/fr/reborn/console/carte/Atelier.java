package fr.reborn.console.carte;

import fr.reborn.console.carte.Tuile.Cle;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Le calcul, le disque et l'envoi, sur un seul fil à part : le fil principal ne fait que copier les terrains. */
final class Atelier {

    /** Copies de terrain en mémoire au plus : si le calcul prend du retard, le fil principal cesse d'en faire. */
    static final int FILE_MAX = 8;
    private static final int BORDS_MAX = 8_192;
    private static final long ARRET_S = 2;

    private interface Tache {
        void faire() throws IOException, InterruptedException;
    }

    private final Tuiles tuiles;
    private final Envoi envoi;
    private final Logger journal;
    private final AtomicInteger enFile = new AtomicInteger();
    private final ScheduledExecutorService fil = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("RebornConsole-carte").daemon().priority(Thread.MIN_PRIORITY).factory());

    // Fil de la carte seulement.
    private final Set<Class<?>> pannesDites = new HashSet<>();
    private final Map<Morceau, int[]> bords = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Morceau, int[]> ancien) {
            return size() > BORDS_MAX;
        }
    };

    Atelier(Tuiles tuiles, Envoi envoi, Logger journal) {
        this.tuiles = tuiles;
        this.envoi = envoi;
        this.journal = journal;
    }

    void demarrer() {
        fil.execute(() -> tenter(() -> tuiles.charger(System.nanoTime())));
        fil.scheduleWithFixedDelay(() -> tenter(() -> {
            tuiles.ecrire();
            envoi.passer();
        }), 1, 1, TimeUnit.SECONDS);
    }

    /** Tout fil. */
    boolean libre() {
        return enFile.get() < FILE_MAX;
    }

    /** Tout fil. */
    void dessiner(Morceau m, Dessin.Colonnes terrain) {
        enFile.incrementAndGet();
        fil.execute(() -> tenter(() -> {
            enFile.decrementAndGet();
            int[] pixels = Dessin.pixels(terrain, bords.get(m.nord()), tuiles.rangee(m));
            bords.put(m, Dessin.bordSud(terrain));
            tuiles.poser(m, pixels, System.nanoTime());
        }));
    }

    /** Tout fil. */
    void renvoyer(List<Cle> cles) {
        fil.execute(() -> tenter(() -> tuiles.renvoyer(cles, System.nanoTime())));
    }

    /** Coupe l'envoi en cours, puis met sur le disque ce qui n'y est pas encore. */
    void arreter() {
        fil.shutdownNow();
        try {
            if (fil.awaitTermination(ARRET_S, TimeUnit.SECONDS)) tuiles.ecrire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            journal.log(Level.WARNING, "Dernières tuiles de carte non enregistrées.", e);
        }
    }

    /** Une panne (disque plein, terrain illisible…) n'arrête pas la carte, et ne s'écrit qu'une fois au journal. */
    private void tenter(Tache tache) {
        try {
            tache.faire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException | LinkageError e) {
            if (!fil.isShutdown() && pannesDites.add(e.getClass())) {
                journal.log(Level.WARNING, "Carte du panel : une étape a échoué, elle sera retentée.", e);
            }
        }
    }
}
