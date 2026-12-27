package com.reborn.shinobicore.lumieres;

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
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LumieresTest {

    private static final long HEURE = 1_798_286_400_000L;
    private static final UUID LEA = UUID.randomUUID();

    /** Une plaine à la hauteur 63, avec ce qu'on y ajoute : « bloc », « eau », ou le niveau d'une lumière. */
    private static final class Monde implements Blocs {
        final Map<Endroit, String> contenu = new HashMap<>();
        final Set<String> mondes = new HashSet<>(List.of("world"));
        /** Terrain jamais généré, à partir de cette abscisse. */
        int bout = 1_000_000;
        /** Terrains demandés et pas encore venus ; null = ils viennent tout de suite. */
        Deque<Runnable> attente;
        int deFront;

        @Override public String monde(String nom) { return mondes.stream().filter(nom::equalsIgnoreCase).findFirst().orElse(null); }
        @Override public CompletionStage<Boolean> charger(String monde, int x, int z) {
            CompletableFuture<Boolean> f = new CompletableFuture<>();
            Runnable venir = () -> f.complete(monde(monde) != null && x < bout);
            if (attente == null) venir.run();
            else {
                attente.add(venir);
                deFront = Math.max(deFront, attente.size());
            }
            return f;
        }
        @Override public Integer sol(String monde, int x, int z) { return x == 666 ? null : 63; }
        @Override public boolean dansLeMonde(Endroit e) { return e.y() >= -64 && e.y() < 320; }
        @Override public Genre lire(Endroit e) {
            return switch (contenu.getOrDefault(e, e.y() <= 63 ? "bloc" : "air")) {
                case "air" -> Genre.AIR;
                case "eau" -> Genre.LIQUIDE;
                case "bloc" -> Genre.BLOC;
                default -> Genre.LUMIERE;
            };
        }
        @Override public void poser(Endroit e, int niveau) { contenu.put(e, "" + niveau); }
        @Override public void enlever(Endroit e) {
            assertEquals(Genre.LUMIERE, lire(e), "on n'enlève que notre bloc");
            contenu.remove(e);
        }
    }

    @TempDir
    Path dossier;
    private final Monde monde = new Monde();
    private final Map<UUID, Endroit> tetes = new HashMap<>(Map.of(LEA, new Endroit("world", 5, 65, 5)));
    private Lumieres lumieres;
    private LumieresPanel panel;

    @BeforeEach
    void demarrer() { demarrer("lumieres.json"); }

    private void demarrer(String fichier) {
        lumieres = new Lumieres(monde, new FichierJson(dossier.resolve(fichier), Runnable::run, a -> {}), Runnable::run, () -> HEURE);
        panel = new LumieresPanel(lumieres, tetes::get, HEURE);
    }

    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    private CompletableFuture<Issue> envoyer(String action, String json) {
        return panel.executer(action, json(json), "Pseudo").toCompletableFuture();
    }

    private Issue ordre(String action, String json) { return envoyer(action, json).join(); }

    private static String ici(int x, String reste) {
        return "{\"lieu\":{\"type\":\"endroit\",\"monde\":\"world\",\"x\":" + x + ",\"z\":-45" + reste + "},\"niveau\":12,\"nom\":null}";
    }

    private static Endroit en(int x, int y) { return new Endroit("world", x, y, -45); }

    private static void faite(Issue i) { assertEquals(Issue.Genre.FAITE, i.genre(), i.detail()); }

    /* ================================================================ poser */

    @Test
    void poser() {
        assertEquals(Issue.faite("Lumière n°1 posée en 120, 66, -45 (world), niveau 12."), ordre("poser", ici(120, "")));
        assertEquals("12", monde.contenu.get(en(120, 66)), "trois blocs au-dessus du sol par défaut");
        faite(ordre("poser", ici(121, ",\"y\":null,\"hauteur\":32")));
        assertEquals("12", monde.contenu.get(en(121, 95)));
        faite(ordre("poser", ici(122, ",\"y\":200,\"hauteur\":5")));
        assertEquals("12", monde.contenu.get(en(122, 200)), "la hauteur exacte l'emporte");
        assertEquals(Issue.faite("Lumière n°4 « Porte d'Été » posée en 5, 65, 5 (world), niveau 3."),
                ordre("poser", "{\"lieu\":{\"type\":\"joueur\",\"uuid\":\"" + LEA + "\"},\"niveau\":3,\"nom\":\"Porte d’Été\"}"));
        assertEquals("{\"total\":4,\"allumees\":4}", panel.etat().toString());
    }

    @Test
    void jamaisDansUnBlocNiDansLEau() {
        monde.contenu.put(en(1, 66), "eau");
        monde.contenu.put(en(2, 66), "bloc");
        monde.contenu.put(en(3, 66), "9");   // posée à la main par un bâtisseur
        Map<Endroit, String> avant = Map.copyOf(monde.contenu);
        assertEquals(Issue.refusee("Cet endroit est dans l'eau ou la lave."), ordre("poser", ici(1, "")));
        assertEquals(Issue.refusee("Il y a un bloc à cet endroit."), ordre("poser", ici(2, "")));
        assertEquals(Issue.refusee("Il y a un bloc à cet endroit."), ordre("poser", ici(4, ",\"y\":63")));
        assertEquals(Issue.refusee("Il y a déjà une lumière à cet endroit."), ordre("poser", ici(3, "")));
        assertEquals(avant, monde.contenu);
        assertEquals(0, lumieres.toutes().size());
    }

    @Test
    void lesAutresRefus() {
        monde.bout = 1000;
        assertEquals(Issue.refusee("Personne n'est jamais allé à cet endroit : le terrain n'existe pas encore."), ordre("poser", ici(1000, "")));
        assertEquals(Issue.refusee("Il n'y a pas de sol à cet endroit."), ordre("poser", ici(666, "")));
        assertEquals(Issue.refusee("Cette hauteur sort du monde."), ordre("poser", ici(1, ",\"y\":320")));
        assertEquals(Issue.refusee("Ce monde n'existe pas sur ce serveur."), ordre("poser", ici(1, "").replace("world", "autre")));
        assertEquals(Issue.refusee("Ce joueur n'est plus en ligne."),
                ordre("poser", "{\"lieu\":{\"type\":\"joueur\",\"uuid\":\"" + UUID.randomUUID() + "\"},\"niveau\":3}"));
        assertEquals(Issue.inconnue("danser"), ordre("danser", "{}"));
        for (int i = 0; i < 200; i++) faite(ordre("poser", ici(i, "")));
        assertEquals(Issue.refusee("Limite atteinte : 200 lumières."), ordre("poser", ici(300, "")));
    }

    /** Deux ordres pour le même endroit pendant que son terrain se charge. */
    @Test
    void deuxPosesEnMemeTemps() {
        monde.attente = new ArrayDeque<>();
        CompletableFuture<Issue> une = envoyer("poser", ici(1, "")), deux = envoyer("poser", ici(1, ""));
        monde.attente.forEach(Runnable::run);
        faite(une.join());
        assertEquals(Issue.refusee("Il y a déjà une lumière à cet endroit."), deux.join());
    }

    @Test
    void sansFichierPasDeBlocInvisibleOublie() throws IOException {
        Files.writeString(dossier.resolve("bouchon"), "");
        demarrer("bouchon/lumieres.json");
        assertEquals(Issue.erreur("Lumière non posée : le fichier n'a pas pu être écrit."), ordre("poser", ici(1, "")));
        assertEquals(Map.of(), monde.contenu);
        assertEquals(0, lumieres.toutes().size());
    }

    /* ================================================================ lecture des ordres */

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"niveau\":12}", "{\"lieu\":3,\"niveau\":12}", "{\"lieu\":{\"type\":\"lune\"},\"niveau\":12}",
            "{\"lieu\":{\"type\":\"joueur\",\"uuid\":\"moi\"},\"niveau\":12}",
            "{\"lieu\":{\"type\":\"joueur\",\"uuid\":\"zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz\"},\"niveau\":12}"})
    void unePoseMalEcrite(String json) {
        assertThrows(Champs.Invalide.class, () -> panel.executer("poser", json(json), "Pseudo"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "lieu|x|1.5", "lieu|z|null", "lieu|y|5000", "lieu|hauteur|0", "lieu|hauteur|33", "lieu|monde|7",
            "|niveau|0", "|niveau|16", "|niveau|\"12\"", "|nom|3"})
    void unChampMalEcrit(String dans, String champ, String valeur) {
        JsonObject d = json(ici(1, ",\"y\":70,\"hauteur\":3"));
        (dans == null ? d : d.getAsJsonObject(dans)).add(champ, JsonParser.parseString(valeur));
        if (champ.equals("hauteur")) d.getAsJsonObject("lieu").remove("y");
        assertTrue(assertThrows(Champs.Invalide.class, () -> panel.executer("poser", d, "Pseudo")).getMessage().startsWith(champ + " : "));
        assertEquals(Map.of(), monde.contenu);
    }

    @Test
    void lesAutresOrdresMalEcrits() {
        for (String s : List.of("{}", "{\"ids\":[],\"allumee\":true}", "{\"ids\":[1]}", "{\"ids\":[\"1\"],\"allumee\":true}")) {
            assertThrows(Champs.Invalide.class, () -> panel.executer("allumer", json(s), "Pseudo"), s);
        }
        String trop = IntStream.rangeClosed(1, 201).mapToObj(String::valueOf).collect(Collectors.joining(",", "{\"ids\":[", "]}"));
        assertThrows(Champs.Invalide.class, () -> panel.executer("retirer", json(trop), "Pseudo"));
        assertThrows(Champs.Invalide.class, () -> panel.executer("modifier", json("{\"id\":1,\"niveau\":null}"), "Pseudo"));
    }

    /* ================================================================ modifier, allumer, retirer, vérifier */

    @Test
    void modifier() {
        ordre("poser", ici(1, ""));
        assertEquals(Issue.faite("Lumière n°1 « Quai » modifiée : niveau 4."), ordre("modifier", "{\"id\":1,\"niveau\":4,\"nom\":\"Quai\"}"));
        assertEquals("4", monde.contenu.get(en(1, 66)));
        assertEquals(Issue.faite("Lumière n°1 modifiée : niveau 4."), ordre("modifier", "{\"id\":1,\"nom\":null}"));
        ordre("allumer", "{\"ids\":[1],\"allumee\":false}");
        assertEquals(Issue.faite("Lumière n°1 modifiée : niveau 9, éteinte."), ordre("modifier", "{\"id\":1,\"niveau\":9}"));
        assertEquals(Map.of(), monde.contenu, "régler une lumière éteinte ne l'allume pas");
        assertEquals(Issue.refusee("Cette lumière n'existe plus."), ordre("modifier", "{\"id\":7,\"niveau\":9}"));
    }

    @Test
    void eteindrePuisRallumer() {
        for (int i = 1; i <= 3; i++) ordre("poser", ici(i, ""));
        assertEquals(Issue.faite("2 lumières éteintes."), ordre("allumer", "{\"ids\":[1,2,99],\"allumee\":false}"));
        assertEquals(Set.of(en(3, 66)), monde.contenu.keySet());
        assertEquals("{\"total\":3,\"allumees\":1}", panel.etat().toString());
        assertEquals(Issue.refusee("Il y a déjà une lumière à cet endroit."), ordre("poser", ici(1, "")), "éteinte, elle garde sa place");
        monde.contenu.put(en(1, 66), "bloc");
        assertEquals(Issue.faite("1 lumière allumée. 1 lumière pas allumée : place prise, ou terrain absent."),
                ordre("allumer", "{\"ids\":[1,2],\"allumee\":true}"));
        assertEquals("bloc", monde.contenu.get(en(1, 66)));
        assertEquals("12", monde.contenu.get(en(2, 66)));
        assertEquals(Issue.refusee("Ces lumières n'existent plus."), ordre("allumer", "{\"ids\":[98,99],\"allumee\":true}"));
    }

    @Test
    void retirerNeToucheAucunAutreBloc() {
        for (int i = 1; i <= 3; i++) ordre("poser", ici(i, ""));
        monde.contenu.put(en(1, 66), "bloc");
        monde.contenu.put(en(2, 66), "eau");
        assertEquals(Issue.faite("3 lumières retirées."), ordre("retirer", "{\"ids\":[1,2,3]}"));
        assertEquals(Map.of(en(1, 66), "bloc", en(2, 66), "eau"), monde.contenu);
        assertEquals(0, lumieres.toutes().size());
        assertEquals(Issue.refusee("Cette lumière n'existe plus."), ordre("retirer", "{\"ids\":[1]}"));
    }

    /** Éteinte, elle n'a plus de bloc : une lumière à sa place est celle d'un bâtisseur. */
    @Test
    void eteinteElleNeToucheAucuneAutreLumiere() {
        for (int i = 1; i <= 2; i++) ordre("poser", ici(i, ""));
        ordre("allumer", "{\"ids\":[1,2],\"allumee\":false}");
        monde.contenu.put(en(1, 66), "7");
        assertEquals(Issue.refusee("1 lumière pas allumée : place prise, ou terrain absent."), ordre("allumer", "{\"ids\":[1],\"allumee\":true}"));
        faite(ordre("allumer", "{\"ids\":[1],\"allumee\":false}"));
        assertEquals(Issue.faite("1 lumière retirée."), ordre("retirer", "{\"ids\":[1]}"));
        assertEquals(Map.of(en(1, 66), "7"), monde.contenu);
        monde.mondes.clear();
        assertEquals(Issue.faite("1 lumière retirée."), ordre("retirer", "{\"ids\":[2]}"), "rien à enlever dans le monde absent");
    }

    /** Un bloc invisible resterait dans le monde absent, sans personne pour le retrouver. */
    @Test
    void mondeAbsentLaLumiereResteDansLaListe() {
        ordre("poser", ici(1, ""));
        monde.mondes.clear();
        assertEquals(Issue.refusee("1 lumière pas retirée : monde pas chargé."), ordre("retirer", "{\"ids\":[1]}"));
        assertEquals(Issue.Genre.REFUSEE, ordre("allumer", "{\"ids\":[1],\"allumee\":false}").genre());
        assertEquals(Issue.Genre.REFUSEE, ordre("modifier", "{\"id\":1,\"niveau\":3}").genre());
        faite(ordre("modifier", "{\"id\":1,\"nom\":\"Loin\"}"));
        assertEquals("{\"total\":1,\"allumees\":1}", panel.etat().toString());
    }

    @Test
    void verifier() {
        for (int i = 1; i <= 4; i++) ordre("poser", ici(i, ""));
        ordre("allumer", "{\"ids\":[4],\"allumee\":false}");
        assertEquals(Issue.faite("Aucune lumière à reposer : 3 lumières allumées, tout est en place."), ordre("verifier", "{}"));
        monde.contenu.remove(en(1, 66));
        monde.contenu.put(en(2, 66), "bloc");
        assertEquals(Issue.faite("1 lumière reposée, 1 manque encore (place prise, ou terrain absent)."), ordre("verifier", "{}"));
        assertEquals(Map.of(en(1, 66), "12", en(2, 66), "bloc", en(3, 66), "12"), monde.contenu);
    }

    @Test
    void quatreTerrainsALaFois() {
        for (int i = 0; i < 40; i++) ordre("poser", ici(i, ""));
        monde.attente = new ArrayDeque<>();
        CompletableFuture<Issue> f = envoyer("retirer", IntStream.rangeClosed(1, 40).mapToObj(String::valueOf)
                .collect(Collectors.joining(",", "{\"ids\":[", "]}")));
        while (!monde.attente.isEmpty()) monde.attente.poll().run();
        assertEquals(Issue.faite("40 lumières retirées."), f.join());
        assertEquals(4, monde.deFront);
        assertEquals(Map.of(), monde.contenu);
    }

    /* ================================================================ fichier et détail */

    @Test
    void toutRevientApresUnRedemarrage() {
        ordre("poser", ici(1, ""));
        ordre("poser", ici(2, "").replace("\"nom\":null", "\"nom\":\"Quai\""));
        ordre("allumer", "{\"ids\":[2],\"allumee\":false}");
        List<Lumiere> avant = List.copyOf(lumieres.toutes());
        assertEquals(new Lumiere(2, "Quai", en(2, 66), 12, false, "Pseudo", HEURE), avant.get(1));
        demarrer();
        assertEquals(avant, List.copyOf(lumieres.toutes()));
        ordre("retirer", "{\"ids\":[2]}");
        demarrer();
        ordre("poser", ici(3, ""));
        assertEquals(List.of(1, 3), lumieres.toutes().stream().map(Lumiere::id).toList(), "un numéro ne resert jamais");
    }

    @Test
    void leDetailEtSonEmpreinte() {
        String avant = panel.empreinte();
        ordre("poser", ici(1, ""));
        assertFalse(avant.equals(panel.empreinte()));
        assertEquals("{\"limites\":{\"total\":200,\"niveauMax\":15,\"hauteurMax\":32},\"lumieres\":[{\"id\":1,\"nom\":null,\"monde\":\"world\","
                + "\"x\":1,\"y\":66,\"z\":-45,\"niveau\":12,\"allumee\":true,\"auteur\":\"Pseudo\",\"poseeA\":1798286400000}]}",
                panel.detail().toString());
    }

    /** 48 Ko au plus, sinon RebornConsole ne l'envoie pas. Le nom : 32 caractères de deux octets, le pire permis. */
    @Test
    void deuxCentsLumieresTiennentDansLePont() throws IOException {
        String m = "m".repeat(24);
        monde.mondes.add(m);
        Files.writeString(dossier.resolve("plein.json"), "{\"prochain\":99800,\"lumieres\":[]}");   // de longs numéros
        demarrer("plein.json");
        for (int i = 0; i < 200; i++) {
            faite(lumieres.poser(m, -29_999_999, 100 + i, -29_999_999, 0, 15, Champs.nom((i % 2 == 0 ? "é" : "\"").repeat(32)),
                    "a".repeat(40)).toCompletableFuture().join());
        }
        assertEquals(200, lumieres.toutes().size());
        int octets = panel.detail().toString().getBytes(StandardCharsets.UTF_8).length;
        assertTrue(octets < 48 * 1024, octets + " octets");
    }

    /** Le serveur trouve « WORLD » ; en jeu, la lumière doit se retrouver sous le vrai nom du monde. */
    @Test
    void leMondeGardeSonVraiNom() {
        faite(ordre("poser", ici(1, "").replace("world", "WORLD")));
        assertEquals(1, lumieres.autour("world", 1.5, 66.5, -44.5, 6).count());
    }

    @Test
    void laPlusProcheDAbord() {
        for (int x : List.of(10, 3, 1)) ordre("poser", ici(x, ""));
        assertEquals(List.of(3, 2), lumieres.autour("world", 1.5, 66.5, -44.5, 6).map(Lumiere::id).toList());
        assertEquals(0, lumieres.autour("autre", 1.5, 66.5, -44.5, 6).count());
    }
}
