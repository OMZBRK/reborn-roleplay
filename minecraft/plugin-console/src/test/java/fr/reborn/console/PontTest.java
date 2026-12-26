package fr.reborn.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.reborn.console.pont.ResultatOrdre;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le pont sans réseau ni serveur : relevé des modules, ordres, issues. */
class PontTest {

    private static final long LOIN = System.nanoTime() + 3_600_000_000_000L;

    private final List<LogRecord> messages = Collections.synchronizedList(new ArrayList<>());
    private final Modules modules = new Modules(journal());
    private final FauxModule creatures = new FauxModule();
    /** Le fil principal : rien ne s'exécute avant {@link #tic()}. */
    private final Queue<Runnable> principal = new ArrayDeque<>();
    private long heureNs = 7_000_000_000L;
    private Pont pont = pont(true, 10_000);

    private Pont pont(boolean ordres, long delaiMs) {
        return new Pont(modules, ordres, new Masquage(List.of("le-secret-du-jeu")), principal::add, journal(), delaiMs,
                () -> heureNs);
    }

    private void tic() {
        for (Runnable r; (r = principal.poll()) != null; ) r.run();
    }

    private void demander(Map<String, String> suivis) {
        pont.recu(null, new Pont.Demande(suivis, List.of()));
        pont.relever();
    }

    private static Map<String, String> suivi(String empreinte) {
        return Collections.singletonMap("creatures", empreinte);
    }

    private static Ordre ordre(String id, long finNs) {
        return new Ordre(id, "creatures", "pause", FauxModule.objet("pause", "oui"), "Omar", finNs);
    }

    private JsonObject module() {
        return pont.preparer().json().getAsJsonArray("modules").get(0).getAsJsonObject();
    }

    private List<Resultat> issues() {
        return pont.preparer().issues();
    }

    // ── Ce qui part ───────────────────────────────────────────────────────

    @Test
    void rienTantQueLApiNeLeProposePas() {
        modules.brancher(null, creatures);
        pont.relever();
        assertNull(pont.preparer());
        assertFalse(pont.relie());
        assertEquals(0, creatures.etatsLus);

        pont.recu(null, new Pont.Demande(Map.of(), List.of()));
        pont.relever();
        assertEquals("{\"version\":1,\"ageMs\":0,\"modules\":[{\"module\":\"creatures\",\"version\":\"1.0.0\",\"empreinte\":\"12-1\"}],"
                + "\"resultats\":[]}", pont.preparer().json().toString());
        assertTrue(pont.relie());

        pont.oublier();
        assertNull(pont.preparer());
        assertFalse(pont.relie());
    }

    /**
     * Le serveur charge ses mondes : aucun tic, donc aucun relevé, mais les échanges partent déjà. Une liste vide dirait
     * « pas installé », et se taire dirait « RebornConsole trop ancien ».
     */
    @Test
    void pendantLeDemarrageLePontDitQuIlNEstPasPret() {
        pont = pont(false, 10_000);
        pont.recu(null, new Pont.Demande(suivi(null), List.of()));
        assertEquals("{\"version\":1,\"pret\":false,\"resultats\":[]}", pont.preparer().json().toString());
        // Une issue n'attend pas la fin du démarrage.
        pont.recevoir(ordre("1", LOIN));
        assertEquals("[{\"id\":\"1\",\"etat\":\"refusee\",\"detail\":\"" + Pont.COUPES + "\"}]",
                pont.preparer().json().get("resultats").toString());

        // Premier tic : les autres plugins sont là.
        modules.brancher(null, creatures);
        pont.relever();
        assertFalse(pont.preparer().json().has("pret"));
        assertTrue(module().has("etat"));
    }

