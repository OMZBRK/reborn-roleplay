package fr.reborn.hud.audit;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import org.slf4j.LoggerFactory;

import java.util.OptionalLong;

/**
 * Relevé de chaque image, appelé par {@code mixin/banc/ImageBancMixin} (bancs seulement). Une mesure remplit deux tableaux
 * réservés d'avance : durée de l'image (d'un début à l'autre, ticks compris) et temps de carte graphique. Rien n'est
 * calculé pendant la mesure.
 */
public final class PerfImages {

    /** 15 s à plus de 13 000 images par seconde. */
    private static final int MAX = 200_000;
    /** Relevés de la carte en vol : elle rend sa réponse deux ou trois images plus tard. */
    private static final int VOL = 8;

    /** Images commencées depuis le lancement (les bancs attendent qu'une image ait passé avant de capturer). */
    static int images;

    static final long[] DUREES = new long[MAX], CARTE = new long[MAX];
    static int nDurees, nCarte;
    /** Octets alloués par le fil de rendu pendant la mesure, -1 si la machine Java ne le dit pas. */
    static long octets;
    /**
     * Temps de processeur du fil de rendu pendant la mesure, en nanosecondes, -1 si inconnu. Le temps « carte » compte aussi
     * les attentes de la carte : proche de la durée de l'image, c'est ce chiffre-ci qui dit lequel des deux freine.
     */
    static long fil;

    private static boolean enCours;
    private static long debutMesure, precedente, cible, octetsAvant, filAvant;

    private static GpuQueryPool releves;
    private static boolean sansCarte, ouvert;
    private static int tour, numero;
    /** Mesure à laquelle appartient le relevé en vol de chaque place, 0 : place libre. */
    private static final int[] DE = new int[VOL];

    private PerfImages() {}

    /** Commence à la prochaine image. */
    static void demarrer(long nanos) {
        nDurees = nCarte = 0;
        octets = fil = -1;
        precedente = 0;
        cible = nanos;
        numero++;
        enCours = true;
    }

    static boolean enCours() { return enCours; }

    /** La carte graphique ne donne pas son temps. */
    static boolean sansCarte() { return sansCarte; }

    public static void debut() {
        images++;
        if (!enCours) return;
        long t = System.nanoTime();
        if (precedente == 0) {
            debutMesure = t;
            octetsAvant = Memoire.octetsDuFil();
            filAvant = Memoire.processeurDuFil();
        } else {
            DUREES[nDurees++] = t - precedente;
            if (t - debutMesure >= cible || nDurees == MAX) {
                enCours = false;
                long apres = Memoire.octetsDuFil();
                octets = octetsAvant < 0 || apres < 0 ? -1 : apres - octetsAvant;
                long filApres = Memoire.processeurDuFil();
                fil = filAvant < 0 || filApres < 0 ? -1 : filApres - filAvant;
            }
        }
        precedente = t;
    }

    public static void debutCarte() {
        if (!enCours || sansCarte) return;
        try {
            var carte = RenderSystem.getDevice();
            if (releves == null) releves = carte.createTimestampQueryPool(VOL * 2);
            if (DE[tour] != 0) {
                OptionalLong[] v = releves.getValues(tour * 2, 2);
                if (v[0].isEmpty() || v[1].isEmpty()) return;   // pas encore de réponse : image sautée, place gardée
                if (DE[tour] == numero && nCarte < MAX) {
                    CARTE[nCarte++] = (long) ((v[1].getAsLong() - v[0].getAsLong()) * (double) carte.getDeviceInfo().timestampPeriod());
                }
                DE[tour] = 0;
            }
            carte.createCommandEncoder().writeTimestamp(releves, tour * 2);
            ouvert = true;
        } catch (RuntimeException | LinkageError e) {
            abandon(e);
        }
    }

    public static void finCarte() {
        if (!ouvert) return;
        ouvert = false;
        try {
            RenderSystem.getDevice().createCommandEncoder().writeTimestamp(releves, tour * 2 + 1);
            DE[tour] = numero;
            tour = (tour + 1) % VOL;
        } catch (RuntimeException | LinkageError e) {
            abandon(e);
        }
    }

    private static void abandon(Throwable e) {
        sansCarte = true;
        LoggerFactory.getLogger("reborn-hud/perf").warn("Temps de carte graphique indisponible", e);
    }

    /** Compteurs de la machine Java (module {@code jdk.management}, présent dans les JRE de Mojang ; sinon -1). */
    static final class Memoire {

        private static final com.sun.management.ThreadMXBean FIL = fil();

        private static com.sun.management.ThreadMXBean fil() {
            try {
                if (java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean f
                    && f.isThreadAllocatedMemorySupported() && f.isThreadAllocatedMemoryEnabled()) return f;
            } catch (RuntimeException | LinkageError e) {
                // mesure absente
            }
            return null;
        }

        /** Octets alloués par le fil courant depuis son départ. */
        static long octetsDuFil() { return FIL == null ? -1 : FIL.getCurrentThreadAllocatedBytes(); }

        /** Temps de processeur du fil courant, en nanosecondes. */
        static long processeurDuFil() {
            return FIL == null || !FIL.isCurrentThreadCpuTimeSupported() ? -1 : FIL.getCurrentThreadCpuTime();
        }

        /** Mémoire Java occupée, à lire après {@code System.gc()}. */
        static long occupee() {
            return java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        }

        /** Millisecondes depuis le lancement de la machine Java. */
        static long depuisLancement() {
            return System.currentTimeMillis() - java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
        }
    }
}
