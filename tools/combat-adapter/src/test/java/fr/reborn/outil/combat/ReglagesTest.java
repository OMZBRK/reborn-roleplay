package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le config.yml livré, à partir d'un config.yml de développeur réduit aux réglages arrivés avec la 1.74. */
class ReglagesTest {

    private static final String RECU = """
            garde: {jutsu-reduction: 0.30, jutsu-usure: 36}
            energie: {cout: {div_poing: 25, juken_kaiten: 30, juken_64: 45, juken_lions: 50}}
            divergent: {delai: 6, degats: 0.6}
            """;

    private static Journal ecrire(Jar jar, String config) throws Exception {
        jar.texte("plugin.yml", "name: X\nversion: 1.74.0\nmain: a.B\napi-version: '26.3'\n");
        jar.texte("config.yml", config);
        Journal j = new Journal();
        new DescripteursPlugin().appliquer(jar, j);
        return j;
    }

    @SuppressWarnings("unchecked")
    private static Object lire(Map<String, Object> config, String cle) {
        Object o = config;
        for (String p : cle.split("\\.")) o = ((Map<String, Object>) o).get(p);
        return o;
    }

    @Test
    void lesReglagesDeLa174SontLivres() throws Exception {
        Jar jar = new Jar();
        assertEquals(List.of(), ecrire(jar, RECU).alertes, "aucun réglage inconnu");
        Map<String, Object> config = new Yaml().load(jar.texte("config.yml"));
        Map<String, Object> attendus = Map.ofEntries(
                Map.entry("energie.cout.juken_kaiten", 5000), Map.entry("energie.cout.juken_64", 12000), Map.entry("energie.cout.juken_lions", 15000),
                Map.entry("energie.cout.clan_uchiha_copie", 5000), Map.entry("energie.cout.clan_uchiha_boule", 12000),
                Map.entry("energie.cout.clan_uchiha_royaume", 15000), Map.entry("garde.jutsu-reduction", 0.3), Map.entry("garde.jutsu-usure", 18),
                Map.entry("degats-techniques-style", 2.0), Map.entry("esquive.cooldown-secondes", 2.0), Map.entry("styles-reserves.juken", List.of("Hyūga")),
                Map.entry("techniques-reservees.clan_uchiha", List.of("Uchiha")), Map.entry("techniques-fermees", List.of("clan_uchiha_royaume")));
        attendus.forEach((cle, valeur) -> assertEquals(valeur, lire(config, cle), cle));
        assertFalse(jar.texte("config.yml").contains("div"), "les techniques divergentes sont sorties du jeu : leurs réglages ne feraient rien");
    }

    @Test
    void chaqueReglageEstExplique() throws Exception {
        Jar jar = new Jar();
        ecrire(jar, RECU);
        String[] l = jar.texte("config.yml").split("\n");
        for (int i = 1; i < l.length; i++) {
            if (!l[i].isBlank() && !l[i].strip().startsWith("#")) assertTrue(l[i - 1].strip().startsWith("#"), "sans explication : " + l[i]);
        }
    }

    @Test
    void unReglageInconnuEstSignale() throws Exception {
        Journal j = ecrire(new Jar(), RECU + "marionnettes: {fil: 3}\n");
        assertEquals(List.of("réglage inconnu de reglages.txt : marionnettes.fil"), j.alertes);
    }
}
