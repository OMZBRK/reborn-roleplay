package fr.reborn.console;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocoleTest {

    private static final Etat ETAT = new Etat(19.98, 21.4, 12, 60, 5120, 10240, "Purpur 26.3", 1798200000000L);

    /** Instant de l'envoi. Proche du débordement : seule une différence de nanosecondes a un sens. */
    private static final long ENVOYE = Long.MAX_VALUE - 1_000_000;

    private static Protocole.Reponse lire(String json) {
        return Protocole.lire(json.getBytes(StandardCharsets.UTF_8), ENVOYE);
    }

    @Test
    void corpsConformeAuContrat() {
        byte[] corps = Protocole.corps("session-1", ETAT,
                List.of(new Ligne(1842, 1798200294084L, "INFO", "ShinobiCore", "été <b>")),
                List.of(new Resultat("id-1", "faite", "")));
        assertEquals("{\"protocole\":1,\"session\":\"session-1\",\"etat\":{\"tps\":19.98,\"mspt\":21.4,\"joueurs\":12,"
                + "\"joueursMax\":60,\"memoireMo\":5120,\"memoireMaxMo\":10240,\"version\":\"Purpur 26.3\","
                + "\"demarreA\":1798200000000},\"lignes\":[{\"n\":1842,\"t\":1798200294084,\"niveau\":\"INFO\","
                + "\"source\":\"ShinobiCore\",\"texte\":\"été <b>\"}],"
                + "\"resultats\":[{\"id\":\"id-1\",\"etat\":\"faite\",\"detail\":\"\"}]}",
                new String(corps, StandardCharsets.UTF_8));
    }

    @Test
    void corpsBorneLesPlusAnciennesDAbord() {
        // 2 000 « é » : 4 000 octets par ligne, 200 lignes ne tiennent pas sous 256 Ko.
        List<Ligne> lignes = LongStream.rangeClosed(1, 200)
                .mapToObj(n -> new Ligne(n, 1, "INFO", "Test", "é".repeat(2000))).toList();
        byte[] corps = Protocole.corps("s", ETAT, lignes, List.of());
        assertTrue(corps.length <= Protocole.CORPS_MAX, "taille " + corps.length);
        assertTrue(corps.length > Protocole.CORPS_MAX - 5000, "taille " + corps.length);
        JsonObject lu = JsonParser.parseString(new String(corps, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(1, lu.getAsJsonArray("lignes").get(0).getAsJsonObject().get("n").getAsInt());
    }

    @Test
    void reponseComplete() {
        Protocole.Reponse r = lire("""
                {"commandes":[{"id":"a","commande":"list","acteur":"Omar","expireA":1798200324084},null,{"commande":"x"}],
                 "maintenant":1798200294084,"ecoute":true,"depuis":1700,"prochainMs":1000,"champFutur":{}}""");
        assertEquals(List.of(new Commande("a", "list", "Omar", false, ENVOYE + 30_000_000_000L)), r.commandes());
        assertTrue(lire("{\"maintenant\":1,\"commandes\":[{\"id\":\"a\",\"commande\":\"list\",\"proprietaire\":true}]}")
                .commandes().getFirst().proprietaire());
        assertTrue(r.ecoute());
        assertEquals(1700, r.depuis());
        assertEquals(1000, r.attenteMs());
    }

    /** Ce qui reste vient des deux heures de l'API ; celle de la machine n'y entre pas. */
    @ParameterizedTest
    @CsvSource({"30000, 30000", "12000, 12000", "1, 1", "0, 0", "-5000, 0", "9000000000000, 30000"})
    void tempsQuiReste(long reste, long attendu) {
        Commande c = lire("{\"maintenant\":77,\"commandes\":[{\"id\":\"a\",\"commande\":\"list\",\"expireA\":"
                + (77 + reste) + "}]}").commandes().getFirst();
        assertEquals(attendu == 0, c.expiree(ENVOYE));
        assertFalse(attendu > 0 && c.expiree(ENVOYE + attendu * 1_000_000 - 1));
        assertTrue(c.expiree(ENVOYE + attendu * 1_000_000));
    }

    @Test
    void reponseVideOuCassee() {
        Protocole.Reponse r = lire("{\"maintenant\":1}");
        assertTrue(r.commandes().isEmpty());
        assertFalse(r.ecoute());
        assertEquals(1000, r.attenteMs());
        assertEquals(60_000, lire("{\"maintenant\":1,\"prochainMs\":999999999999}").attenteMs());
        assertThrows(RuntimeException.class, () -> lire("{}"));
        assertThrows(RuntimeException.class, () -> lire(""));
        assertThrows(RuntimeException.class, () -> lire("<html>"));
        assertThrows(RuntimeException.class, () -> lire("[]"));
    }
}
