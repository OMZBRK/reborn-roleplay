package fr.reborn.console;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Un envoi signé vers l'API et sa réponse vérifiée : l'échange de la console et les tuiles de la carte passent par ici. */
public final class ApiJeu {

    /** {@code statut} : code HTTP du refus, 0 sans réponse. {@code attenteMs} : délai demandé par l'API, 0 sinon. */
    public static final class Echec extends Exception {
        private final int statut;
        private final long attenteMs;

        private Echec(String raison, int statut, long attenteMs) {
            super(raison);
            this.statut = statut;
            this.attenteMs = attenteMs;
        }

        Echec(String raison) {
            this(raison, 0, 0);
        }

        public int statut() {
            return statut;
        }

        public long attenteMs() {
            return attenteMs;
        }
    }

    private static final long[] RECUL_MS = {5_000, 10_000, 30_000, 60_000};
    private static final int REPONSE_MAX = 256 * 1024;
    private static final long DELAI_S = 8;

    private final String serveur;
    private final String secret;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    public ApiJeu(String serveur, String secret) {
        this.serveur = serveur;
        this.secret = secret;
    }

    /** Attente après tant d'échecs de suite (1 au moins). */
    public static long recul(int echecs) {
        return RECUL_MS[Math.min(echecs, RECUL_MS.length) - 1];
    }

    /** Envoie ce corps JSON ; rend la réponse, une fois sa signature vérifiée. */
    public byte[] poster(URI adresse, byte[] corps) throws Echec, InterruptedException {
        String nonce = UUID.randomUUID().toString();
        HttpResponse<byte[]> reponse = envoyer(adresse, nonce, corps);
        if (reponse.statusCode() / 100 != 2) throw refus(reponse);
        String signature = reponse.headers().firstValue("X-Reborn-Response-Signature").orElse(null);
        if (!Signature.reponseValide(secret, nonce, reponse.body(), signature)) {
            throw new Echec("réponse mal signée, ignorée");
        }
        return reponse.body();
    }

    public void fermer() {
        http.shutdownNow();
    }

    private HttpResponse<byte[]> envoyer(URI adresse, String nonce, byte[] corps) throws Echec, InterruptedException {
        String horodatage = Long.toString(System.currentTimeMillis() / 1000);
        HttpRequest requete = HttpRequest.newBuilder(adresse)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-Reborn-Server", serveur)
                .header("X-Reborn-Timestamp", horodatage)
                .header("X-Reborn-Nonce", nonce)
                .header("X-Reborn-Signature", Signature.requete(secret, "POST", adresse.getRawPath(), serveur,
                        horodatage, nonce, corps))
                .POST(HttpRequest.BodyPublishers.ofByteArray(corps))
                .build();
        // Le délai de HttpRequest s'arrête aux en-têtes ; celui-ci couvre aussi un corps qui n'arrive jamais.
        CompletableFuture<HttpResponse<byte[]>> envoi =
                http.sendAsync(requete, BodyHandlers.limiting(BodyHandlers.ofByteArray(), REPONSE_MAX));
        try {
            return envoi.get(DELAI_S, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new Echec("pas de réponse (" + e.getCause().getClass().getSimpleName() + ")");
        } catch (TimeoutException e) {
            throw new Echec("pas de réponse en " + DELAI_S + " s");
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
        return new Echec("HTTP " + reponse.statusCode() + aide, reponse.statusCode(), secondes * 1000);
    }
}
