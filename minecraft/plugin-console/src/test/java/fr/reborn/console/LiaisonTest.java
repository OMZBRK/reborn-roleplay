package fr.reborn.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La liaison contre une petite API locale : signature, écoute, commandes, réponse mal signée. */
class LiaisonTest {

    private static final String SECRET = "secret-de-test-pour-le-jeu-0123456789";
    private static final Etat ETAT = new Etat(20, 5, 0, 10, 1, 2, "Test", 1);
    /** Heure de l'API, sans aucun rapport avec celle de la machine : la liaison ne doit pas s'en apercevoir. */
    private static final long HEURE_API = 5_000_000;
    private static final String DEBUT = "{\"maintenant\":" + HEURE_API + ",\"prochainMs\":1000";

    private final BlockingQueue<JsonObject> recus = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> reponses = new LinkedBlockingQueue<>();
    private final BlockingQueue<Commande> lancees = new LinkedBlockingQueue<>();
    private final Tampon tampon = new Tampon(new Masquage(List.of()));
    private volatile String secretApi = SECRET;
    private HttpServer api;
    private Liaison liaison;

    @BeforeEach
    void demarrer() throws IOException {
        api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        api.createContext("/v1/game/console/echange", this::repondre);
        api.start();
        URI adresse = URI.create("http://127.0.0.1:" + api.getAddress().getPort() + "/v1/game/console/echange");
        Reglages reglages = new Reglages(adresse, "dev", SECRET, true, List.of("op"), null);
        liaison = new Liaison(reglages, new ReglesCommande(true, List.of("op")), tampon, () -> ETAT, lancees::add,
                Logger.getLogger("LiaisonTest"));
    }

    @AfterEach
    void arreter() {
        if (liaison != null) liaison.arreter();
        api.stop(0);
    }

    private void repondre(HttpExchange e) throws IOException {
        byte[] corps = e.getRequestBody().readAllBytes();
        String nonce = e.getRequestHeaders().getFirst("X-Reborn-Nonce");
        String attendue = Signature.requete(SECRET, "POST", e.getRequestURI().getRawPath(),
                e.getRequestHeaders().getFirst("X-Reborn-Server"), e.getRequestHeaders().getFirst("X-Reborn-Timestamp"),
                nonce, corps);
        String texte = reponses.poll();
        byte[] reponse = (texte == null ? DEBUT + "}" : texte).getBytes(StandardCharsets.UTF_8);
        boolean valide = attendue.equals(e.getRequestHeaders().getFirst("X-Reborn-Signature"));
        e.getResponseHeaders().set("X-Reborn-Response-Signature", signer(nonce, reponse));
        e.sendResponseHeaders(valide ? 200 : 401, reponse.length);
        e.getResponseBody().write(reponse);
        e.close();
        recus.add(JsonParser.parseString(new String(corps, StandardCharsets.UTF_8)).getAsJsonObject());
    }

    private String signer(String nonce, byte[] corps) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretApi.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(("REBORN-REPONSE-V1\n" + nonce + "\n").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(corps));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private JsonObject prochain() throws InterruptedException {
        JsonObject recu = recus.poll(10, TimeUnit.SECONDS);
        assertNotNull(recu, "aucun échange reçu");
        return recu;
    }

    private static String commande(String id, String texte, long expireA) {
        return "{\"id\":\"" + id + "\",\"commande\":\"" + texte + "\",\"acteur\":\"Omar\",\"expireA\":" + expireA + "}";
    }

    @Test
    void lignesEnvoyeesSeulementQuandQuelquUnRegarde() throws Exception {
        tampon.deposer(new Evenement(1, "INFO", "Test", "bonjour", null));
        reponses.add(DEBUT + ",\"ecoute\":true,\"depuis\":0}");
        reponses.add(DEBUT + ",\"ecoute\":true,\"depuis\":1}");
        liaison.demarrer();
        assertTrue(prochain().getAsJsonArray("lignes").isEmpty());
        assertEquals("bonjour", prochain().getAsJsonArray("lignes").get(0).getAsJsonObject().get("texte").getAsString());
        assertTrue(prochain().getAsJsonArray("lignes").isEmpty());
    }

    @Test
    void commandesTriees() throws Exception {
        long plusTard = HEURE_API + 30_000;
        String bonne = commande("a", "list", plusTard);
        reponses.add(DEBUT + ",\"commandes\":[" + bonne + "," + bonne + ","
                + commande("b", "minecraft:op Toto", plusTard) + "," + commande("c", "list", HEURE_API) + "]}");
        reponses.add(DEBUT + ",\"commandes\":[" + bonne + "]}");
        liaison.demarrer();
        assertTrue(prochain().getAsJsonArray("resultats").isEmpty());
        JsonArray issues = prochain().getAsJsonArray("resultats");
        assertEquals(2, issues.size());
        assertEquals("b", issues.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals("refusee", issues.get(0).getAsJsonObject().get("etat").getAsString());
        assertEquals("c", issues.get(1).getAsJsonObject().get("id").getAsString());
        // Reçues par l'API : elles ne repartent pas. Et « a », vue trois fois, n'est lancée qu'une.
        assertTrue(prochain().getAsJsonArray("resultats").isEmpty());
        Commande lancee = lancees.poll();
        assertEquals("a", lancee.id());
        assertFalse(lancee.expiree(System.nanoTime()));
        assertTrue(lancee.expiree(System.nanoTime() + TimeUnit.SECONDS.toNanos(30)));
        assertNull(lancees.poll());
    }

    @Test
    void reponseSansHeureIgnoree() throws Exception {
        reponses.add("{\"prochainMs\":1000,\"commandes\":[" + commande("a", "list", Long.MAX_VALUE) + "]}");
        liaison.demarrer();
        prochain();
        for (int i = 0; i < 100 && liaison.suivi().echecs() == 0; i++) Thread.sleep(20);
        assertEquals("réponse illisible", liaison.suivi().raison());
        assertTrue(lancees.isEmpty());
    }

    @Test
    void reponseMalSigneeIgnoree() throws Exception {
        secretApi = "un-autre-secret-de-test-0123456789";
        reponses.add(DEBUT + ",\"ecoute\":true,\"commandes\":[" + commande("a", "list", Long.MAX_VALUE) + "]}");
        liaison.demarrer();
        prochain();
        for (int i = 0; i < 100 && liaison.suivi().echecs() == 0; i++) Thread.sleep(20);
        assertEquals("réponse mal signée, ignorée", liaison.suivi().raison());
        assertEquals(0, liaison.suivi().derniereReponse());
        assertFalse(liaison.suivi().ecoute());
        assertTrue(lancees.isEmpty());
    }

    @Test
    void derniereIssueEnvoyeeALArret() throws Exception {
        reponses.add("{\"maintenant\":1,\"prochainMs\":60000}");
        liaison.demarrer();
        prochain();
        for (int i = 0; i < 100 && liaison.suivi().derniereReponse() == 0; i++) Thread.sleep(20);
        liaison.rendre(new Resultat("stop-1", "faite", ""));
        liaison.arreter();
        liaison = null;
        assertEquals("stop-1", prochain().getAsJsonArray("resultats").get(0).getAsJsonObject().get("id").getAsString());
    }

    @Test
    void reculProgressif() {
        assertEquals(List.of(5_000L, 10_000L, 30_000L, 60_000L, 60_000L),
                List.of(Liaison.recul(1), Liaison.recul(2), Liaison.recul(3), Liaison.recul(4), Liaison.recul(50)));
    }
}