    /** Le fil d'échange continue seul : l'âge du relevé dit au panel que ses nombres ne bougent plus. */
    @Test
    void filPrincipalFigeLAgeDuReleveGrandit() {
        modules.brancher(null, creatures);
        demander(suivi("12-1"));
        heureNs += 400_000_000L;
        assertEquals(400, pont.preparer().json().get("ageMs").getAsLong());
        heureNs += 60_000_000_000L;
        assertEquals(60_400, pont.preparer().json().get("ageMs").getAsLong());
        assertTrue(module().has("etat"));
        pont.relever();
        assertEquals(0, pont.preparer().json().get("ageMs").getAsLong());
    }

    @Test
    void etatSeulementSiRegardeEtDetailSeulementSiInconnu() {
        modules.brancher(null, creatures);
        demander(Map.of("autre", "1"));
        assertFalse(module().has("etat"));
        assertEquals(0, creatures.etatsLus);

        demander(suivi(null));
        assertEquals("{\"pause\":\"oui\"}", module().get("etat").toString());
        assertEquals("{\"regles\":\"toutes\"}", module().get("detail").toString());

        demander(suivi("12-1"));
        assertTrue(module().has("etat"));
        assertFalse(module().has("detail"));
        assertEquals(1, creatures.detailsLus);

        creatures.empreinte = "13-1";
        demander(suivi("12-1"));
        assertTrue(module().has("detail"));
    }

    @Test
    void leModulePeutReutiliserSonObjet() {
        modules.brancher(null, creatures);
        demander(suivi("12-1"));
        creatures.etat.addProperty("pause", "non");
        assertEquals("{\"pause\":\"oui\"}", module().get("etat").toString());
    }

    @Test
    void tropGrosEcarteEtDitUneSeuleFois() {
        creatures.detail = FauxModule.objet("x", "é".repeat(Pont.DETAIL_MAX / 2));
        modules.brancher(null, creatures);
        for (int i = 0; i < 3; i++) {
            demander(suivi(null));
            assertTrue(module().has("etat"));
            assertFalse(module().has("detail"));
        }
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().getMessage().contains("detail trop gros"));
        // Le même détail n'est plus redemandé au module ; un nouveau, oui.
        assertEquals(1, creatures.detailsLus);
        creatures.detail = FauxModule.objet("regles", "moins");
        creatures.empreinte = "13-1";
        demander(suivi(null));
        assertTrue(module().has("detail"));

