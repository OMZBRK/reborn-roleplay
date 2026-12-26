package com.reborn.shinobicreatures;

import com.reborn.shinobicreatures.espece.Espece;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les fichiers livrés, lus tels qu'ils partiront dans le jar (après le passage de Maven), par un vrai lecteur YAML. */
class FichiersTest {

    private static final Path SORTIE = Path.of("target/classes");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String nom) throws IOException {
        LoaderOptions o = new LoaderOptions();
        o.setAllowDuplicateKeys(false);
        String texte = Files.readString(SORTIE.resolve(nom), StandardCharsets.UTF_8);
        assertFalse(texte.contains("\t"), nom + " contient une tabulation");
        assertFalse(texte.contains("${"), nom + " garde une variable Maven");
        return (Map<String, Object>) new Yaml(new SafeConstructor(o)).load(texte);
    }

    @Test
    void pluginYml() throws Exception {
        Map<String, Object> y = yaml("plugin.yml");
        assertEquals("ShinobiCreatures", y.get("name"));
        assertEquals("1.0.0-SNAPSHOT", y.get("version"));
        assertEquals("26.3", y.get("api-version"));
        assertEquals(List.of("ShinobiCore"), y.get("depend"));
        assertEquals(List.of("RebornConsole"), y.get("softdepend"));
        assertEquals(List.of("shinobicreatures"), List.copyOf(((Map<?, ?>) y.get("commands")).keySet()));
        assertEquals("op", ((Map<?, ?>) ((Map<?, ?>) y.get("permissions")).get("shinobicreatures.admin")).get("default"));
        assertNotNull(Class.forName((String) y.get("main"), false, getClass().getClassLoader()));
    }

    @Test
    void configYml() throws Exception {
        assertEquals(1, yaml("config.yml").get("version"));
        Reglages r = Faux.reglages();   // échoue au premier avertissement
        assertEquals(48, r.distanceReveil());
        assertEquals(10, r.ticksReflexion());
        assertEquals(3, r.zonesParTick());
        assertEquals(32, r.distanceMin());
        assertEquals(64, r.distanceSansVue());
        assertEquals(12, r.essais());
        assertEquals(600, r.nouvelEssaiTicks());
        assertEquals(30, r.dureeStaffMinutes());
        assertEquals(11, r.sols().size());
        assertEquals(11, r.solsSouterrains().size());
        assertTrue(r.solsSouterrains().contains(Material.STONE));
        // À ciel ouvert, la pierre est un toit ou une route plus souvent qu'un rocher.
        for (Material m : List.of(Material.OAK_PLANKS, Material.STONE, Material.DEEPSLATE)) {
            assertFalse(r.sols().contains(m), m.name());
        }
        // Une section absente donne exactement les listes du fichier livré.
        Reglages origine = Reglages.lire("version: 1", a -> { throw new AssertionError(a); });
        assertEquals(r, origine);
    }

    @Test
    void configAbimeeOuHorsBornes() {
        StringBuilder avis = new StringBuilder();
        assertEquals(48, Reglages.lire("ia: [", avis::append).distanceReveil());
        assertTrue(avis.length() > 0);
        avis.setLength(0);
        Reglages r = Reglages.lire("ia: { distance-reveil: 900 }\nsols: [GRASS_BLOCK, PATATE]\nsols-souterrains: []",
                avis::append);
        assertEquals(96, r.distanceReveil());
        assertEquals(1, r.sols().size());
        assertEquals(0, r.solsSouterrains().size());
        assertTrue(avis.toString().contains("900") && avis.toString().contains("PATATE"), avis.toString());
    }

    @Test
    void sanglier() throws Exception {
        yaml("creatures/sanglier.yml");
        Espece e = Faux.espece("sanglier");
        assertEquals("Sanglier", e.nom());
        assertEquals(40, e.vie());
        assertEquals(8, e.degats());
        assertEquals(1.25, e.taille());
        assertEquals(Espece.Caractere.NEUTRE, e.caractere());
        assertEquals(Espece.Genre.CHARGE, e.special().genre());
        assertEquals(15, e.special().degats());
        assertEquals(160, e.special().rechargeTicks());
        assertEquals(0, e.durees().avertissement());
        assertTrue(e.butin().isEmpty());
        assertTrue(e.sons().avertissement().vide());
    }

    @Test
    void loupBlanc() throws Exception {
        yaml("creatures/loup_blanc.yml");
        Espece e = Faux.espece("loup_blanc");
        assertEquals("Loups blancs", e.pluriel());
        assertEquals(45, e.vie());
        assertEquals(6, e.degats());
        assertEquals(0.30, e.vitesse());
        assertEquals(1.1, e.taille());
        assertEquals(Espece.Caractere.AGRESSIF, e.caractere());
        assertEquals(16, e.combat().detection());
        assertEquals(40, e.combat().rechargeTicks());
        assertEquals(15, e.combat().appelRayon());
        assertEquals(7, e.combat().appelNombre());
        assertEquals(new Espece.Special(Espece.Genre.BOND, 10, 100, 4, 9), e.special());
        assertEquals(48, e.durees().avertissement());
        assertEquals("entity.wolf.growl", e.sons().attaque().son());
        assertTrue(e.butin().isEmpty());
    }

    /** Une copie de ces classes dans notre jar ne serait pas le même type : le service resterait introuvable. */
    @Test
    void lePontResteDansRebornConsole() throws Exception {
        assertFalse(Files.exists(SORTIE.resolve("fr")));
        try (Stream<Path> s = Files.walk(Path.of("src/main/java"))) {
            List<String> citent = s.filter(p -> p.toString().endsWith(".java")).filter(FichiersTest::importeLePont)
                    .map(p -> p.getFileName().toString()).toList();
            assertEquals(List.of("PontCreatures.java"), citent);
        }
    }

    private static boolean importeLePont(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8).contains("import fr.reborn.console");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
