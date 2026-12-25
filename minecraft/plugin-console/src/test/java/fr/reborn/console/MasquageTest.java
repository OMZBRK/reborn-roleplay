package fr.reborn.console;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class MasquageTest {

    private static final String SECRET = "secret-de-test-pour-le-jeu-0123456789";
    private final Masquage masquage = new Masquage(List.of(SECRET));

    private void devient(String attendu, String texte) {
        assertEquals(attendu, masquage.appliquer(texte));
    }

    @Test
    void adressesV4() {
        devient("Omar[/[ip masquée]] logged in", "Omar[/203.0.113.7:54321] logged in");
        devient("Perdu : [ip masquée].", "Perdu : 203.0.113.7.");
        devient("ip=[ip masquée], fin", "ip=203.0.113.7, fin");
    }

    @Test
    void adressesV6() {
        devient("Omar[/[ip masquée]] logged in", "Omar[/[2001:db8:0:0:0:0:0:1]:54321] logged in");
        devient("de [ip masquée] vers [ip masquée]", "de 2001:db8::1 vers fe80::1%eth0");
        devient("ip:[ip masquée] refusée", "ip:2001:DB8::A:1 refusée");
        devient("[ip masquée] parti", "2001:db8:0:0:0:0:0:1:54321 parti");
        devient("[ip masquée] parti", "::ffff:203.0.113.7 parti");
        devient("[ip masquée]: refusée", "2001:db8:0:0:0:0:0:1: refusée");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:34:56 INFO]: Done (26.3.1s)! For help, type \"help\"",
            "Loading Purpur 26.3-2662 for Minecraft 26.3, API 1.21.4",
            "std::map et org.bukkit.Foo::bar, 3 :: 4",
            "UUID of player Omar is 7f1c2b0a-1111-4222-8333-944455556666",
            "TPS from last 1m, 5m, 15m: 20.0, 20.0, 19.98",
            "Secret play-token chargé (source : config.yml).",
            "Loaded basic settings for world",
            "x=12.5 y=64.0 z=-120.25 à 12:34:56"})
    void lignesOrdinairesIntactes(String ligne) {
        devient(ligne, ligne);
    }

    @Test
    void motsDePasse() {
        devient("Omar issued server command: /login [masqué]", "Omar issued server command: /login hunter2");
        devient("Omar issued server command: /authme:register [masqué]",
                "Omar issued server command: /authme:register hunter2 hunter2");
        devient("CONSOLE issued server command: /sudo Toto login [masqué]",
                "CONSOLE issued server command: /sudo Toto login hunter2");
        devient("password=[masqué]&user=omar", "password=hunter2&user=omar");
        devient("game-secret: [masqué]", "game-secret: 'mot de passe'");
        devient("{\"access_token\":[masqué],\"n\":1}", "{\"access_token\":\"abc def\",\"n\":1}");
        devient("mot de passe : [masqué]", "mot de passe : hunter2");
        devient("mysql://reborn:[masqué]@base:3306/jeu", "mysql://reborn:hunter2@base:3306/jeu");
    }

    @Test
    void lignePiegeeTraiteeVite() {
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            for (String motif : List.of("secret", "a:", "1.", "eyJa", "-eyJ", "eyJabcdefghijk.", "\"token\":\"", "/login ", "issued server command: ", "://a:")) {
                masquage.appliquer(motif.repeat(8000).substring(0, 8000));
            }
        });
    }

    /** Le motif des jetons relisait la suite depuis chaque « -eyJ ». */
    @Test
    void jetonPiegeTraiteVite() {
        String ligne = "-eyJ".repeat(25_000);
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> devient(ligne, ligne));
    }

    @Test
    void commandesRecuesDuPanel() {
        for (String[] cas : new String[][] {
                {"login [masqué]", "login hunter2"},
                {"/login [masqué]", "/login hunter2"},
                {"sudo Toto login [masqué]", "sudo Toto login azerty"},
                {"sudo Toto /register [masqué]", "sudo Toto /register a b"},
                {"execute as Toto run authme:Login [masqué]", "execute as Toto run authme:Login azerty"},
                {"authme changepassword [masqué]", "authme changepassword Toto a"},
                {"say le relogin marche", "say le relogin marche"},
                {"ban-ip [ip masquée]", "ban-ip 203.0.113.7"}}) {
            assertEquals(cas[0], masquage.commande(cas[1]));
        }
    }

    @Test
    void jetonsReconnusALeurForme() {
        devient("Authorization: Basic [masqué]", "Authorization: Basic cmVib3JuOm1kcA==");
        // Jeton de bot fabriqué ici : la forme seulement, pour ne pas ressembler à un vrai dans le dépôt.
        devient("connecté avec [masqué] ici", "connecté avec " + "M".repeat(26) + "." + "G".repeat(6) + "."
                + "x".repeat(38) + " ici");
        devient("Authorization: Bearer [masqué]", "Authorization: Bearer abcdef0123456789");
        devient("jeton reçu [masqué] ici", "jeton reçu eyJzdWIiOiIxMjM0In0.c2lnbmF0dXJlLWZhY3RpY2U ici");
        devient("https://discord.com/api/webhooks/123/[masqué]", "https://discord.com/api/webhooks/123/aBc-dEf_123");
        devient("valeur [masqué] lue", "valeur " + SECRET + " lue");
    }
}
