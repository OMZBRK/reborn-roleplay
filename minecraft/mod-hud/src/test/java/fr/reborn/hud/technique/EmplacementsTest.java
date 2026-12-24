package fr.reborn.hud.technique;

import com.google.gson.JsonObject;
import fr.reborn.hud.technique.Emplacements.Case;
import fr.reborn.hud.technique.Emplacements.Geste;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Canal {@code reborn:techniques} (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §5) : lecture tolérante et règles d'affichage. */
class EmplacementsTest {

    private static JsonObject json(String s) {
        JsonObject o = Emplacements.lire(s);
        assertNotNull(o, s);
        return o;
    }

    private static Emplacements.Barre barre(String cases) {
        return Emplacements.barre(json("{\"v\":1,\"t\":\"barre\",\"actif\":true,\"cases\":" + cases + "}"));
    }

    private static Case posee(String r, String id) { return new Case(r, id, id, false); }

    private static Case vide(String r) { return new Case(r, null, null, false); }

    /* ================================================================ lecture */

    @Test
    void messagesIllisibles() {
        for (String s : new String[] {"", "non", "[]", "{}", "{\"v\":2,\"t\":\"barre\"}", "{\"v\":\"1\"}", "{\"v\":1", "null"}) {
            assertNull(Emplacements.lire(s), s);
        }
        assertNotNull(Emplacements.lire("{\"v\":1,\"inconnu\":{\"a\":[1]}}"));
    }

    @Test
    void barreEteinte() {
        Emplacements.Barre b = Emplacements.barre(json("{\"v\":1,\"t\":\"barre\",\"actif\":false}"));
        assertFalse(b.actif());
        assertTrue(b.cases().isEmpty());
    }

    @Test
    void barreSansReponseClaire() {
        assertNull(Emplacements.barre(json("{\"v\":1,\"t\":\"barre\"}")), "ni oui ni non");
        assertNull(Emplacements.barre(json("{\"v\":1,\"actif\":\"true\",\"cases\":[{\"r\":\"D\"}]}")));
        assertNull(Emplacements.barre(json("{\"v\":1,\"actif\":true}")), "allumé, mais aucune case");
        assertNull(barre("[]"));
        assertNull(barre("{}"));
    }

    @Test
    void casesDuContrat() {
        List<Case> l = barre("[{\"r\":\"D\",\"id\":\"katon_souffle\"},{\"r\":\"D\"},"
            + "{\"r\":\"C\",\"id\":\"katon_boule\",\"nom\":\"Boule de feu\",\"perdu\":true,\"plus_tard\":3}]").cases();
        assertEquals(new Case("D", "katon_souffle", "Katon souffle", false), l.get(0), "sans nom : tiré de l'identifiant");
        assertTrue(l.get(1).vide());
        assertEquals("D", l.get(1).rang(), "une case vide dit le rang attendu");
        assertEquals(new Case("C", "katon_boule", "Boule de feu", true), l.get(2));
    }