        creatures.etat = FauxModule.objet("x", "y".repeat(Pont.ETAT_MAX));
        demander(suivi("13-1"));
        assertFalse(module().has("etat"));
        assertEquals("13-1", module().get("empreinte").getAsString());
    }

    @Test
    void lesDetailsDeTropDeModulesPartentEnPlusieursFois() {
        for (int i = 0; i < Modules.MAX; i++) {
            FauxModule m = new FauxModule();
            m.nom = "module" + i;
            m.etat = FauxModule.objet("x", "y".repeat(Pont.ETAT_MAX - 100));
            m.detail = FauxModule.objet("x", "y".repeat(Pont.DETAIL_MAX - 100));
            modules.brancher(null, m);
        }
        Map<String, String> suivis = new HashMap<>();
        for (int i = 0; i < Modules.MAX; i++) suivis.put("module" + i, null);
        for (int tour = 0; tour < 20 && suivis.containsValue(null); tour++) {
            demander(suivis);
            JsonObject json = pont.preparer().json();
            assertTrue(json.toString().length() < Pont.MODULES_OCTETS_MAX + 2000);
            JsonArray vus = json.getAsJsonArray("modules");
            assertEquals(Modules.MAX, vus.size());
            for (var m : vus) {
                JsonObject vu = m.getAsJsonObject();
                if (vu.has("detail")) suivis.put(vu.get("module").getAsString(), "12-1");
            }
        }
        assertFalse(suivis.containsValue(null));
        demander(suivis);
        for (var m : pont.preparer().json().getAsJsonArray("modules")) assertTrue(m.getAsJsonObject().has("etat"));
    }

    @Test
    void unModuleEnPanneNArretePasLesAutres() {
        FauxModule casse = new FauxModule() {
            @Override
            public JsonObject etat() {
                throw new IllegalStateException("liste fermée");
            }
        };
        casse.nom = "casse";
        modules.brancher(null, casse);
        modules.brancher(null, creatures);
        for (int i = 0; i < 2; i++) {
            pont.recu(null, new Pont.Demande(Map.of("casse", "1", "creatures", "12-1"), List.of()));
            pont.relever();
        }
        JsonArray vus = pont.preparer().json().getAsJsonArray("modules");
        assertFalse(vus.get(0).getAsJsonObject().has("etat"));
        assertTrue(vus.get(1).getAsJsonObject().has("etat"));
        assertEquals(1, messages.size());
    }

    // ── Modules ───────────────────────────────────────────────────────────

    @Test
    void brancherRemplacerDebrancher() {
        FauxModule autre = new FauxModule();
        modules.brancher(null, creatures);
        modules.brancher(null, autre);
        assertSame(autre, modules.trouver("creatures"));
        modules.debrancher(creatures); // l'ancien : le nouveau reste
        assertSame(autre, modules.trouver("creatures"));
        modules.debrancher(autre);
        assertNull(modules.trouver("creatures"));

        autre.nom = "Pas Bon";
        assertThrows(IllegalArgumentException.class, () -> modules.brancher(null, autre));
        for (int i = 0; i <= Modules.MAX; i++) {
            FauxModule m = new FauxModule();
            m.nom = "module" + i;
            modules.brancher(null, m);
        }
        assertEquals(Modules.MAX, modules.tous().size());
        assertEquals(1, messages.size());
    }

    /** À l'arrêt du serveur, les autres plugins s'arrêtent avant RebornConsole : le dernier échange les cite encore. */
    @Test
    void pluginArreteModuleDebranche() {
        Plugin sien = plugin();
        modules.brancher(plugin(), new FauxModule());
        modules.brancher(sien, creatures);
        demander(Map.of());
        modules.debrancherTout(plugin());
        assertSame(creatures, modules.trouver("creatures"));
        modules.debrancherTout(sien);
        assertNull(modules.trouver("creatures"));
        assertEquals("creatures", module().get("module").getAsString());
    }

    // ── Ordres ────────────────────────────────────────────────────────────

    @ParameterizedTest
    @EnumSource(ResultatOrdre.Etat.class)
    void chaqueIssueEstRendue(ResultatOrdre.Etat etat) {
        modules.brancher(null, creatures);
        creatures.reponse = o -> CompletableFuture.completedFuture(new ResultatOrdre(etat, "Voilà."));
        demander(Map.of());
        pont.recevoir(ordre("1", LOIN));
        assertTrue(creatures.recus.isEmpty(), "rien hors du fil principal");
        tic();
        assertEquals("pause", creatures.recus.getFirst().action());
        assertEquals("Omar", creatures.recus.getFirst().acteur());
        assertEquals(List.of(new Resultat("1", etat.name().toLowerCase(), "Voilà.")), issues());
        assertEquals("[panel] Omar : creatures pause", messages.getFirst().getMessage());

        // L'issue reste en file jusqu'à une réponse valable, puis s'en va.
        Pont.Envoi envoi = pont.preparer();
        assertEquals(1, issues().size());
        pont.recu(envoi, new Pont.Demande(Map.of(), List.of()));
        assertEquals(List.of(), issues());
    }

    /** Le serveur est resté figé entre la réception et le tic. */
    @Test
    void ordreTropTardJamaisExecute() {
        modules.brancher(null, creatures);
        demander(Map.of());
        pont.recevoir(ordre("1", System.nanoTime()));
        tic();
        assertEquals(List.of(new Resultat("1", "refusee", "Ordre arrivé trop tard.")), issues());
        assertTrue(creatures.recus.isEmpty());
    }

    @Test
    void ordresCoupes() {
        pont = pont(false, 10_000);
        modules.brancher(null, creatures);
        demander(suivi(null));
        pont.recevoir(ordre("1", LOIN));
        tic();
        assertEquals(List.of(new Resultat("1", "refusee", "Les ordres du panel sont coupés sur ce serveur.")), issues());
        assertTrue(creatures.recus.isEmpty());
        assertTrue(module().has("etat"), "l'état continue de partir");
    }

    @Test
    void moduleAbsent() {
        demander(suivi(null));
        assertEquals("{\"version\":1,\"ageMs\":0,\"modules\":[],\"resultats\":[]}", pont.preparer().json().toString());
        pont.recevoir(ordre("1", LOIN));
        pont.recevoir(new Ordre("2", null, null, new JsonObject(), null, LOIN));
        tic();
        assertEquals(List.of("inconnue", "inconnue"), issues().stream().map(Resultat::etat).toList());
        assertEquals("Ordre inconnu de ce serveur : creatures pause.", issues().getFirst().detail());
    }

    @Test
    void panneOuResultatVide() {
        modules.brancher(null, creatures);
        demander(Map.of());
        creatures.reponse = o -> {
            throw new IllegalStateException("monde fermé");
        };
        pont.recevoir(ordre("1", LOIN));
        tic();
        creatures.reponse = o -> CompletableFuture.supplyAsync(() -> {
            throw new IllegalStateException("disque plein");
        }, Runnable::run);
        pont.recevoir(ordre("2", LOIN));
        tic();
        creatures.reponse = o -> null;
        pont.recevoir(ordre("3", LOIN));
        tic();
        creatures.reponse = o -> CompletableFuture.completedFuture(null);
        pont.recevoir(ordre("4", LOIN));
        tic();
        assertEquals(List.of("erreur", "erreur", "erreur", "erreur"), issues().stream().map(Resultat::etat).toList());
        assertEquals("Panne sur le serveur : IllegalStateException.", issues().get(0).detail());
        assertEquals("Panne sur le serveur : IllegalStateException.", issues().get(1).detail());
        assertEquals(4, messages.stream().filter(m -> m.getLevel() == Level.WARNING).count());
    }

    @Test
    void sansResultatErreurPuisLeRetardataireEstIgnore() throws Exception {
        pont = pont(true, 50);
        modules.brancher(null, creatures);
        demander(Map.of());
        CompletableFuture<ResultatOrdre> promesse = new CompletableFuture<>();
        creatures.reponse = o -> promesse;
        pont.recevoir(ordre("1", LOIN));
        tic();
        for (int i = 0; i < 200 && issues().isEmpty(); i++) Thread.sleep(10);
        assertEquals("erreur", issues().getFirst().etat());
        promesse.complete(ResultatOrdre.faite("Trop tard."));
        assertEquals(1, issues().size());
    }

    @Test
    void phraseNettoyeeMasqueeEtCoupee() {
        modules.brancher(null, creatures);
        demander(Map.of());
        creatures.reponse = o -> CompletableFuture.completedFuture(
                ResultatOrdre.erreur("§cPanne\nle-secret-du-jeu sur 192.0.2.7 " + "x".repeat(300)));
        pont.recevoir(new Ordre("1", "creatures", "pause", new JsonObject(), "Om\nar§c", LOIN));
        tic();
        String detail = issues().getFirst().detail();
        assertTrue(detail.startsWith("Panne [masqué] sur [ip masquée] xxx"), detail);
        assertEquals(200, detail.length());
        assertEquals("[panel] Omarc : creatures pause", messages.getFirst().getMessage());
        creatures.reponse = o -> CompletableFuture.completedFuture(new ResultatOrdre(null, null));
        pont.recevoir(ordre("2", LOIN));
        tic();
        assertEquals(new Resultat("2", "erreur", ""), issues().get(1));
    }

    private static Plugin plugin() {
        return (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class},
                (p, m, args) -> null);
    }

    private Logger journal() {
        Logger journal = Logger.getAnonymousLogger();
        journal.setUseParentHandlers(false);
        journal.addHandler(new Handler() {
            @Override
            public void publish(LogRecord ligne) {
                messages.add(ligne);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        return journal;
    }
}
