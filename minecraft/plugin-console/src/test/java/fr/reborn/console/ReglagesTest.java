package fr.reborn.console;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReglagesTest {

    private static final String SECRET = "secret-de-test-pour-le-jeu-0123456789";
    private static final String SHINOBI = """
            reborn:
              api-url: "https://api.exemple.test/v1/"
              server-id: "dev"
              game-secret: "%s"
            """.formatted(SECRET);

    private static YamlConfiguration yaml(String texte) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(texte);
        return yaml;
    }

    private static YamlConfiguration ressource(String nom) throws IOException, InvalidConfigurationException {
        try (InputStream flux = ReglagesTest.class.getResourceAsStream("/" + nom)) {
            return yaml(new String(flux.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Reglages lire(String siens, String shinobi, Map<String, String> env)
            throws InvalidConfigurationException {
        return Reglages.lire(yaml(siens), yaml(shinobi), env::get);
    }

    @Test
    void fichierLivreRepritShinobiCore() throws Exception {
        Reglages r = Reglages.lire(ressource("config.yml"), yaml(SHINOBI), nom -> null);
        assertNull(r.probleme());
        assertEquals("https://api.exemple.test/v1/game/console/echange", r.adresse().toString());
        assertEquals("https://api.exemple.test/v1/game/carte/tuiles", r.adresseTuiles().toString());
        assertTrue(r.carte());
        assertEquals("dev", r.serveur());
        assertEquals(SECRET, r.secret());
        assertTrue(r.commandes());
        assertEquals(List.of("op", "deop"), r.toujoursRefusees());
        assertFalse(r.toString().contains(SECRET));
    }

    @Test
    void pluginYmlLisible() throws Exception {
        YamlConfiguration plugin = ressource("plugin.yml");
        assertEquals("RebornConsole", plugin.getString("name"));
        assertEquals(RebornConsole.class.getName(), plugin.getString("main"));
        assertEquals("26.3", plugin.getString("api-version"));
        assertEquals("rebornconsole.etat", plugin.getString("commands.rebornconsole.permission"));
    }

    @Test
    void sesReglagesPassentAvant() throws Exception {
        Reglages r = lire("api-url: http://localhost:3000/v1\nserver-id: build\ngame-secret: " + "b".repeat(32),
                SHINOBI, Map.of("REBORN_SERVER_ID", "prod"));
        assertEquals("build", r.serveur());
        assertEquals("b".repeat(32), r.secret());
        assertEquals("localhost", r.adresse().getHost());
        assertFalse(r.enClair());
        assertTrue(lire("api-url: http://api.exemple.test/v1", SHINOBI, Map.of()).enClair());
    }

    @Test
    void variablesDEnvironnement() throws Exception {
        Reglages r = lire("game-secret: " + "b".repeat(32), "reborn: {api-url: 'https://api.exemple.test/v1'}",
                Map.of("REBORN_GAME_SECRET", "e".repeat(32), "REBORN_SERVER_ID", "prod"));
        assertNull(r.probleme());
        assertEquals("e".repeat(32), r.secret());
        assertEquals("prod", r.serveur());
    }

    @Test
    void problemesDitsSansLeSecret() throws Exception {
        assertNotNull(lire("", "", Map.of()).probleme());
        assertNotNull(lire("api-url: pas une adresse", SHINOBI, Map.of()).probleme());
        assertNotNull(lire("api-url: 'ftp://exemple.test/v1'", SHINOBI, Map.of()).probleme());
        assertNotNull(lire("server-id: Dev_1", SHINOBI, Map.of()).probleme());
        String court = lire("game-secret: trop-court", SHINOBI, Map.of()).probleme();
        assertTrue(court.contains("trop court") && !court.contains("trop-court"));
    }

    /** Le config.yml d'un serveur déjà installé n'a pas la clé : la carte marche quand même. */
    @Test
    void carteActiveSaufSiOnLaCoupe() throws Exception {
        assertTrue(lire("", SHINOBI, Map.of()).carte());
        assertFalse(lire("carte: {actif: false}", SHINOBI, Map.of()).carte());
        assertFalse(lire("carte: {actif: 'true'}", SHINOBI, Map.of()).carte());
    }

    @Test
    void leDouteFerme() throws Exception {
        assertFalse(lire("commandes: 'true'", SHINOBI, Map.of()).commandes());
        assertFalse(lire("commandes: oui", SHINOBI, Map.of()).commandes());
        assertFalse(lire("", SHINOBI, Map.of()).commandes());
        assertEquals(List.of("op", "deop"), lire("toujours-refusees:", SHINOBI, Map.of()).toujoursRefusees());
        assertEquals(List.of("stop"), lire("toujours-refusees: stop", SHINOBI, Map.of()).toujoursRefusees());
        assertEquals(List.of(), lire("toujours-refusees: []", SHINOBI, Map.of()).toujoursRefusees());
    }
}
