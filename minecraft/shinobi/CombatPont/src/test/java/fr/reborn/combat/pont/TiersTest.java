package fr.reborn.combat.pont;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TiersTest {

    @BeforeEach
    void liste() { Tiers.ouvrir("3 4 7\n"); }

    @Test
    void seulsLesStylesDeLaListeSontOuverts() {
        for (int s = 0; s <= 9; s++) assertEquals(s == 0 || s == 3 || s == 4 || s == 7, Tiers.style(s), "style " + s);
        assertFalse(Tiers.style(-1));
    }

    @Test
    void sansListeToutEstFerme() {
        Tiers.ouvrir("");
        for (int s = 1; s <= 9; s++) assertFalse(Tiers.style(s), "style " + s);
        assertFalse(Tiers.clip("poing/direct"));
        assertTrue(Tiers.style(0));
    }

    @Test
    void fermerUnStyleFermeSesAnimations() {
        assertTrue(Tiers.clip("os/x1"));
        Tiers.ouvrir("3 4");
        assertFalse(Tiers.clip("os/x1"));
        assertTrue(Tiers.clip("jambes/moulin"));
        assertTrue(Tiers.clip("auth/tanto_air_1"), "partagée par les techniques de nature");
    }

    @Test
    void leDebutLePlusLongGagne() {
        assertTrue(Tiers.clip("jk/u_boule"), "les techniques Uchiha partent de tous les styles");
        assertFalse(Tiers.clip("jk/x1"));
        assertFalse(Tiers.clip("poing/ken_x1"), "le Kenjutsu est rangé avec les poings, il se ferme à part");
        Tiers.ouvrir("8 10");
        assertFalse(Tiers.clip("poing/ken_h1"), "l'épée lourde a son style à elle");
        assertTrue(Tiers.clip("jk/x1"));
        assertTrue(Tiers.clip("poing/ken_x1"));
        assertFalse(Tiers.clip("poing/direct"));
    }

    @Test
    void uneAnimationInconnueEstTierce() {
        assertTrue(Tiers.clip("poing/direct"));
        assertTrue(Tiers.clip("jambes/moulin"));
        assertTrue(Tiers.clip("auth/div_poing"));
        assertFalse(Tiers.clip("auth/tanto_mille"));
        assertFalse(Tiers.clip("yamato/dmcyamato_orbit"));
        assertFalse(Tiers.clip("ef/skill/guard_sword"));
        assertFalse(Tiers.clip("chaines/x1"));
        assertFalse(Tiers.clip(null));
    }

    @Test
    void aucunSonTiersNeSort() {
        assertEquals("reborn-combat:poing.sol", Tiers.son("epicfight:sfx.slam_heavy"));
        // Les trois sons empruntés par le style des os.
        for (String s : List.of("whoosh_light_1", "whoosh_light_4", "whoosh_heavy_2")) assertTrue(Tiers.son("efn:" + s).startsWith("reborn-combat:poing.souffle_"), s);
        assertEquals("minecraft:item.shield.block", Tiers.son("epicfight:entity.hit.clash"));
        assertEquals("reborn-combat:katon.lance", Tiers.son("reborn-combat:katon.lance"));
        assertNull(Tiers.son("efn:judgementcut"));
        assertNull(Tiers.son("epicfight:son.inconnu"));
        assertNull(Tiers.son(null));
    }

    @Test
    void unPrerequisRetireLaisseLesSiens() {
        Map<String, List<String>> retirees = Map.of("roue", List.of("envol"), "envol2", List.of("roue", "base"),
                "boucle", List.of("boucle"));
        assertEquals(List.of("envol"), Tiers.requis(List.of("roue"), retirees));
        assertEquals(List.of("envol", "base"), Tiers.requis(List.of("envol2", "envol"), retirees));
        assertEquals(List.of("autre"), Tiers.requis(List.of("autre"), retirees));
        assertEquals(List.of(), Tiers.requis(List.of("boucle"), retirees));
    }
}
