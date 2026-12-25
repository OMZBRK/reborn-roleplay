package com.reborn.shinobicore.emplacement;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Places;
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

    private static final Places HUIT = new Places(8, Map.of());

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
    void livre_eteint_huitEmplacementsLibres_sansDelai_quinzeRangsRegles() throws Exception {
        List<String> alertes = new ArrayList<>();
        Reglages r = fusion("", alertes);
        assertFalse(r.actif());
        assertEquals(HUIT, r.places());
        assertEquals(0, r.delaiMs());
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
    }

    /** Ce que contient le fichier d'un serveur où l'on a seulement fait {@code /emplacements systeme on}. */
    @Test
    void serveurDejaAllume_passeSeulAuxNouvellesValeurs() throws Exception {
        List<String> alertes = new ArrayList<>();
        Reglages r = fusion("actif: true\n", alertes);
        assertTrue(r.actif());
        assertEquals(HUIT, r.places());
        assertEquals(0, r.delaiMs());
        assertEquals(1, r.jetonsDepart());
        assertEquals(List.of(), alertes);
    }

    @Test
    void emplacements_unNombreOuTantParRang() throws Exception {
        List<String> alertes = new ArrayList<>();
        assertEquals(new Places(5, Map.of()), fusion("emplacements: 5\n", alertes).places());
        assertEquals(new Places(0, Map.of(Rang.D, 2, Rang.C, 2, Rang.B, 2, Rang.A, 1, Rang.S, 1)),
                fusion("emplacements:\n  D: 2\n  C: 2\n  B: 2\n  A: 1\n  S: 1\n", alertes).places());
        assertEquals(List.of(), alertes);
        // un rang absent n'a aucun emplacement : rien ne vient du jar, et la console le dit
        Places p = fusion("emplacements: {D: 1, s: 2}\n", alertes).places();
        assertEquals(new Places(0, Map.of(Rang.D, 1, Rang.S, 2)), p);
        assertEquals(List.of("D", "S", "S"), EmplacementsRegles.lignes(p.cases(List.of())));
        assertEquals(List.of("emplacements : rien d'écrit pour C, B, A, donc aucun emplacement de ce rang."), alertes);
    }

    /** Répartition et délai reviennent par réglage ; effacés du fichier, les valeurs livrées reprennent. */
    @Test
    void repartitionEtDelai_reglesPuisEffaces() throws Exception {
        Path y = tmp.resolve("techniques.yml");
        Files.writeString(y, "actif: true\nemplacements: {D: 4, S: 4}\nchangement: {delai-jours: 7}\n");
        ReglagesTechniques f = fichier();
        assertFalse(f.reglages().places().libre());
        assertEquals(7 * 86_400_000L, f.reglages().delaiMs());
        assertTrue(f.ecrire("rangs.katon_soleil", "A"));
        assertEquals(Map.of(Rang.D, 4, Rang.S, 4), f.reglages().places().nombre(), "une commande ne touche pas au reste");
        assertTrue(f.ecrire("emplacements", null));
        assertTrue(f.ecrire("changement", null));
        assertEquals(HUIT, fichier().reglages().places());
        assertEquals(0, fichier().reglages().delaiMs());
    }

    @Test
    void valeursAbsurdes_signalees_valeursLivrees() throws Exception {
        for (String s : List.of("emplacements: 0", "emplacements: 9", "emplacements: -1", "emplacements: 2.5", "emplacements: .nan",
                "emplacements: huit", "emplacements: true", "emplacements: [8]", "emplacements: 4294967304", "emplacements: {}",
                "emplacements: {D: 9}", "emplacements: {D: 3, C: 2, B: 2, A: 1, S: 1}", "emplacements: {D: -1, C: 4}",
                "emplacements: {D: 0, C: 0, B: 0, A: 0, S: 0}", "emplacements: {D: beaucoup, C: 2}", "emplacements: {D: 1.5}",
                "emplacements: {D: 2, E: 2}", "changement: {delai-jours: -1}", "changement: {delai-jours: .nan}",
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

    /* ---------------------------------------------------------------- ce que lit le staff */

    @Test
    void staff_lesMotsSuiventLesReglages() throws Exception {
        List<String> alertes = new ArrayList<>();
        assertEquals("8 emplacement(s) de tout rang, sans délai", EmplacementsCommand.reglage(fusion("", alertes)));
        assertEquals("emplacements par rang : 2 D, 1 S, 7 jours entre deux changements", EmplacementsCommand.reglage(
                fusion("emplacements: {S: 1, D: 2, C: 0}\nchangement: {delai-jours: 7}\n", alertes)));

        Case posee = new Case(Rang.C, "katon_boule"), vide = HUIT.cases(List.of()).getFirst();
        assertEquals("1 katon_boule rang S", brut(EmplacementsCommand.ligne(true, 0, posee, Rang.S, false, false)), "son rang d'aujourd'hui");
        assertEquals("3 vide", brut(EmplacementsCommand.ligne(true, 2, vide, null, false, false)));
        assertEquals("1 katon_boule (oubliée ou retirée)", brut(EmplacementsCommand.ligne(true, 0, posee, null, true, false)));
        assertEquals("1 katon_boule rang C (pas débloquée dans son arbre, F9)",
                brut(EmplacementsCommand.ligne(true, 0, posee, Rang.C, false, true)));
        assertEquals("1 rang C · katon_boule (oubliée, retirée ou d'un autre rang)",
                brut(EmplacementsCommand.ligne(false, 0, posee, Rang.S, true, false)));
        assertEquals("2 rang C · vide", brut(EmplacementsCommand.ligne(false, 1, new Case(Rang.C, null), null, false, false)));
    }

    private static String brut(String s) { return s.replaceAll("§.", ""); }

    /* ---------------------------------------------------------------- canal */

    private static String barre(Places places, List<String> lignes) {
        Map<String, TechniqueCombat> l = Map.of(
                "katon_boule", new TechniqueCombat("katon_boule", "Katon : Boule de feu suprême", "katon", null, 1, 0, ""),
                "katon_souffle", new TechniqueCombat("katon_souffle", "Katon : Souffle de feu", "katon", null, 0, 0, ""));
        JsonObject o = EmplacementsCanal.base("barre");
        o.addProperty("actif", true);
        // la boule de feu est passée du rang C au rang B depuis qu'elle a été posée ; le souffle a été oublié
        EmplacementsCanal.cases(o, new Etat(places.libre(), places.cases(lignes), 1, 0), l, t -> t.id().equals("katon_boule") ? Rang.B : Rang.D,
                k -> !k.vide() && !k.id().equals("katon_boule"));
        return o.toString();
    }

    @Test
    void canal_emplacementsLibres_leRangEstCeluiDeLaTechnique() {
        assertEquals("{\"v\":1,\"t\":\"barre\",\"actif\":true,\"libre\":true,\"cases\":["
                + "{\"r\":\"B\",\"id\":\"katon_boule\",\"nom\":\"Katon : Boule de feu suprême\"},"
                + "{},"
                + "{\"r\":\"D\",\"id\":\"katon_souffle\",\"nom\":\"Katon : Souffle de feu\",\"perdu\":true},"
                + "{\"id\":\"katon_retiree\",\"nom\":\"Katon retiree\",\"perdu\":true}]}",
                barre(new Places(4, Map.of()), List.of("C:katon_boule", "D", "D:katon_souffle", "S:katon_retiree")));
    }

    @Test
    void canal_repartition_commeAvant_sansLibre() {
        assertEquals("{\"v\":1,\"t\":\"barre\",\"actif\":true,\"cases\":["
                + "{\"r\":\"C\",\"id\":\"katon_boule\",\"nom\":\"Katon : Boule de feu suprême\"},{\"r\":\"D\"}]}",
                barre(new Places(0, Map.of(Rang.D, 1, Rang.C, 1)), List.of("C:katon_boule", "VIDE")));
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
