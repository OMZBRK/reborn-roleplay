package fr.reborn.console;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Les échanges avec l'API : un seul à la fois, sur un fil à part. Le serveur appelle, personne ne l'appelle.
 *
 * <p>Le journal ne reçoit qu'un message quand la liaison tombe et un quand elle revient, jamais un par essai : ces
 * messages repartent eux aussi vers le panel.
 */
final class Liaison {

    /** Où en est la liaison, pour {@code /rebornconsole etat}. {@code derniereReponse} : ms Unix, 0 = jamais. */
    record Suivi(long derniereReponse, int echecs, String raison, boolean ecoute) {}

    private static final class Echec extends Exception {
        private final long attenteMs;

        Echec(String raison, long attenteMs) {
            super(raison);
            this.attenteMs = attenteMs;
        }
    }

    private static final long[] RECUL_MS = {5_000, 10_000, 30_000, 60_000};
    private static final int REPONSE_MAX = 256 * 1024;
    private static final int DEJA_VUES_MAX = 500;
    private static final long DELAI_S = 8;
    private static final long DERNIER_ECHANGE_S = 2;

    private final Reglages reglages;
    private final ReglesCommande regles;
    private final Tampon tampon;
    private final Supplier<Etat> etat;
    private final Consumer<Commande> lanceur;
    private final Pont pont;
    private final Logger journal;

