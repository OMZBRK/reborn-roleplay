package com.reborn.shinobicreatures.panel;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.Issue;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.monde.Case;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.MemoireZones;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.monde.Troupe;
import com.reborn.shinobicreatures.regles.GestionRegles;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.SauvegardeRegles;
import org.bukkit.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrdresTest {

    @TempDir
    Path dossier;
    private final Faux.Monde monde = new Faux.Monde("world");
    private final Faux.Joueur joueur = new Faux.Joueur(monde, 100, 100);
    private final Faux.Etats etats = new Faux.Etats();
    private final Registre registre = new Registre();
    private final List<Location> places = new ArrayList<>();
    private long fin;
    private int refusees;
    private GestionRegles gestion;
    private Catalogue catalogue;
    private Ordres ordres;

    @BeforeEach
    void preparer() throws Exception {
        Path especes = Files.createDirectory(dossier.resolve("creatures"));
        for (String id : List.of("sanglier", "loup_blanc")) {
            Files.writeString(especes.resolve(id + ".yml"), Faux.ressource("creatures/" + id + ".yml"));
        }
        Files.writeString(especes.resolve("casse.yml"), "nom: Cassé\nvie: non\n");
        catalogue = Catalogue.lire(especes, a -> {});
        Faux.serveur(List.of(monde), List.of(joueur));
        gestion = new GestionRegles(new SauvegardeRegles(dossier, a -> {}), Runnable::run, Runnable::run, () -> 5L, a -> {});
        Troupe troupe = new Troupe(registre, new MemoireZones(() -> 0.5, 0));
        ordres = new Ordres(gestion, registre, troupe, (e, ou, origine, f, zone, groupe) -> {
            if (refusees > 0) {
                refusees--;
                return null;
            }
            places.add(ou);
            fin = f;
            return naitre(e.id(), ou.getX(), ou.getZ(), origine);
        }, () -> catalogue, Faux::reglages, () -> etats.service, () -> 1_000_000L);
    }

    private Creature naitre(String espece, double x, double z, Origine origine) {
        Creature c = new Creature(new Faux.Corps(monde, x, z).mob, Faux.espece(espece), origine, 0, null, 0);
        registre.ajouter(c, Case.de("world", x, z));
        return c;
    }

    private Issue executer(String action, String json) {
        return ordres.executer(action, JsonParser.parseString(json).getAsJsonObject(), "Pseudo").toCompletableFuture().join();
    }

    private String pres(int nombre) {
        return "{\"espece\":\"loup_blanc\",\"nombre\":" + nombre + ",\"dureeMin\":10,\"lieu\":{\"type\":\"joueur\",\"uuid\":\""
                + joueur.id + "\",\"distance\":12}}";
    }

    private static String la(String espece, String monde, String y) {
        return "{\"espece\":\"" + espece + "\",\"nombre\":1,\"lieu\":{\"type\":\"endroit\",\"monde\":\"" + monde
                + "\",\"x\":120,\"y\":" + y + ",\"z\":-45}}";
    }

    /* ================================================================ apparaitre */

    @Test
    void enRondAutourDuJoueur() {
        assertEquals(Issue.faite("3 loups blancs posés près de Pseudo."), executer("apparaitre", pres(3)));
        assertEquals(3, registre.staff());
        assertEquals(0, registre.auto());
        assertEquals(1_000_000L + 600_000, fin);
        for (Location l : places) {
            double d = Math.hypot(l.getX() - 100, l.getZ() - 100);
            assertTrue(d > 10 && d < 14, "à " + d + " blocs");
            assertEquals(64, l.getY());
        }
        assertEquals(Issue.faite("1 loup blanc posé près de Pseudo."), executer("apparaitre", pres(1)));
    }

    @Test
    void huitPuisHuitPuisUn() {
        assertEquals(Issue.Genre.FAITE, executer("apparaitre", pres(8)).genre());
        assertEquals(Issue.Genre.FAITE, executer("apparaitre", pres(8)).genre());
        assertEquals(Issue.refusee("Limite atteinte : 16 créatures posées par le staff."), executer("apparaitre", pres(1)));
    }

    @Test
    void ceQuiTientEtOnLeDit() {
        refusees = 1;
        assertEquals(Issue.faite("2 loups blancs posés sur 3 : pas assez de place."), executer("apparaitre", pres(3)));
        for (int i = 0; i < 12; i++) naitre("sanglier", i, 0, Origine.STAFF);
        assertEquals(Issue.faite("2 loups blancs posés sur 8 : limite de 16 créatures posées par le staff."),
                executer("apparaitre", pres(8)));
    }

    @Test
    void aUnEndroit() {
        assertEquals(Issue.faite("1 sanglier posé à l'endroit choisi."), executer("apparaitre", la("sanglier", "world", "70")));
        assertEquals(120.5, places.getFirst().getX());
        assertEquals(64, places.getFirst().getY());
        assertEquals(-44.5, places.getFirst().getZ());
        assertEquals(1_000_000L + 30 * 60_000, fin);   // durée absente : celle de config.yml
        assertEquals(Issue.Genre.FAITE, executer("apparaitre", la("sanglier", "world", "null")).genre());
    }

    @Test
    void refusMotPourMot() {
        String indisponible = "Cette créature n'est pas disponible sur ce serveur.";
        assertEquals(Issue.refusee(indisponible), executer("apparaitre", la("dragon", "world", "64")));
        assertEquals(Issue.refusee(indisponible), executer("apparaitre", la("casse", "world", "64")));
        assertEquals(Issue.refusee("Ce monde n'existe pas sur ce serveur."), executer("apparaitre", la("sanglier", "x", "64")));
        assertEquals(Issue.refusee("Pas de place libre à cet endroit."), executer("apparaitre", la("sanglier", "world", "200")));
        monde.charge = false;
        assertEquals(Issue.refusee("Personne n'est près de cet endroit : le terrain n'est pas chargé."),
                executer("apparaitre", la("sanglier", "world", "64")));
        monde.charge = true;
        etats.cadre = Cadre.HORS_JEU;
        assertEquals(Issue.refusee("Ce joueur n'est pas en jeu pour l'instant."), executer("apparaitre", pres(1)));
        joueur.enLigne = false;
        assertEquals(Issue.refusee("Ce joueur n'est plus en ligne."), executer("apparaitre", pres(1)));
        assertEquals(0, registre.staff());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "apparaitre | {}",
            "apparaitre | {\"espece\":\"sanglier\",\"nombre\":9,\"lieu\":{\"type\":\"endroit\",\"monde\":\"world\",\"x\":0,\"y\":64,\"z\":0}}",
            "apparaitre | {\"espece\":\"sanglier\",\"nombre\":1,\"dureeMin\":121,\"lieu\":{\"type\":\"endroit\",\"monde\":\"world\",\"x\":0,\"y\":64,\"z\":0}}",
            "apparaitre | {\"espece\":\"sanglier\",\"nombre\":1,\"lieu\":{\"type\":\"lune\"}}",
            "apparaitre | {\"espece\":\"sanglier\",\"nombre\":1,\"lieu\":{\"type\":\"joueur\",\"uuid\":\"zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz\"}}",
            "apparaitre | {\"espece\":\"sanglier\",\"nombre\":1,\"lieu\":{\"type\":\"joueur\",\"uuid\":\"7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e\",\"distance\":33}}",
            "retirer    | {\"origine\":\"toutes\"}",
            "retirer    | {\"espece\":null,\"origine\":\"tout\"}",
            "pause      | {\"pause\":\"oui\"}",
            "plafonds   | {\"joueur\":6,\"serveur\":60}",
            "plafonds   | {\"versionBase\":1,\"joueur\":16,\"serveur\":60}",
            "mondes     | {\"versionBase\":1,\"mondes\":[]}",
            "regles     | {\"versionBase\":1}",
    })
    void malEcrit(String action, String json) {
        Issue i = executer(action, json);
        assertEquals(Issue.Genre.MAL_ECRITE, i.genre(), i.detail());
        assertTrue(i.detail().contains(" : "), i.detail());
        assertEquals(Regles.origine(), gestion.regles());
    }

    @Test
    void ordreInconnu() {
        assertEquals(Issue.inconnue("exploser"), executer("exploser", "{}"));
    }

    /* ================================================================ retirer */

    @Test
    void retirerParEspeceEtParOrigine() {
        for (int i = 0; i < 3; i++) naitre("sanglier", i, 0, Origine.AUTO);
        for (int i = 0; i < 2; i++) naitre("loup_blanc", i, 0, Origine.AUTO);
        naitre("loup_blanc", 0, 0, Origine.STAFF);
        assertEquals(Issue.faite("1 créature retirée."), executer("retirer", "{\"espece\":\"loup_blanc\",\"origine\":\"staff\"}"));
        assertEquals(Issue.faite("3 créatures retirées."), executer("retirer", "{\"espece\":\"sanglier\",\"origine\":\"toutes\"}"));
        assertEquals(Issue.faite("2 créatures retirées."), executer("retirer", "{\"espece\":null,\"origine\":\"auto\"}"));
        assertEquals(Issue.faite("Aucune créature à retirer."), executer("retirer", "{\"espece\":null,\"origine\":\"toutes\"}"));
        assertTrue(registre.toutes().isEmpty());
    }

    /* ================================================================ réglages */

    @Test
    void plafondsMondesReglesEtPause() {
        for (int i = 0; i < 10; i++) naitre("sanglier", i, 0, Origine.AUTO);
        assertEquals(Issue.faite("Plafonds enregistrés : 4 par joueur, 5 sur le serveur."),
                executer("plafonds", "{\"versionBase\":1,\"joueur\":4,\"serveur\":5}"));
        assertEquals(10, registre.auto());   // baisser un plafond ne retire rien
        assertEquals(Issue.faite("Mondes et zones enregistrés."), executer("mondes",
                "{\"versionBase\":2,\"mondes\":[\"world\"],\"zonesInterdites\":[{\"nom\":\"Village\",\"monde\":\"world\",\"x1\":0,\"z1\":0,\"x2\":9,\"z2\":9}]}"));
        assertEquals(Issue.faite("Réglages enregistrés (version 4)."), executer("regles",
                "{\"versionBase\":3,\"groupes\":[{\"id\":\"plaines\",\"apparitions\":[{\"espece\":\"sanglier\",\"quantite\":3,\"habitat\":\"surface\",\"groupeMin\":1,\"groupeMax\":3,\"repeuplementMin\":10}]}]}"));
        assertEquals(Issue.faite("Apparitions relancées."), executer("pause", "{\"pause\":false}"));
        Regles r = gestion.regles();
        assertEquals(4, r.version());
        assertEquals(Set.of(GroupeBiomes.PLAINES), r.groupes().keySet());
        assertTrue(r.interdit("world", 5, 5));
        assertEquals(Issue.refusee("Quelqu'un a changé les réglages entre-temps. Recharge la page."),
                executer("plafonds", "{\"versionBase\":3,\"joueur\":4,\"serveur\":5}"));
    }

    @Test
    void mondeOuEspeceInconnus() {
        assertEquals(Issue.refusee(Ordres.MONDE_INCONNU),
                executer("mondes", "{\"versionBase\":1,\"mondes\":[\"lune\"],\"zonesInterdites\":[]}"));
        assertEquals(Issue.refusee(Ordres.INDISPONIBLE), executer("regles",
                "{\"versionBase\":1,\"groupes\":[{\"id\":\"plaines\",\"apparitions\":[{\"espece\":\"dragon\",\"quantite\":3,\"habitat\":\"surface\",\"groupeMin\":1,\"groupeMax\":3,\"repeuplementMin\":10}]}]}"));
        assertEquals(1, gestion.regles().version());
    }

    /* ================================================================ ce que voit le panel */

    @Test
    void etatEtDetailDuContrat() {
        naitre("sanglier", 100, 100, Origine.AUTO);
        naitre("loup_blanc", 130, 100, Origine.STAFF);
        EtatPanel p = new EtatPanel(gestion, registre, () -> catalogue, () -> 3, 1_798_286_400_000L);
        JsonObject e = p.etat();
        assertEquals(Set.of("pause", "versionRegles", "presentes", "especes", "joueurs", "alerte"), e.keySet());
        assertEquals("{\"auto\":1,\"staff\":1}", e.get("presentes").toString());
        assertEquals("[{\"id\":\"casse\",\"auto\":0,\"staff\":0},{\"id\":\"loup_blanc\",\"auto\":0,\"staff\":1},"
                + "{\"id\":\"sanglier\",\"auto\":1,\"staff\":0}]", e.get("especes").toString());
        assertEquals("[{\"uuid\":\"" + joueur.id + "\",\"pseudo\":\"Pseudo\",\"monde\":\"world\",\"autour\":2}]",
                e.get("joueurs").toString());
        assertTrue(e.get("alerte").isJsonNull());
        assertEquals("1-3-my4daio0", p.empreinte());
        // Un fichier d'espèce changé serveur éteint laisse les deux numéros pareils : le panel doit relire quand même.
        assertNotEquals(p.empreinte(), new EtatPanel(gestion, registre, () -> catalogue, () -> 3, 1_798_286_460_000L)
                .empreinte());
        assertTrue(new EtatPanel(gestion, registre, () -> catalogue, () -> Integer.MAX_VALUE, Long.MAX_VALUE).empreinte()
                .length() <= 64);

        JsonObject d = p.detail();
        assertEquals(Set.of("regles", "catalogue", "limites"), d.keySet());
        assertEquals(Set.of("version", "modifieA", "modifiePar", "plafonds", "mondes", "zonesInterdites", "groupes"),
                d.getAsJsonObject("regles").keySet());
        JsonObject cat = d.getAsJsonObject("catalogue");
        assertEquals(15, cat.getAsJsonArray("groupes").size());
        assertEquals("[\"world\"]", cat.get("mondes").toString());
        JsonObject casse = cat.getAsJsonArray("especes").get(0).getAsJsonObject();
        assertEquals("Cassé", casse.get("nom").getAsString());
        assertTrue(casse.get("probleme").getAsString().contains("vie"));
        assertTrue(cat.getAsJsonArray("especes").get(2).getAsJsonObject().get("probleme").isJsonNull());
        assertEquals("{\"parOrdre\":8,\"staff\":16}", d.get("limites").toString());
    }

    @Test
    void unServeurPleinTientDansSeizeKo() {
        List<Faux.Joueur> tous = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            Faux.Joueur j = new Faux.Joueur(monde, i, 0);
            j.nom = "PseudoTresLong" + i;
            tous.add(j);
        }
        EtatPanel p = new EtatPanel(gestion, registre, () -> catalogue, () -> 1, 0);
        JsonObject e = p.etat(tous.stream().map(j -> j.player).toList());
        assertTrue(e.toString().getBytes(StandardCharsets.UTF_8).length < 16 * 1024);
        assertTrue(e.getAsJsonArray("joueurs").size() > 90);
    }
}
