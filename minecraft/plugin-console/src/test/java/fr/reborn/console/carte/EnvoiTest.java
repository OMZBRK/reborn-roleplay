package fr.reborn.console.carte;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.reborn.console.ApiJeu;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** L'envoi des tuiles contre une petite API locale : signature, corps, échecs. */
class EnvoiTest {

    private static final String SECRET = "secret-de-test-pour-le-jeu-0123456789";
    private static final String ROUTE = "/v1/game/carte/tuiles";

    @TempDir
    Path racine;
    private final List<String> messages = new ArrayList<>();
    /** Un journal à part : un autre du même nom garderait les messages des autres essais. */
    private final Logger journal = Logger.getAnonymousLogger();
    private final List<JsonObject> recus = new ArrayList<>();
    private volatile int statut = 200;
    private volatile String secretApi = SECRET;
    /** L'API répond 500 à cette tuile, quoi qu'il arrive. */
    private volatile int tuileEnPanne = -1;
    /** Temps que l'API met à répondre. */
    private volatile long lenteurNs;
    private volatile long heureNs;
    private HttpServer serveur;
    private ApiJeu api;
    private Tuiles tuiles;
    private Envoi envoi;

    @BeforeEach
    void demarrer() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        serveur.createContext(ROUTE, this::repondre);
        serveur.start();
        journal.setUseParentHandlers(false);
        journal.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                messages.add(r.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        api = new ApiJeu("dev", SECRET);
        tuiles = new Tuiles(racine);
        envoi = new Envoi(tuiles, api, URI.create("http://127.0.0.1:" + serveur.getAddress().getPort() + ROUTE), journal,
                () -> heureNs);
    }

    @AfterEach
    void arreter() {
        api.fermer();
        serveur.stop(0);
    }

    private void repondre(HttpExchange e) throws IOException {
        byte[] corps = e.getRequestBody().readAllBytes();
        var entetes = e.getRequestHeaders();
        String nonce = entetes.getFirst("X-Reborn-Nonce");
        String attendue = signer(SECRET, String.join("\n", "REBORN-GAME-V1", "POST", ROUTE, "dev",
                entetes.getFirst("X-Reborn-Timestamp"), nonce, ""), corps);
        boolean valide = attendue.equals(entetes.getFirst("X-Reborn-Signature"))
                && "dev".equals(entetes.getFirst("X-Reborn-Server"))
                && entetes.getFirst("Content-Type").startsWith("application/json");
        JsonObject recu = JsonParser.parseString(new String(corps, StandardCharsets.UTF_8)).getAsJsonObject();
        if (valide) recus.add(recu);
        heureNs += lenteurNs;
        byte[] reponse = "{}".getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("X-Reborn-Response-Signature",
                signer(secretApi, "REBORN-REPONSE-V1\n" + nonce + "\n", reponse));
        e.sendResponseHeaders(!valide ? 401 : recu.get("tx").getAsInt() == tuileEnPanne ? 500 : statut, reponse.length);
        e.getResponseBody().write(reponse);
        e.close();
    }

    private static String signer(String secret, String entete, byte[] corps) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(entete.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(corps));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void dessiner(int... tuilesX) throws IOException {
        for (int tx : tuilesX) tuiles.poser(new Morceau("world", 16 * tx, -17), TuilesTest.uni(0xFF336699), 0);
        tuiles.ecrire();
    }

    /** @param s secondes depuis le début de l'essai ; le repos d'une tuile en prend 3 */
    private void passer(double s) throws Exception {
        heureNs = (long) (s * TimeUnit.SECONDS.toNanos(1));
        envoi.passer();
    }

