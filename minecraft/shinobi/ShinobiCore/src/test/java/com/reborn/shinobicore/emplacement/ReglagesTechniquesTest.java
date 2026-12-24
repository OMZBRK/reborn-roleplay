package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Reglages;
import com.reborn.shinobicore.technique.Ability;
import com.reborn.shinobicore.technique.ExecutionType;
import com.reborn.shinobicore.technique.JutsuRank;
import com.reborn.shinobicore.technique.Mudra;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code techniques.yml} : les valeurs livrées, le fichier du serveur par-dessus. */
class ReglagesTechniquesTest {

    @TempDir Path tmp;

    private static String livre() throws IOException {
        try (InputStream in = ReglagesTechniquesTest.class.getResourceAsStream("/techniques.yml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private ReglagesTechniques fichier() throws IOException {
        Logger muet = Logger.getAnonymousLogger();
        muet.setLevel(Level.OFF);
        ReglagesTechniques f = new ReglagesTechniques(tmp.toFile(), livre(), muet);
        f.relire();
        return f;
    }

    private static Reglages fusion(String serveur, List<String> alertes) throws Exception {
        YamlConfiguration l = new YamlConfiguration(), s = new YamlConfiguration();
        l.loadFromString(livre());
        s.loadFromString(serveur);
        return ReglagesTechniques.fusionner(l, s, alertes::add);
    }

    @Test
    void livre_eteint_huitEmplacements_quinzeRangsRegles() throws Exception {
        List<String> alertes = new ArrayList<>();
        Reglages r = fusion("", alertes);
        assertFalse(r.actif());
        assertEquals(Map.of(Rang.D, 2, Rang.C, 2, Rang.B, 2, Rang.A, 1, Rang.S, 1), r.nombre());
        assertEquals(7 * 86_400_000L, r.delaiMs());
        assertEquals(1, r.jetonsDepart());
        assertEquals(15, r.rangs().size());
        for (Rang x : List.of(Rang.B, Rang.A, Rang.S)) {
            assertEquals(5, Collections.frequency(r.rangs().values(), x));
            for (String nature : List.of("katon", "raiton", "futon", "suiton", "doton")) {
                assertEquals(1, r.rangs().entrySet().stream().filter(e -> e.getKey().startsWith(nature + "_") && e.getValue() == x).count());
            }
        }
        assertEquals(List.of(), alertes);
    }

    @Test
    void serveur_cleParCle_leResteVientDuJar() throws Exception {
        List<String> alertes = new ArrayList<>();
        Reglages r = fusion("actif: true\nchangement:\n  delai-jours: 0.5\nrangs:\n  katon_soleil: A\n  poing_phenix: s\n", alertes);
        assertTrue(r.actif());
        assertEquals(12 * 3_600_000L, r.delaiMs());
        assertEquals(1, r.jetonsDepart());
        assertEquals(Rang.A, r.rangs().get("katon_soleil"));
        assertEquals(Rang.S, r.rangs().get("poing_phenix"));
        assertEquals(Rang.S, r.rangs().get("doton_meteore"));
        assertEquals(List.of(), alertes);
        // six emplacements : permis
        assertEquals(1, fusion("emplacements: {D: 1, S: 0}\n", alertes).nombre().get(Rang.D));
        assertEquals(List.of(), alertes);
    }

    @Test
    void valeursAbsurdes_signalees_valeursLivrees() throws Exception {
        for (String s : List.of("emplacements: {D: 3}", "emplacements: {D: -1}", "emplacements: {D: 0, C: 0, B: 0, A: 0, S: 0}",
                "emplacements: {D: beaucoup}", "changement: {delai-jours: -1}", "changement: {delai-jours: .nan}",
                "changement: {jetons-depart: -3}", "changement: {jetons-depart: 100000}", "rangs: {katon_soleil: Z}")) {
            List<String> alertes = new ArrayList<>();
            assertEquals(fusion("", alertes), fusion(s, alertes), s);
            assertEquals(1, alertes.size(), s);
        }
    }

    @Test
    void ecrire_neGardeQueCeQueLeStaffChange() throws Exception {
        ReglagesTechniques f = fichier();
        assertTrue(f.ecrire("actif", true));
        assertTrue(f.ecrire("rangs.katon_soleil", "A"));
        assertTrue(f.reglages().actif());
        assertEquals(Rang.A, f.reglages().rangs().get("katon_soleil"));
        YamlConfiguration y = YamlConfiguration.loadConfiguration(tmp.resolve("techniques.yml").toFile());
        assertEquals(List.of("actif", "rangs"), List.copyOf(y.getKeys(false)));
        // auto : la clé disparaît, la valeur livrée revient
        assertTrue(f.ecrire("rangs.katon_soleil", null));
        assertEquals(Rang.S, f.reglages().rangs().get("katon_soleil"));
        assertTrue(fichier().reglages().actif(), "relu au démarrage suivant");
    }

    @Test
    void ecrire_gardeUneRetoucheALaMainFaiteEntreTemps() throws Exception {
        ReglagesTechniques f = fichier();
        Files.writeString(tmp.resolve("techniques.yml"), "changement:\n  delai-jours: 2\n");
        assertTrue(f.ecrire("actif", true));
        assertEquals(2 * 86_400_000L, fichier().reglages().delaiMs());
    }

    @Test
    void fichierIllisible_jamaisEcrase() throws Exception {
        Path y = tmp.resolve("techniques.yml");
        Files.writeString(y, "actif: true\n");
        ReglagesTechniques f = fichier();
        Files.writeString(y, "actif: [true\n");
        assertFalse(f.relire());
        assertTrue(f.reglages().actif(), "les réglages d'avant restent");
        assertFalse(f.ecrire("actif", false));
        assertEquals("actif: [true\n", Files.readString(y));
    }

    /* ---------------------------------------------------------------- fiche d'apprentissage, messages du mod */

    @Test
    void ficheDApprentissage_jamaisLancableParLAncienSysteme() {
        Ability a = EmplacementsService.fiche(new TechniqueCombat("katon_soleil", "Katon : Astre ardent", "katon", null, 2, 0, "Un soleil."), Rang.S);
        assertEquals("ninjutsu/katon", a.category());
        assertEquals(JutsuRank.HIDEN, a.rank());
        assertEquals(ExecutionType.PHYSICAL, a.execution());
        assertFalse(a.isCastable());
        assertEquals(Mudra.suiteStable("katon_soleil", 6), a.mudras());
        assertEquals("Katon boule", EmplacementsService.nom("katon_boule"));
    }

    /** Le parchemin montre la suite de la fiche ; une description qui en annonce une autre ferait rater la séance. */
    @Test
    void ficheDApprentissage_neCiteAucunSigneAbsentDeSaSuite() {
        String tous = String.join(", ", Arrays.stream(Mudra.values()).map(Mudra::display).toList());
        for (Rang r : Rang.values()) {
            Ability a = EmplacementsService.fiche(new TechniqueCombat("suiton_essai", "Essai", "suiton", null, 0, 0,
                    "Douze signes des mains (" + tous + ", Bœuf, Lapin), puis une vague part."), r);
            assertEquals("Une vague part.", a.description());
            assertFalse(a.mudras().isEmpty());
        }
    }

    @Test
    void demande_messagesValides() {
        assertEquals(new Demande("ouvrir", -1, -1, null, false), Demande.lire("{\"v\":1,\"a\":\"ouvrir\",\"futur\":[1]}"));
        assertEquals(new Demande("poser", 2, -1, "katon_boule", false), Demande.lire("{\"v\":1,\"a\":\"poser\",\"c\":2,\"id\":\"katon_boule\",\"jeton\":false}"));
        assertTrue(Demande.lire("{\"v\":1,\"a\":\"poser\",\"c\":2,\"id\":\"x\",\"jeton\":true}").jeton());
        assertFalse(Demande.lire("{\"v\":1,\"a\":\"poser\",\"c\":2,\"id\":\"x\"}").jeton());
        assertEquals(new Demande("echanger", 0, 4, null, false), Demande.lire("{\"v\":1,\"a\":\"echanger\",\"c\":0,\"d\":4}"));
        // case hors des touches : lue, puis refusée par les règles avec une phrase
        assertEquals(-1, Demande.lire("{\"v\":1,\"a\":\"echanger\",\"c\":8,\"d\":1.5}").c());
        assertEquals(-1, Demande.lire("{\"v\":1,\"a\":\"echanger\",\"c\":1e300,\"d\":1.5}").d());
    }

    @Test
    void demande_messagesMalformes_ignores() {
        for (String s : List.of("", "null", "[]", "3", "{", "{}", "{\"a\":\"ouvrir\"}", "{\"v\":2,\"a\":\"ouvrir\"}", "{\"v\":\"x\",\"a\":\"ouvrir\"}",
                "{\"v\":1}", "{\"v\":1,\"a\":null}", "{\"v\":1,\"a\":{}}", "{\"v\":1,\"a\":\"voler\"}", "{\"v\":1,\"a\":\"poser\"}",
                "{\"v\":1,\"a\":\"poser\",\"c\":1}", "{\"v\":1,\"a\":\"poser\",\"c\":1,\"id\":null}", "{\"v\":1,\"a\":\"poser\",\"c\":\"un\",\"id\":\"x\"}",
                "{\"v\":1,\"a\":\"poser\",\"c\":1,\"id\":\"x\",\"jeton\":null}", "{\"v\":1,\"a\":\"echanger\",\"c\":1}", "[".repeat(500))) {
            assertNull(Demande.lire(s), s);
        }
    }
}
