package fr.reborn.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.reborn.console.pont.OrdrePanel;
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
    private static final String PANNE = "{}";
    private static final String DEBUT = "{\"maintenant\":" + HEURE_API + ",\"prochainMs\":1000";

    private final BlockingQueue<JsonObject> recus = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> reponses = new LinkedBlockingQueue<>();
    private final BlockingQueue<Commande> lancees = new LinkedBlockingQueue<>();
    private final Tampon tampon = new Tampon(new Masquage(List.of()));
    private volatile String secretApi = SECRET;
    private final Modules modules = new Modules(Logger.getLogger("LiaisonTest"));
    private final FauxModule creatures = new FauxModule();
    private HttpServer api;
    private Pont pont;
    private Liaison liaison;

    @BeforeEach
    void demarrer() throws IOException {
        api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        api.createContext("/v1/game/console/echange", this::repondre);
        api.start();
        URI adresse = URI.create("http://127.0.0.1:" + api.getAddress().getPort() + "/v1/game/console/echange");
        Reglages reglages = new Reglages(adresse, "dev", SECRET, true, List.of("op"), true, null);
        pont = new Pont(modules, true, new Masquage(List.of()), Runnable::run, Logger.getLogger("LiaisonTest"));
        liaison = new Liaison(reglages, new ReglesCommande(true, List.of("op")), tampon, () -> ETAT, lancees::add, pont,
                Logger.getLogger("LiaisonTest"));
        modules.brancher(null, creatures);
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
        // Le fil principal relève les modules chaque seconde ; ici, avant chaque réponse.
        pont.relever();
        byte[] reponse = (texte == null ? DEBUT + "}" : texte).getBytes(StandardCharsets.UTF_8);
        boolean valide = attendue.equals(e.getRequestHeaders().getFirst("X-Reborn-Signature"));
        e.getResponseHeaders().set("X-Reborn-Response-Signature", signer(nonce, reponse));
        e.sendResponseHeaders(!valide ? 401 : texte != null && texte.equals(PANNE) ? 400 : 200, reponse.length);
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

    // ── Pont (CREATURES.md §4) ────────────────────────────────────────────

    private static String pont(String... ordres) {
        return DEBUT + ",\"pont\":{\"version\":1,\"suivis\":[{\"module\":\"creatures\",\"empreinte\":null}],\"ordres\":["
                + String.join(",", ordres) + "]}}";
    }

    private static String ordre(String id, long expireA) {
        return "{\"id\":\"" + id + "\",\"module\":\"creatures\",\"action\":\"pause\",\"donnees\":{\"pause\":true},"
                + "\"acteur\":\"Omar\",\"expireA\":" + expireA + "}";
    }

    /** RebornConsole 1.1.0 devant une API qui ne connaît pas le pont : un seul champ inconnu et tout serait refusé. */
    @Test
    void ancienneApiAucunPont() throws Exception {
        liaison.demarrer();
        for (int i = 0; i < 3; i++) assertFalse(prochain().has("pont"), "échange " + i);
        assertFalse(modules.relie());
        assertEquals(0, liaison.suivi().echecs());
    }

    @Test
    void ordreFaitUneSeuleFoisEtIssueRendueJusquALaReponse() throws Exception {
        String bon = ordre("o-1", HEURE_API + 30_000);
        reponses.add(pont(bon, bon, ordre("o-2", HEURE_API)));
        reponses.add("<html>"); // réponse perdue : les issues restent en file
        for (int i = 0; i < 3; i++) reponses.add(pont(bon));
        liaison.demarrer();

        assertFalse(prochain().has("pont"), "le premier échange n'en a jamais");
        // Proposé, mais les modules n'ont pas encore été relevés : les issues, elles, n'attendent pas.
        String attendues = "[{\"id\":\"o-1\",\"etat\":\"faite\",\"detail\":\"Apparitions en pause.\"},"
                + "{\"id\":\"o-2\",\"etat\":\"refusee\",\"detail\":\"" + Pont.TROP_TARD + "\"}]";
        JsonObject avantLeReleve = prochain().getAsJsonObject("pont");
        assertFalse(avantLeReleve.get("pret").getAsBoolean());
        assertFalse(avantLeReleve.has("modules"));
        assertEquals(attendues, avantLeReleve.getAsJsonArray("resultats").toString());
        // Après l'échec, le pont est oublié jusqu'à la prochaine réponse valable (essai suivant à 5 s).
        assertFalse(prochain().has("pont"));
        assertEquals(attendues, prochain().getAsJsonObject("pont").getAsJsonArray("resultats").toString());
        // Reçues par l'API : elles ne repartent pas. « o-1 », redonné à chaque réponse, n'est exécuté qu'une fois.
        JsonObject ensuite = prochain().getAsJsonObject("pont");
        assertTrue(ensuite.getAsJsonArray("resultats").isEmpty());
        assertEquals(1, ensuite.getAsJsonArray("modules").size());
        assertEquals(List.of("o-1"), creatures.recus.stream().map(OrdrePanel::id).toList());
    }

    /** L'API revient à une version sans pont : un seul échange refusé, puis tout repart. */
    @Test
    void apiRevenueEnArriere() throws Exception {
        reponses.add(pont());
        reponses.add(pont());
        reponses.add(PANNE);
        liaison.demarrer();
        prochain();
        prochain();
        assertTrue(prochain().has("pont"));
        assertFalse(prochain().has("pont"));
        assertFalse(modules.relie());
    }

    /** Une réponse de plus de 256 Ko est ignorée entière : rien n'est exécuté, la boucle continue. */
    @Test
    void reponseTropGrande() throws Exception {
        reponses.add(pont(ordre("o-1", HEURE_API + 30_000)).replace("\"Omar\"", "\"" + "x".repeat(257 * 1024) + "\""));
        reponses.add(pont(ordre("o-2", HEURE_API + 30_000)));
        liaison.demarrer();
        prochain();
        for (int i = 0; i < 100 && liaison.suivi().echecs() == 0; i++) Thread.sleep(20);
        assertTrue(liaison.suivi().raison().startsWith("pas de réponse"), liaison.suivi().raison());
        assertTrue(creatures.recus.isEmpty());
        prochain();
        for (int i = 0; i < 100 && creatures.recus.isEmpty(); i++) Thread.sleep(20);
        assertEquals("o-2", creatures.recus.getFirst().id());
    }

    @Test
    void reculProgressif() {
        assertEquals(List.of(5_000L, 10_000L, 30_000L, 60_000L, 60_000L),
                List.of(ApiJeu.recul(1), ApiJeu.recul(2), ApiJeu.recul(3), ApiJeu.recul(4), ApiJeu.recul(50)));
    }
}
