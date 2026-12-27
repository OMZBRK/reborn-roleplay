package fr.reborn.console.carte;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.console.ApiJeu;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.ResultatOrdre;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Color;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le module face à un faux serveur : ordres, plafonds du fil principal, état. */
class ModuleCarteTest {

    private static final BlockData HERBE = faux(BlockData.class, (o, m, a) -> Color.fromRGB(DessinTest.HERBE));

    @TempDir
    Path dossier;
    /** Terrains chargés par le jeu ; {@code tenu} : par une demande, le temps de sa réponse, comme sur Purpur. */
    private final Set<Morceau> charges = new HashSet<>();
    private Morceau tenu;
    private final Queue<Runnable> demandes = new ArrayDeque<>();
    private int copies;
    private double tic = 10;
    /** À l'est de x = 0, rien n'a jamais été généré. */
    private final World monde = monde("world", false);
    private final World plafond = monde("world_nether", true);
    private ModuleCarte carte;

    @BeforeEach
    void demarrer() {
        Server serveur = faux(Server.class, (o, m, a) -> switch (m.getName()) {
            case "getWorlds" -> List.of(monde, plafond);
            case "getWorld" -> "world".equalsIgnoreCase((String) a[0]) ? monde : a[0].equals("world_nether") ? plafond : null;
            case "getOnlinePlayers" -> List.of();
            case "getAverageTickTime" -> tic;
            default -> throw new AssertionError(m);
        });
        // Port fermé : rien ne part, les tuiles restent en attente.
        carte = new ModuleCarte(serveur, "1.2.0", dossier, new ApiJeu("dev", "s".repeat(32)),
                URI.create("http://127.0.0.1:9/v1/game/carte/tuiles"), Logger.getLogger("ModuleCarteTest"));
    }

    @AfterEach
    void arreter() {
        carte.arreter();
    }

