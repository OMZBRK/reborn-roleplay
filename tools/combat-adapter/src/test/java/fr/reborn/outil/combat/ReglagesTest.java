package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le config.yml livré, à partir d'un config.yml de développeur réduit aux réglages arrivés avec la 1.74 puis la 1.209. */
class ReglagesTest {

    private static final String RECU = """
            garde: {jutsu-reduction: 0.30, jutsu-usure: 36}
            energie: {cout: {div_poing: 25, juken_kaiten: 30, juken_64: 45, juken_lions: 50}}
            divergent: {delai: 6, degats: 0.6}
            degats-base: 11.0
            degats-techniques:
              jutsus: {d: 20, c: 30, b: 42, a: 58, s: 80}
              corps-a-corps: {d: 16, c: 25, b: 36, a: 56, s: 75}
            endurance: {active: true, par-seconde: 30, delai: 20, delai-essouffle: 30, reprise: 25, m1: 5, r: 18, m1-katana: 6, r-katana: 20, m1-lourd: 9, r-lourd: 25}
            aura-chakra: {degats-bonus: 0.2, consommation-par-seconde: 2.0}
            prison: {resistance-lanceur: 50}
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
    void lesReglagesSontLivres() throws Exception {
        Jar jar = new Jar();
        assertEquals(List.of(), ecrire(jar, RECU).alertes, "aucun réglage inconnu");
        Map<String, Object> config = new Yaml().load(jar.texte("config.yml"));
        Map<String, Object> attendus = Map.ofEntries(
                Map.entry("energie.cout.juken_kaiten", 5000), Map.entry("energie.cout.juken_64", 12000), Map.entry("energie.cout.juken_lions", 15000),
                Map.entry("energie.cout.clan_uchiha_copie", 5000), Map.entry("energie.cout.clan_uchiha_boule", 12000),
                Map.entry("energie.cout.clan_uchiha_royaume", 15000), Map.entry("garde.jutsu-reduction", 0.3), Map.entry("garde.jutsu-usure", 18),
                Map.entry("degats-techniques-style", 2.0), Map.entry("esquive.cooldown-secondes", 2.0), Map.entry("styles-reserves.juken", List.of("Hyūga")),
                Map.entry("techniques-reservees.clan_uchiha", List.of("Uchiha")), Map.entry("techniques-fermees", List.of("clan_uchiha_royaume")),
                Map.entry("familles-fermees", List.of()), Map.entry("version-reglages", 2));
        attendus.forEach((cle, valeur) -> assertEquals(valeur, lire(config, cle), cle));
        assertFalse(jar.texte("config.yml").contains("div"), "les techniques divergentes sont sorties du jeu : leurs réglages ne feraient rien");
    }

    /** Un chiffre du développeur resté tel quel (30 sur sa jauge de 100) rendrait la technique gratuite : 30 points sur 16 000. */
    @Test
    void aucunPrixNEstResteALEchelleDuDeveloppeur() throws Exception {
        Jar jar = new Jar();
        ecrire(jar, RECU.replace("energie: {", "energie: {cout-par-grade: {genin: 15, chunin: 30, jonin: 55}, cout-corps-a-corps: {genin: 5, chunin: 10, jonin: 18}, ")
                .replace("juken_lions: 50", "juken_lions: 50, kaminari_panthere: 80, suiton_dragon: 80, suiton_cataracte: 68, suiton_tsunami: 68"));
        Map<String, Object> config = new Yaml().load(jar.texte("config.yml"));
        for (String section : List.of("energie.cout", "energie.cout-par-grade", "energie.cout-corps-a-corps")) {
            Map<?, ?> prix = (Map<?, ?>) lire(config, section);
            assertTrue(prix.size() >= 3, section);
            prix.forEach((id, v) -> assertTrue(v instanceof Integer n && n >= 500 && n <= 15_000, id + " : " + v));
        }
        for (String id : List.of("tai_monde", "ken_ciel", "ken_hmontagne", "ken_hrempart")) {
            assertEquals(6000, lire(config, "energie.cout." + id), id + " : le moteur la compte à part, absente du fichier reçu elle coûterait 28 points");
        }
    }

    /** Dégâts d'un personnage neuf (300 PV) : force du rang, degats-base, facteur des techniques, puis sa stat. */
    @Test
    void lesDegatsParRangSontALEchelleDeReborn() throws Exception {
        Jar jar = new Jar();
        ecrire(jar, RECU);
        Map<String, Object> config = new Yaml().load(jar.texte("config.yml"));
        double echelle = nombre(config, "degats-base") / 11, style = nombre(config, "degats-techniques-style"), nature = 2.0;   // combat.technique-facteur de ShinobiCore
        double[] attendusNature = {22, 33, 46.2, 63.8, 88}, attendusCorps = {17.3, 27, 38.9, 60.5, 81};
        for (int i = 0; i < 5; i++) {
            String rang = String.valueOf("dcbas".charAt(i));
            assertEquals(attendusNature[i], nombre(config, "degats-techniques.jutsus." + rang) * echelle * nature * 1.10, 0.1, "nature, rang " + rang);
            assertEquals(attendusCorps[i], nombre(config, "degats-techniques.corps-a-corps." + rang) * echelle * style * 1.08, 0.1, "corps à corps, rang " + rang);
        }
    }

    private static double nombre(Map<String, Object> config, String cle) { return ((Number) lire(config, cle)).doubleValue(); }

    @Test
    void lEnduranceNeSeRegleQuUneFois() throws Exception {
        Jar jar = new Jar();
        ecrire(jar, RECU);
        Map<?, ?> endurance = (Map<?, ?>) lire(new Yaml().load(jar.texte("config.yml")), "endurance");
        assertEquals(java.util.Set.of("active", "reprise", "m1", "r", "m1-katana", "r-katana", "m1-lourd", "r-lourd"), endurance.keySet(),
                "la remontée est celle de Reborn : un réglage sans effet n'est pas livré");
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
