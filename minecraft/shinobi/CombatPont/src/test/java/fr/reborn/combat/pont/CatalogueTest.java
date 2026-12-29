package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CatalogueTest {

    private final Map<String, TechniqueCombat> l = new LinkedHashMap<>();

    private void ajouter(String id, String nom, String style, int ligne, int cout, String desc) {
        Catalogue.ajouter(l, id, nom, style, ligne, cout, desc);
    }

    @Test
    void uneNatureNAppartientAAucunStyle() {
        ajouter("katon_boule", "Boule de feu", "Poings", 1, 0, "Une boule.");
        assertEquals(new TechniqueCombat("katon_boule", "Boule de feu", "katon", null, 1, 0, "Une boule."), l.get("katon_boule"));
        ajouter("kaminari_sphere", "La Sphère noire", "Poings", 3, 0, "");
        assertEquals("raiton", l.get("kaminari_sphere").nature(), "ShinobiCore la range, l'apprend et la refuse comme du Raiton");
    }

    @Test
    void uneTechniqueDeClanNonPlus() {
        ajouter("clan_uchiha_boule", "Boule de Feu Suprême", "Taijutsu", 2, 3, "");
        ajouter("juken_64", "Les 64 Poings", "Juken", 1, 3, "");
        assertEquals(new TechniqueCombat("clan_uchiha_boule", "Boule de Feu Suprême", null, null, 2, 3, ""), l.get("clan_uchiha_boule"));
        assertEquals("Juken", l.get("juken_64").style(), "elle ne part que de son style");
    }

    @Test
    void lesAutresGardentLeurStyleEtLeursPoints() {
        ajouter("div_flux", "Flux", "Poings", 2, 3, "Un poing.");
        ajouter("katana_iai", "Iai", "Katana", 0, 1, "Un trait.");
        assertEquals(new TechniqueCombat("div_flux", "Flux", null, "Poings", 2, 3, "Un poing."), l.get("div_flux"));
        assertEquals("Katana", l.get("katana_iai").style());
        assertNull(l.get("katana_iai").nature());
    }

    @Test
    void chaqueIdentifiantUneSeuleFoisDansLOrdreDuMoteur() {
        ajouter("saut", "Saut", "Katana", 0, 0, "");
        ajouter("raiton_dard", "Dard", "Katana", 0, 0, "");
        ajouter("saut", "Saut", "Griffes", 2, 2, "");
        assertEquals(List.of("saut", "raiton_dard"), List.copyOf(l.keySet()));
        assertEquals(new TechniqueCombat("saut", "Saut", null, "Katana ou Griffes", 0, 0, ""), l.get("saut"), "la fiche nomme ses deux styles");
        ajouter("saut", "Saut", "Griffes", 2, 2, "");
        assertEquals("Katana ou Griffes", l.get("saut").style());
    }

    @Test
    void rienQueLePontRefuseraitDeLancer() {
        ajouter(null, "x", "Katana", 0, 0, "");
        ajouter("Pas Bon", "x", "Katana", 0, 0, "");
        ajouter("trop_" + "x".repeat(48), "x", "Katana", 0, 0, "");
        assertTrue(l.isEmpty());
    }

    @Test
    void lesTrousDuMoteurNeCassentRien() {
        ajouter("doton_mur", null, null, -1, -2, null);
        assertEquals(new TechniqueCombat("doton_mur", "doton_mur", "doton", null, 0, 0, ""), l.get("doton_mur"));
    }

    @Test
    void lArbreNEstLuQuePourUnJoueurEtUnIdentifiantValides() {
        Player p = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (a, b, c) -> null);
        Catalogue c = new Catalogue(() -> List.copyOf(l.values()), (joueur, id) -> true, (joueur, id) -> true);
        assertTrue(c.debloquee(p, "katana_iai"));
        assertFalse(c.debloquee(p, "Pas Bon"));
        assertFalse(c.debloquee(p, null));
        assertFalse(c.debloquee(null, "katana_iai"));
        assertTrue(c.techniques().isEmpty());
        ajouter("katana_iai", "Iai", "Katana", 0, 1, "");
        assertEquals(1, c.techniques().size(), "la liste est relue à chaque demande");
    }
}