    @SuppressWarnings("unchecked")
    private static <T> T faux(Class<T> type, InvocationHandler reponse) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, reponse);
    }

    @SuppressWarnings("unchecked")
    private World monde(String nom, boolean plafonne) {
        return faux(World.class, (o, m, a) -> switch (m.getName()) {
            case "getName" -> nom;
            case "hasCeiling" -> plafonne;
            case "getMinHeight" -> -64;
            case "getMaxHeight" -> 320;
            case "isChunkLoaded" -> charges.contains(new Morceau(nom, (int) a[0], (int) a[1]));
            case "getLoadedChunks" -> plafonne ? new Chunk[] {terrain(0, 0)}
                    : charges.stream().map(c -> terrain(c.x(), c.z())).toArray(Chunk[]::new);
            case "getChunkAt" -> terrain((int) a[0], (int) a[1]);
            case "getChunkAtAsync" -> {
                assertEquals(false, a[2], "jamais de terrain généré");
                Morceau c = new Morceau(nom, (int) a[0], (int) a[1]);
                Runnable reponse = () -> {
                    tenu = c;
                    ((Consumer<Chunk>) a[3]).accept(c.x() < 0 ? terrain(c.x(), c.z()) : null);
                    tenu = null;
                };
                if (charges.contains(c)) reponse.run();
                else demandes.add(reponse);
                yield null;
            }
            default -> throw new AssertionError(m);
        });
    }

    private Chunk terrain(int x, int z) {
        return faux(Chunk.class, (o, m, a) -> switch (m.getName()) {
            case "getX" -> x;
            case "getZ" -> z;
            case "getWorld" -> monde;
            case "getChunkSnapshot" -> {
                Morceau c = new Morceau("world", x, z);
                assertTrue(c.equals(tenu) || charges.contains(c), "terrain déjà déchargé");
                copies++;
                yield faux(ChunkSnapshot.class, (p, n, b) -> n.getName().equals("getHighestBlockYAt") ? 70 : HERBE);
            }
            default -> throw new AssertionError(m);
        });
    }

    private ResultatOrdre ordre(String action, String donnees) {
        return carte.executer(new OrdrePanel("1", action, JsonParser.parseString(donnees).getAsJsonObject(), "Omar"))
                .toCompletableFuture().join();
    }

    private JsonObject travail() {
        return carte.etat().get("travail") instanceof JsonObject t ? t : null;
    }

    /** Un tic, puis les terrains demandés arrivent. */
    private void tourner() throws InterruptedException {
        int avant = copies;
        carte.tic();
        assertTrue(demandes.size() <= ModuleCarte.CHARGEMENTS_MAX);
        for (Runnable r; (r = demandes.poll()) != null; ) r.run();
        assertTrue(copies - avant <= ModuleCarte.COPIES_PAR_TIC);
        Thread.sleep(1); // le calcul suit sur son fil
    }

    @Test
    void dessinDemande() throws Exception {
        ResultatOrdre lance = ordre("dessiner", "{\"monde\":\"WORLD\",\"x\":0,\"z\":0,\"rayon\":64}");
        assertEquals(ResultatOrdre.faite("Dessin lancé : 64 blocs autour de 0, 0."), lance);
        assertEquals("{\"monde\":\"world\",\"fait\":0,\"total\":81}", travail().toString());
        assertEquals(ResultatOrdre.refusee("Un dessin est déjà en cours."),
                ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":64}"));

        for (int i = 0; i < 2_000 && travail() != null; i++) tourner();
        assertNull(travail());
        // 9 × 9 terrains, dont 5 colonnes à l'est jamais générées : passées sans être dessinées.
        assertEquals(36, copies);
        for (int i = 0; i < 200 && carte.etat().get("attente").getAsInt() < 2; i++) Thread.sleep(20);
        assertEquals(2, carte.etat().get("attente").getAsInt());
        carte.arreter();
        assertTrue(Files.exists(dossier.resolve("world/-1_-1.png")));
        assertFalse(Files.exists(dossier.resolve("world/0_0.png")));
        Tuile t = Tuile.lire(Files.readAllBytes(dossier.resolve("world/-1_0.png")));
        assertEquals(0xFF, t.pixel(192, 0) >>> 24);
        assertEquals(0, t.pixel(191, 0));
    }

    @Test
    void rienQuandLeServeurRame() throws Exception {
        ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":64}");
        tic = 45.1;
        for (int i = 0; i < 5; i++) tourner();
        assertEquals(0, copies);
        assertEquals(0, travail().get("fait").getAsInt());
        // Arrivés pendant une pause : redemandés, pas oubliés.
        tic = 45;
        carte.tic();
        tic = 45.1;
        tourner();
        assertEquals(0, copies);
        tic = 45;
        for (int i = 0; i < 2_000 && travail() != null; i++) tourner();
        assertEquals(36, copies);
    }

    /** Un terrain que le jeu tient déjà répond pendant la demande même : ni boucle sans fin, ni copie de trop. */
    @Test
    void dessinDeTerrainsDejaCharges() throws Exception {
        for (int x = -5; x < 0; x++) for (int z = -4; z < 5; z++) charges.add(new Morceau("world", x, z));
        carte.etat();
        ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":64}");
        for (int i = 0; i < 2_000 && travail() != null; i++) tourner();
        assertNull(travail());
        assertTrue(copies >= 36, copies + " copies");
    }

    /** La même zone, dessinée une seconde fois : rien n'a changé, tout repart quand même vers l'API. */
    @Test
    void dessinerRenvoieLesTuilesInchangees() throws Exception {
        dessinDemande();
        for (String t : List.of("-1_-1", "-1_0")) Files.delete(dossier.resolve("world/" + t + ".envoi"));
        demarrer();
        ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":64}");
        for (int i = 0; i < 2_000 && travail() != null; i++) tourner();
        for (int i = 0; i < 200 && carte.etat().get("attente").getAsInt() < 2; i++) Thread.sleep(20);
        assertEquals(2, carte.etat().get("attente").getAsInt());
    }

    @Test
    void terrainsChargesSeulementSiLePanelRegarde() throws Exception {
        for (int i = 0; i < 6; i++) charges.add(new Morceau("world", i, 0));
        for (int i = 0; i < 10; i++) tourner();
        assertEquals(0, copies, "personne ne regarde");
        carte.etat();
        for (int i = 0; i < 100; i++) tourner();
        assertEquals(6, copies, "une fois chacun, et rien du monde à plafond");
        assertTrue(demandes.isEmpty());
    }

    @Test
    void ordresRefuses() {
        assertEquals(ResultatOrdre.refusee("Ce monde n'existe pas sur ce serveur."),
                ordre("dessiner", "{\"monde\":\"ailleurs\",\"x\":0,\"z\":0,\"rayon\":64}"));
        assertEquals(ResultatOrdre.refusee("Ce monde a un plafond : il ne se voit pas du ciel."),
                ordre("dessiner", "{\"monde\":\"world_nether\",\"x\":0,\"z\":0,\"rayon\":64}"));
        assertEquals(ResultatOrdre.malEcrite("rayon : nombre entier de 64 à 1024."),
                ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":1025}"));
        for (String faux : List.of("{}", "{\"monde\":3,\"x\":0,\"z\":0,\"rayon\":64}",
                "{\"monde\":\"world\",\"x\":0.5,\"z\":0,\"rayon\":64}", "{\"monde\":\"world\",\"x\":\"0\",\"z\":0,\"rayon\":64}",
                "{\"monde\":\"world\",\"x\":0,\"z\":1e99,\"rayon\":64}", "{\"monde\":\"world\",\"x\":0,\"z\":null,\"rayon\":64}",
                "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":63}")) {
            assertEquals(ResultatOrdre.Etat.MAL_ECRITE, ordre("dessiner", faux).etat(), faux);
        }
        assertEquals(ResultatOrdre.Etat.INCONNUE, ordre("exploser", "{}").etat());
    }

    @Test
    void dessinArrete() throws Exception {
        assertEquals(ResultatOrdre.refusee("Aucun dessin en cours."), ordre("arreter", "{}"));
        ordre("dessiner", "{\"monde\":\"world\",\"x\":-512,\"z\":0,\"rayon\":64}");
        for (int i = 0; i < 2_000 && travail().get("fait").getAsInt() < 41; i++) tourner();
        assertTrue(ordre("arreter", "{}").detail().matches("Dessin arrêté à 5\\d %\\."));
        assertNull(travail());
        assertEquals(ResultatOrdre.Etat.FAITE,
                ordre("dessiner", "{\"monde\":\"world\",\"x\":0,\"z\":0,\"rayon\":64}").etat());
    }

    @Test
    void detail() {
        assertEquals("{\"limites\":{\"rayonMax\":1024}}", carte.detail().toString());
        assertEquals("carte", carte.nom());
        assertEquals("1.2.0", carte.empreinte());
    }

    @Test
    void etatSousSeizeKo() {
        UUID uuid = UUID.fromString("7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e");
        EtatCarte.Avancee avancee = new EtatCarte.Avancee("world", 16_641, 16_641);
        List<EtatCarte.Joueur> plein = Collections.nCopies(150,
                new EtatCarte.Joueur(uuid, "x".repeat(16), "world", -29_999_999, 319, -29_999_999));
        JsonObject normal = EtatCarte.json(Map.of("world", true), plein, avancee, 2_000);
        assertEquals(100, normal.getAsJsonArray("joueurs").size());
        assertTrue(octets(normal) <= 16 * 1024, octets(normal) + " octets");

        // Des mondes par centaines, aux noms démesurés : les listes s'arrêtent, l'état part quand même.
        String long128 = "é".repeat(128);
        Map<String, Boolean> mondes = new LinkedHashMap<>();
        for (int i = 0; i < 300; i++) mondes.put(i + long128, true);
        List<EtatCarte.Joueur> loin = new ArrayList<>();
        for (int i = 0; i < 100; i++) loin.add(new EtatCarte.Joueur(uuid, "x".repeat(16), long128, 0, 0, 0));
        JsonObject demesure = EtatCarte.json(mondes, loin, new EtatCarte.Avancee(long128, 1, 2), 2_000);
        assertTrue(octets(demesure) <= 16 * 1024, octets(demesure) + " octets");
        assertTrue(demesure.getAsJsonArray("joueurs").size() > 20);
        assertTrue(demesure.getAsJsonArray("mondes").size() > 10);
    }

    private static int octets(JsonObject json) {
        return json.toString().getBytes(StandardCharsets.UTF_8).length;
    }
}