    @Test
    void septOuDouzeCases() {
        StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < 12; i++) s.append(i == 0 ? "" : ",").append("{\"r\":\"D\",\"id\":\"t").append(i).append("\"}");
        List<Case> douze = barre(s + "]").cases();
        assertEquals(8, douze.size());
        assertEquals("t7", douze.get(7).id());
        assertEquals(7, barre("[{},{},{},{},{},{},{}]").cases().size(), "aucune case inventée");
    }

    @Test
    void caseIllisibleNeDecalePasLesTouches() {
        List<Case> l = barre("[null,\"x\",{\"r\":\"Z\",\"id\":\"../secret\"},{\"r\":\"c\",\"id\":\"doton_pics\"},{\"r\":7,\"id\":7,\"perdu\":1}]").cases();
        assertEquals(5, l.size());
        assertTrue(l.get(0).vide() && l.get(1).vide());
        assertTrue(l.get(2).vide(), "un identifiant hors alphabet n'existe pas");
        assertEquals("", l.get(2).rang());
        assertEquals(new Case("C", "doton_pics", "Doton pics", false), l.get(3));
        assertFalse(l.get(4).perdu());
    }

    @Test
    void etatCompletEtMinimal() {
        Emplacements.Etat e = Emplacements.etat(json("{\"v\":1,\"t\":\"etat\",\"cases\":[{\"r\":\"S\"}],\"jetons\":2,\"prochain\":90000,"
            + "\"delai\":7,\"verrou\":\"Pas en combat.\",\"techniques\":[{\"id\":\"y\",\"nom\":\"Dégainage éclair\",\"r\":\"D\",\"style\":\"Katana\"},"
            + "{\"nom\":\"sans identifiant\"},{\"id\":\"suiton_canon\",\"r\":\"C\",\"nature\":\"suiton\",\"desc\":\"Un jet.\"},5]}"));
        assertEquals(2, e.jetons());
        assertEquals(90_000L, e.prochain());
        assertEquals(7, e.delaiJours());
        assertEquals("Pas en combat.", e.verrou());
        assertEquals(2, e.techniques().size());
        assertEquals("Katana", e.techniques().get(0).style());
        assertNull(e.techniques().get(0).nature());
        assertEquals("Suiton canon", e.techniques().get(1).nom());
        assertEquals(1, Emplacements.duRang(e.techniques(), "C").size());

        Emplacements.Etat m = Emplacements.etat(json("{\"v\":1,\"t\":\"etat\",\"cases\":[{\"r\":\"D\"}],\"jetons\":-4,\"prochain\":\"tard\",\"verrou\":\" \"}"));
        assertEquals(0, m.jetons());
        assertEquals(0L, m.prochain());
        assertNull(m.verrou());
        assertTrue(m.techniques().isEmpty());
        assertNull(Emplacements.etat(json("{\"v\":1,\"t\":\"etat\"}")));
    }

    @Test
    void longueurs() {
        String mots = "a".repeat(400);
        Emplacements.Etat e = Emplacements.etat(json("{\"v\":1,\"t\":\"etat\",\"cases\":[{\"r\":\"D\"}],\"techniques\":["
            + "{\"id\":\"suiton_muraille\",\"nom\":\"" + mots + "\",\"r\":\"B\",\"desc\":\"" + mots.substring(0, 300) + "\"},"
            + "{\"id\":\"y\",\"r\":\"D\",\"desc\":\"" + mots + "\"}]}"));
        assertEquals(300, e.techniques().get(0).desc().length());
        assertFalse(e.techniques().get(0).desc().endsWith("…"), "les 300 caractères du serveur arrivent entiers");
        assertEquals(300, e.techniques().get(1).desc().length());
        assertTrue(e.techniques().get(1).desc().endsWith("…"));
        assertEquals(160, e.techniques().get(0).nom().length());
    }

    @Test
    void nomSansNature() {
        assertEquals("Boule de feu suprême", Emplacements.sansNature("Katon : Boule de feu suprême", "katon_boule"));
        assertEquals("Trombe", Emplacements.sansNature("Fūton\u00a0: Trombe", "futon_trombe"), "macron et espace insécable");
        assertEquals("Taille croisée", Emplacements.sansNature("Taille croisée", "xxy"));
        assertEquals("Ombre : retour", Emplacements.sansNature("Ombre : retour", "tanto_xxxy"), "ce n'est pas sa nature");
        assertEquals("Katon :", Emplacements.sansNature("Katon :", "katon_boule"));
        assertEquals("Katon boule", Emplacements.sansNature("Katon boule", "katon_boule"));
    }

    @Test
    void avis() {
        assertEquals(new Emplacements.Avis(true, "Technique posée."), Emplacements.avis(json("{\"v\":1,\"ok\":true,\"texte\":\"Technique posée.\"}")));
        assertFalse(Emplacements.avis(json("{\"v\":1,\"texte\":\"Non.\"}")).ok());
        assertNull(Emplacements.avis(json("{\"v\":1,\"ok\":true}")));
    }

    /* ================================================================ barre imposée */

    @Test
    void neufCasesNeuvesEtLaDerniereVide() {
        List<Case> l = new ArrayList<>();
        for (int i = 0; i < 8; i++) l.add(posee("D", "t" + i));
        String[] a = Emplacements.imposee(l, id -> true), b = Emplacements.imposee(l, id -> true);
        assertEquals(9, a.length);
        assertEquals("t7", a[7]);
        assertNull(a[8]);
        assertNotSame(a, b);
        assertArrayEquals(a, b);
    }

    @Test
    void seulesPartentLesTechniquesDuStyle() {
        List<Case> l = List.of(posee("D", "katon_souffle"), vide("D"), posee("C", "xxy"), new Case("C", "katon_boule", "Boule", true));
        assertArrayEquals(new String[] {"katon_souffle", null, null, null, null, null, null, null, null},
            Emplacements.imposee(l, Set.of("katon_souffle", "katon_boule")::contains), "autre style et perdue : rien ne part");
        assertArrayEquals(new String[9], Emplacements.imposee(List.of(), id -> true));
    }

    /* ================================================================ gestes et phrases */

    @Test
    void clicSurUneTechnique() {
        List<Case> l = List.of(posee("D", "a"), vide("D"), new Case("C", "b", "b", true), posee("C", "c"));
        assertEquals(Geste.POSER, Emplacements.geste(l, 1, "d"));
        assertEquals(Geste.CONFIRMER, Emplacements.geste(l, 0, "d"));
        assertEquals(Geste.POSER, Emplacements.geste(l, 2, "d"), "une technique perdue se remplace sans jeton");
        assertEquals(Geste.RIEN, Emplacements.geste(l, 0, "a"), "déjà là");
        assertEquals(Geste.ECHANGER, Emplacements.geste(l, 1, "a"), "posée ailleurs : elle change de touche");
        assertEquals(Geste.CONFIRMER, Emplacements.geste(l, 3, "b"), "perdue ailleurs, puis réapprise à ce rang");
        assertEquals(Geste.RIEN, Emplacements.geste(l, 8, "a"));
        assertEquals(Geste.RIEN, Emplacements.geste(l, 0, null));
    }

    @Test
    void phrases() {
        assertNull(Emplacements.empechement(1, 0));
        assertEquals("Il te faut un jeton. Tu n'en as plus.", Emplacements.empechement(0, 0));
        assertEquals("Prochain changement dans 1 min.", Emplacements.empechement(3, 20));
        assertEquals("1 jeton — il t'en restera 0.", Emplacements.prix(1));
        assertEquals("Prochain changement dans 7 jours.", Emplacements.suite(7));
        assertEquals("Prochain changement dans 12 h.", Emplacements.suite(0.5));
        assertNull(Emplacements.suite(0));
        assertEquals("Aucun jeton de changement", Emplacements.solde(0, 0));
        assertEquals("2 jetons  ·  prochain changement dans 3 j 4 h", Emplacements.solde(2, 76 * 3_600_000L));
    }

    @Test
    void durees() {
        long h = 3_600_000L;
        assertEquals("1 jour", Emplacements.duree(24 * h));
        assertEquals("7 jours", Emplacements.duree(7 * 24 * h));
        assertEquals("5 h 12 min", Emplacements.duree(5 * h + 12 * 60_000L));
        assertEquals("1 min", Emplacements.duree(0));
    }

    @Test
    void initiales() {
        assertEquals("BF", Emplacements.initiales("Boule de feu suprême"));
        assertEquals("ÉR", Emplacements.initiales("Éruption"));
        assertEquals("X", Emplacements.initiales("x"));
        assertEquals("", Emplacements.initiales("—"));
    }
}