    private final String session = UUID.randomUUID().toString();
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(4))
            .build();
    private final ScheduledExecutorService fil = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("RebornConsole-echange").daemon().factory());
    private final Queue<Resultat> resultats = new ConcurrentLinkedQueue<>();

    private volatile Suivi suivi = new Suivi(0, 0, null, false);
    private volatile boolean arret;

    // Fil d'échange seulement.
    private long depuis;
    private String raisonSignalee;
    private final Set<String> dejaVues = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> ancien) {
            return size() > DEJA_VUES_MAX;
        }
    });

    /**
     * @param lanceur reçoit chaque commande acceptée, sur le fil d'échange ; il rend son issue par {@link #rendre}
     */
    Liaison(Reglages reglages, ReglesCommande regles, Tampon tampon, Supplier<Etat> etat, Consumer<Commande> lanceur,
            Pont pont, Logger journal) {
        this.reglages = reglages;
        this.regles = regles;
        this.tampon = tampon;
        this.etat = etat;
        this.lanceur = lanceur;
        this.pont = pont;
        this.journal = journal;
    }

    void demarrer() {
        fil.execute(this::tour);
    }

    /** Un dernier échange si la liaison marche (l'issue d'un « stop », les dernières lignes), puis tout s'arrête. */
    void arreter() {
        arret = true;
        if (suivi.derniereReponse() > 0 && suivi.echecs() == 0) {
            try {
                fil.submit(this::echanger).get(DERNIER_ECHANGE_S, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException e) {
                // Tant pis : le serveur s'arrête sans attendre l'API.
            }
        }
        fil.shutdownNow();
        http.shutdownNow();
    }

    void rendre(Resultat resultat) {
        resultats.add(resultat);
    }

    Suivi suivi() {
        return suivi;
    }

    private void tour() {
        long attenteMs;
        try {
            boolean premier = suivi.derniereReponse() == 0;
            attenteMs = echanger();
            if (premier || raisonSignalee != null) journal.info("Panel relié.");
            raisonSignalee = null;
        } catch (InterruptedException e) {
            return;
        } catch (Echec e) {
            attenteMs = Math.max(e.attenteMs, echouer(e.getMessage()));
        } catch (Exception | LinkageError e) {
            // Quoi qu'il arrive, la boucle continue (LinkageError : jar remplacé pendant que le serveur tourne).
            attenteMs = echouer(e.getClass().getSimpleName());
        }
        if (!arret) fil.schedule(this::tour, attenteMs, TimeUnit.MILLISECONDS);
    }

    /** Note l'échec et rend l'attente avant le prochain essai. Un échec isolé ne va pas au journal. */
    private long echouer(String raison) {
        int echecs = suivi.echecs() + 1;
        // Plus d'écoute : l'API redira d'elle-même quelles lignes elle connaît, elle a pu redémarrer entre-temps.
        suivi = new Suivi(suivi.derniereReponse(), echecs, raison, false);
        pont.oublier();
        if (echecs > 1 && !raison.equals(raisonSignalee)) {
            journal.warning("Panel injoignable : " + raison + ". Nouveaux essais sans autre message.");
            raisonSignalee = raison;
        }
        return recul(echecs);
    }

    static long recul(int echecs) {
        return RECUL_MS[Math.min(echecs, RECUL_MS.length) - 1];
    }

    /** Un échange complet ; rend l'attente demandée par l'API avant le suivant. */
    private long echanger() throws Exception {
        List<Ligne> lignes = suivi.ecoute() ? tampon.depuis(depuis, Protocole.LIGNES_MAX) : List.of();
        List<Resultat> rendus = resultats.stream().limit(Protocole.RESULTATS_MAX).toList();
        Pont.Envoi envoi = pont.preparer();
        String nonce = UUID.randomUUID().toString();
        long envoyeNs = System.nanoTime();
        HttpResponse<byte[]> reponse = envoyer(nonce,
                Protocole.corps(session, etat.get(), lignes, rendus, envoi == null ? null : envoi.json()));

        if (reponse.statusCode() / 100 != 2) throw refus(reponse);
        String signature = reponse.headers().firstValue("X-Reborn-Response-Signature").orElse(null);
        if (!Signature.reponseValide(reglages.secret(), nonce, reponse.body(), signature)) {
            throw new Echec("réponse mal signée, ignorée", 0);
        }
        Protocole.Reponse r;
        try {
            r = Protocole.lire(reponse.body(), envoyeNs);
        } catch (RuntimeException e) {
            throw new Echec("réponse illisible", 0);
        }

        // Les issues ne quittent la file qu'une fois reçues par l'API.
        rendus.forEach(resultats::remove);
        pont.recu(envoi, r.pont());
        depuis = r.depuis();
        suivi = new Suivi(System.currentTimeMillis(), 0, null, r.ecoute());
        if (!arret) {
            r.commandes().forEach(this::recevoir);
            // Même mémoire que les commandes : un identifiant déjà vu n'est jamais rejoué.
            if (r.pont() != null) r.pont().ordres().stream().filter(o -> dejaVues.add(o.id())).forEach(pont::recevoir);
        }
        return r.attenteMs();
    }

    private HttpResponse<byte[]> envoyer(String nonce, byte[] corps) throws Exception {
        String horodatage = Long.toString(System.currentTimeMillis() / 1000);
        HttpRequest requete = HttpRequest.newBuilder(reglages.adresse())
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-Reborn-Server", reglages.serveur())
                .header("X-Reborn-Timestamp", horodatage)
                .header("X-Reborn-Nonce", nonce)
                .header("X-Reborn-Signature", Signature.requete(reglages.secret(), "POST",
                        reglages.adresse().getRawPath(), reglages.serveur(), horodatage, nonce, corps))
                .POST(HttpRequest.BodyPublishers.ofByteArray(corps))
                .build();
        // Le délai de HttpRequest s'arrête aux en-têtes ; celui-ci couvre aussi un corps qui n'arrive jamais.
        CompletableFuture<HttpResponse<byte[]>> envoi =
                http.sendAsync(requete, BodyHandlers.limiting(BodyHandlers.ofByteArray(), REPONSE_MAX));
        try {
            return envoi.get(DELAI_S, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new Echec("pas de réponse (" + e.getCause().getClass().getSimpleName() + ")", 0);
        } catch (TimeoutException e) {
            throw new Echec("pas de réponse en " + DELAI_S + " s", 0);
        } finally {
            envoi.cancel(true);
        }
    }

    private static Echec refus(HttpResponse<?> reponse) {
        String aide = switch (reponse.statusCode()) {
            case 401 -> " (signature refusée : vérifier game-secret, server-id et l'heure du serveur)";
            case 404 -> " (l'API ne connaît pas encore la console)";
            case 429 -> " (trop d'échanges)";
            default -> "";
        };
        long secondes = reponse.headers().firstValue("Retry-After")
                .filter(v -> v.matches("\\d{1,4}")).map(Long::parseLong).orElse(0L);
        return new Echec("HTTP " + reponse.statusCode() + aide, secondes * 1000);
    }

    private void recevoir(Commande c) {
        if (!dejaVues.add(c.id())) return;
        // Le vrai nom de la commande attend le fil principal : les commandes du serveur ne se lisent que de là.
        String refus = regles.refus(c, System.nanoTime(), nom -> null);
        if (refus == null) {
            lanceur.accept(c);
        } else {
            rendre(Resultat.refusee(c, refus));
        }
    }
}