    @Test
    void uneTuileALaFoisSigneeEtComplete() throws Exception {
        dessiner(3, 4);
        passer(2);
        assertTrue(recus.isEmpty(), "encore retouchée il y a moins de 3 s");
        passer(4);
        assertEquals(1, recus.size());
        assertEquals(1, tuiles.attente());
        JsonObject corps = recus.getFirst();
        assertEquals(List.of("protocole", "monde", "tx", "tz", "png"), List.copyOf(corps.keySet()));
        assertEquals(1, corps.get("protocole").getAsInt());
        assertEquals("world", corps.get("monde").getAsString());
        assertEquals(3, corps.get("tx").getAsInt());
        assertEquals(-2, corps.get("tz").getAsInt());
        assertArrayEquals(Files.readAllBytes(racine.resolve("world/3_-2.png")),
                Base64.getDecoder().decode(corps.get("png").getAsString()));
        passer(5);
        passer(6);
        assertEquals(2, recus.size(), "rien ne repart sans changement");
        assertFalse(Files.exists(racine.resolve("world/3_-2.envoi")));
        assertTrue(messages.isEmpty());
    }

    @Test
    void apiAncienneDixMinutesDeSilenceEtUneSeuleLigne() throws Exception {
        statut = 404;
        dessiner(0);
        passer(10);
        passer(11);
        passer(609);
        assertEquals(1, recus.size());
        passer(610);
        assertEquals(2, recus.size());
        assertEquals(1, messages.size(), messages.toString());
        statut = 200;
        passer(1210);
        assertEquals(0, tuiles.attente(), "la tuile a attendu");
    }

    @Test
    void repliProgressif() throws Exception {
        statut = 503;
        dessiner(0);
        for (double s : new double[] {10, 14.9, 15, 24.9, 25, 54.9, 55, 114.9, 115}) passer(s);
        assertEquals(5, recus.size(), "essais à 10, 15, 25, 55 et 115 s");
        assertEquals(1, messages.size(), messages.toString());
        assertEquals(1, tuiles.attente());
    }

    /** L'attente part de l'échec, pas du début de l'essai : une API muette en prend 8 s à elle seule. */
    @Test
    void repliCompteDepuisLEchec() throws Exception {
        statut = 503;
        lenteurNs = TimeUnit.SECONDS.toNanos(8);
        dessiner(0);
        for (double s : new double[] {10, 22.9}) passer(s);
        assertEquals(1, recus.size(), "échec à 18 s, donc rien avant 23 s");
        for (double s : new double[] {23, 40.9}) passer(s);
        assertEquals(2, recus.size(), "échec à 31 s, donc rien avant 41 s");
        passer(41);
        assertEquals(3, recus.size());
    }

    @Test
    void uneTuileToujoursEnEchecLaissePasserLesAutres() throws Exception {
        tuileEnPanne = 0;
        dessiner(0, 1, 2, 3, 4);
        for (int s = 10; s < 600; s++) {
            passer(s);
            // La carte vit : une tuile change toutes les 20 s, et part entre deux échecs de l'autre.
            if (s < 500 && s % 20 == 0) {
                tuiles.poser(new Morceau("world", 16, -17), TuilesTest.uni(0xFF000000 | s), heureNs);
                tuiles.ecrire();
            }
        }
        assertEquals(Set.of(0, 1, 2, 3, 4), recus.stream().map(r -> r.get("tx").getAsInt()).collect(Collectors.toSet()));
        assertEquals(1, tuiles.attente(), "seule la tuile en échec attend encore");
        assertEquals(1, messages.size(), messages.toString());
    }

    @Test
    void reponseMalSigneeLaTuileReste() throws Exception {
        secretApi = "un-autre-secret-de-test-0123456789";
        dessiner(0);
        passer(10);
        assertEquals(1, recus.size());
        assertEquals(1, tuiles.attente());
    }

    @Test
    void uneTuileRefuseeNeBloquePasLesAutres() throws Exception {
        statut = 400;
        dessiner(0, 1);
        passer(10);
        statut = 200;
        passer(15);
        assertEquals(1, recus.getLast().get("tx").getAsInt());
        assertEquals(0, tuiles.attente());
    }
}
