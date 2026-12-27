package com.reborn.shinobicore.meteo;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.FichierJson;
import com.reborn.shinobicore.panel.Issue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeteoPanelTest {

    private static final long DEPART = 1_798_286_400_000L;
    private static final String DESERT = """
            {"monde":"world","x":120,"z":-45,"rayon":150,"type":"sable","intensite":80,"dureeMin":30,"nom":"Désert"}""";
    /** Pour « monde » comme pour « globale », qui ne lit pas le nom. */
    private static final String PLUIE = "{\"monde\":\"world\",\"type\":\"pluie\",\"intensite\":55,\"dureeMin\":30}";

    @TempDir
    Path dossier;
    private final List<String> mondes = new ArrayList<>(List.of("world"));
    private long heure = DEPART;
    private Meteos meteos;
    private MeteoPanel panel;
    private Supplier<CompletableFuture<Boolean>> appliquer;

    /** Comme au démarrage du serveur : on relit le fichier, puis on retire ce qui est échu. */
    @BeforeEach
    void demarrer() {
        FichierJson fichier = new FichierJson(dossier.resolve("meteo-zones.json"), Runnable::run, a -> { throw new AssertionError(a); });
        meteos = new Meteos();
        meteos.lire(fichier);
        meteos.expirer(heure);
        meteos.ecrire(fichier);
        appliquer = () -> meteos.ecrire(fichier);
        panel = new MeteoPanel(meteos, () -> mondes, appliquer, () -> heure);
    }

    private Issue ordre(String action, String json) {
        return panel.executer(action, JsonParser.parseString(json).getAsJsonObject(), "Pseudo").toCompletableFuture().join();
    }

    @Test
    void poserPuisRedemarrer() {
        assertEquals(Issue.faite("Zone n°1 « Désert » posée : vent de sable 80 % pendant 30 min, 150 blocs autour de 120, -45 (world)."),
                ordre("poser", DESERT));
        Zone z = meteos.zone(1);
        assertEquals(new Zone(1, "Désert", "world", 120, -45, 150, new Meteo(Meteo.SABLE, 0.8f, DEPART + 1_800_000, true), "Pseudo"), z);
        demarrer();
        assertEquals(List.of(z), meteos.zones());

        mondes.clear();   // le monde n'est pas encore chargé : la zone l'attend, et reste modifiable
        demarrer();
        assertEquals(List.of(z), meteos.zones());
        assertEquals(Issue.Genre.FAITE, ordre("modifier", "{\"id\":1,\"rayon\":60}").genre());
        assertEquals(Issue.refusee("Ce monde n'existe pas sur ce serveur."), ordre("modifier", "{\"id\":1,\"monde\":\"autre\"}"));

        heure += 1_800_000;
        demarrer();
        assertEquals(List.of(), meteos.zones(), "échéance passée pendant l'arrêt");
        mondes.add("world");
        ordre("poser", DESERT);
        assertEquals(2, meteos.zones().getFirst().id(), "un numéro ne resert jamais");
    }

    @Test
    void lesZonesDuJeuNeSontPasGardees() {
        meteos.ajouter(null, "world", 1.5, 2.5, 100, new Meteo(Meteo.PLUIE, 1f, 0), "Léa");
        ordre("poser", DESERT);
        demarrer();
        assertEquals(List.of("Désert"), meteos.zones().stream().map(Zone::nom).toList());
    }

    @Test
    void modifierNeChangeQueCeQuiEstDonne() {
        ordre("poser", DESERT);
        assertEquals(Issue.faite("Zone n°1 « Désert » modifiée : blizzard 75 % (visibilité ~12 blocs) pendant 30 min, "
                + "150 blocs autour de 120, -45 (world)."), ordre("modifier", "{\"id\":1,\"type\":\"blizzard\",\"intensite\":75}"));
        ordre("modifier", "{\"id\":1,\"dureeMin\":null,\"nom\":null,\"x\":7}");
        assertEquals(new Zone(1, null, "world", 7, -45, 150, new Meteo(Meteo.BLIZZARD, 0.75f, 0, true), "Pseudo"), meteos.zone(1));
        assertEquals(Issue.refusee("Cette zone n'existe plus."), ordre("modifier", "{\"id\":9,\"x\":7}"));
    }

    @Test
    void retirer() {
        ordre("poser", DESERT);
        assertEquals(Issue.faite("Zone n°1 « Désert » retirée."), ordre("retirer", "{\"id\":1}"));
        assertEquals(Issue.refusee("Cette zone n'existe plus."), ordre("retirer", "{\"id\":1}"));
        demarrer();
        assertEquals(List.of(), meteos.zones());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "type|\"clair\"", "type|\"neige\"", "type|1", "type|null",
            "rayon|7", "rayon|2001", "rayon|\"150\"", "rayon|10.5", "rayon|null",
            "intensite|0", "intensite|101", "x|30000001", "z|null", "monde|\"\"", "monde|3",
            "dureeMin|0", "dureeMin|10081", "nom|\"§cRouge\"", "nom|4"})
    void unChampMalEcritNeChangeRien(String champ, String valeur) {
        JsonObject d = JsonParser.parseString(DESERT).getAsJsonObject();
        d.add(champ, JsonParser.parseString(valeur));
        assertTrue(assertThrows(Champs.Invalide.class, () -> panel.executer("poser", d, "Pseudo")).getMessage().startsWith(champ + " : "));
        ordre("poser", DESERT);
        Zone avant = meteos.zone(1);
        d.addProperty("id", 1);
        assertThrows(Champs.Invalide.class, () -> panel.executer("modifier", d, "Pseudo"));
        assertEquals(avant, meteos.zone(1));
    }

    @Test
    void lesRefus() {
        assertEquals(Issue.refusee("Ce monde n'existe pas sur ce serveur."), ordre("poser", DESERT.replace("world", "autre")));
        assertEquals(Issue.inconnue("danser"), ordre("danser", "{}"));
        for (int i = 0; i < 64; i++) assertEquals(Issue.Genre.FAITE, ordre("poser", DESERT).genre());
        assertEquals(Issue.refusee("Limite atteinte : 64 zones posées depuis le panel."), ordre("poser", DESERT));
    }

    /** Le serveur trouve « WORLD » ; gardée sous ce nom, la zone ne toucherait personne. */
    @Test
    void leMondeGardeSonVraiNom() {
        ordre("poser", DESERT.replace("world", "WORLD"));
        ordre("poser", DESERT);
        ordre("modifier", "{\"id\":2,\"monde\":\"World\"}");
        ordre("monde", PLUIE.replace("world", "WORLD"));
        assertEquals(List.of("world", "world"), meteos.zones().stream().map(Zone::monde).toList());
        assertEquals(Set.of("world"), meteos.mondes().keySet());
    }

    /* ================================================================ globale et mondes */

    @Test
    void globaleEtMondeReviennentAuDemarrage() {
        Meteo pluie = new Meteo(Meteo.PLUIE, 0.55f, DEPART + 1_800_000, true);
        assertEquals(Issue.faite("Météo globale : pluie 55 % pendant 30 min."), ordre("globale", PLUIE));
        assertEquals(Issue.faite("Météo du monde world : blizzard 75 % (visibilité ~12 blocs)."),
                ordre("monde", "{\"monde\":\"world\",\"type\":\"blizzard\",\"intensite\":75,\"dureeMin\":null}"));
        ordre("poser", DESERT);
        mondes.clear();   // pas encore chargé : sa météo l'attend
        demarrer();
        assertEquals(pluie, meteos.globale());
        assertEquals(Map.of("world", new Meteo(Meteo.BLIZZARD, 0.75f, 0, true)), meteos.mondes());
        assertEquals(1, meteos.zones().size());

        heure += 1_800_000;
        demarrer();
        assertEquals(Meteo.CLAIRE, meteos.globale(), "échéance passée pendant l'arrêt");
        assertEquals(Set.of("world"), meteos.mondes().keySet());
    }

    /** Une météo posée en jeu remplace celle du panel, et n'est pas gardée. */
    @Test
    void laCommandeRemplaceEtNEstPasGardee() {
        ordre("monde", PLUIE);
        meteos.monde("world", new Meteo(Meteo.SABLE, 1f, 0));
        redemarrerApresLaCommande();
        assertEquals(Map.of(), meteos.mondes());

        ordre("monde", PLUIE);
        ordre("globale", PLUIE);
        ordre("monde", PLUIE);
        meteos.tous(new Meteo(Meteo.SABLE, 1f, 0));
        redemarrerApresLaCommande();
        assertEquals(Map.of(), meteos.mondes());
        assertEquals(Meteo.CLAIRE, meteos.globale());
    }

    /** {@code /meteo} finit par la même écriture que les ordres. */
    private void redemarrerApresLaCommande() {
        appliquer.get();
        demarrer();
    }

    @Test
    void globaleFaitCommeMeteoTous() {
        UUID lea = UUID.randomUUID();
        ordre("poser", DESERT);
        meteos.ajouter(null, "world", 0, 0, 100, new Meteo(Meteo.PLUIE, 1f, 0), "Léa");
        meteos.joueur(lea, Meteo.CLAIRE);
        ordre("monde", PLUIE);
        assertEquals(Issue.faite("Météo globale : clair."), ordre("globale", "{\"type\":\"clair\",\"intensite\":0,\"dureeMin\":null}"));
        assertEquals(List.of("Désert"), meteos.zones().stream().map(Zone::nom).toList(), "celles du panel restent");
        assertTrue(meteos.mondes().isEmpty() && meteos.individuelles().isEmpty());
    }

    @Test
    void clairSansDureeRetireLaMeteoDuMonde() {
        ordre("monde", PLUIE);
        assertEquals(Issue.faite("Météo du monde world : clair pendant 10 min."), ordre("monde", "{\"monde\":\"world\",\"type\":\"clair\",\"dureeMin\":10}"));
        demarrer();
        assertEquals(Map.of("world", new Meteo(Meteo.CLAIR, 0f, DEPART + 600_000, true)), meteos.mondes(), "beau temps forcé sous une globale");
        assertEquals(Issue.faite("Météo du monde world retirée."), ordre("monde", "{\"monde\":\"world\",\"type\":\"clair\"}"));
        assertEquals(Map.of(), meteos.mondes());
        assertEquals(Issue.refusee("Ce monde n'existe pas sur ce serveur."), ordre("monde", PLUIE.replace("world", "autre")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"type|\"neige\"", "type|null", "intensite|0", "intensite|101", "intensite|null", "dureeMin|0", "dureeMin|10081", "monde|3"})
    void uneMeteoLargeMalEcrite(String champ, String valeur) {
        JsonObject d = JsonParser.parseString(PLUIE).getAsJsonObject();
        d.add(champ, JsonParser.parseString(valeur));
        for (String action : champ.equals("monde") ? List.of("monde") : List.of("globale", "monde")) {
            assertTrue(assertThrows(Champs.Invalide.class, () -> panel.executer(action, d, "Pseudo")).getMessage().startsWith(champ + " : "));
        }
        assertEquals(Meteo.CLAIRE, meteos.globale());
        assertEquals(Map.of(), meteos.mondes());
    }

    @Test
    void leDetailDesMondes() {
        mondes.add("nether");
        ordre("globale", "{\"type\":\"brume\",\"intensite\":40,\"dureeMin\":null}");
        ordre("monde", PLUIE);
        JsonObject d = panel.detail();
        assertEquals("{\"type\":\"brume\",\"intensite\":40,\"finA\":null}", d.get("globale").toString());
        assertEquals("[{\"nom\":\"world\",\"meteo\":{\"type\":\"pluie\",\"intensite\":55,\"finA\":1798288200000}},"
                + "{\"nom\":\"nether\",\"meteo\":null}]", d.get("mondes").toString());
    }

    /* ================================================================ état, détail, empreinte */

    @Test
    void lEtat() {
        assertEquals("{\"total\":0,\"globale\":{\"type\":\"clair\",\"intensite\":0,\"resteS\":null}}", panel.etat().toString());
        meteos.tous(new Meteo(Meteo.PLUIE, 0.55f, heure + 90_000));
        ordre("poser", DESERT);
        assertEquals("{\"total\":1,\"globale\":{\"type\":\"pluie\",\"intensite\":55,\"resteS\":90}}", panel.etat().toString());
    }

    @Test
    void leDetail() {
        ordre("poser", DESERT);
        meteos.ajouter(null, "world", -10.5, 2.5, 150, new Meteo(Meteo.BLIZZARD, 1f, 0), "Léa");
        JsonObject d = panel.detail();
        assertEquals("{\"zones\":64,\"rayonMin\":8,\"rayonMax\":2000}", d.get("limites").toString());
        assertEquals("[{\"id\":\"pluie\",\"nom\":\"Pluie\",\"visibilite\":false},{\"id\":\"sable\",\"nom\":\"Vent de sable\",\"visibilite\":false},"
                + "{\"id\":\"brume\",\"nom\":\"Brume\",\"visibilite\":false},{\"id\":\"blizzard\",\"nom\":\"Blizzard\",\"visibilite\":true},"
                + "{\"id\":\"tempetesable\",\"nom\":\"Tempête de sable\",\"visibilite\":true}]", d.get("types").toString());
        assertEquals("[{\"id\":1,\"nom\":\"Désert\",\"monde\":\"world\",\"x\":120,\"z\":-45,\"rayon\":150,\"type\":\"sable\",\"intensite\":80,"
                + "\"finA\":1798288200000,\"source\":\"panel\",\"auteur\":\"Pseudo\"},"
                + "{\"id\":2,\"nom\":null,\"monde\":\"world\",\"x\":-11,\"z\":2,\"rayon\":150,\"type\":\"blizzard\",\"intensite\":100,"
                + "\"finA\":null,\"source\":\"jeu\",\"auteur\":\"Léa\"}]", d.get("zones").toString());
    }

    /** 48 Ko au plus, sinon RebornConsole ne l'envoie pas : la commande, elle, n'a pas de limite de zones. */
    @Test
    void leDetailTientDansLePont() {
        mondes.add("m".repeat(32));
        String longue = DESERT.replace("Désert", "é".repeat(32)).replace("world", "m".repeat(32)).replace("120", "-29999999");
        for (int i = 0; i < 64; i++) ordre("poser", longue);
        for (int i = 0; i < 20; i++) {   // autant de mondes, chacun avec sa météo
            mondes.add("m".repeat(30) + (10 + i));
            assertEquals(Issue.Genre.FAITE, ordre("monde", "{\"monde\":\"" + mondes.getLast() + "\",\"type\":\"tempetesable\",\"intensite\":100,\"dureeMin\":9}").genre());
        }
        for (int i = 0; i < 300; i++) {
            meteos.ajouter(null, "m".repeat(32), -29_999_999, -29_999_999, 2000, new Meteo(Meteo.TEMPETE_SABLE, 1f, DEPART), "a".repeat(16));
        }
        assertEquals(128, panel.detail().getAsJsonArray("zones").size());
        assertEquals(364, panel.detail().getAsJsonArray("zones").get(127).getAsJsonObject().get("id").getAsInt(), "les plus récentes");
        int octets = panel.detail().toString().getBytes(StandardCharsets.UTF_8).length;
        assertTrue(octets < 48 * 1024, octets + " octets");
    }

    @Test
    void lEmpreinteSuitLeDetail() {
        Set<String> vues = new HashSet<>(Set.of(panel.empreinte()));
        ordre("poser", DESERT);
        assertTrue(vues.add(panel.empreinte()), "pose");
        ordre("modifier", "{\"id\":1,\"x\":1}");
        assertTrue(vues.add(panel.empreinte()), "modification");
        meteos.expirer(DEPART + 1_800_000);
        assertTrue(vues.add(panel.empreinte()), "échéance");
        assertNull(meteos.zone(1));
        ordre("globale", PLUIE);
        assertTrue(vues.add(panel.empreinte()), "globale");
        ordre("monde", PLUIE);
        assertTrue(vues.add(panel.empreinte()), "monde");
        mondes.add("nether");
        assertTrue(vues.add(panel.empreinte()), "un monde de plus");
        String avant = panel.empreinte();
        heure += 1000;
        demarrer();
        assertNotEquals(avant, panel.empreinte(), "redémarrage");
    }
}
