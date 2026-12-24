package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TextesTest {

    @Test
    void lesAccentsReviennentDansLesPhrases() {
        assertEquals("§cDégâts : tête brûle", TextesFr.corriger("§cDegats : tete brule"));
        assertEquals("ÉNERGIE à zéro", TextesFr.corriger("ENERGIE a zero"));
        assertEquals("§aÉvénements en direct activés.", TextesFr.corriger("§aEvenements en direct actives."));
        assertEquals("il y a deux coups, là où tu vises", TextesFr.corriger("il y a deux coups, la ou tu vises"));
    }

    /** X est la course de chakra (24/12) : le serveur ne doit plus la donner pour la recharge. */
    @Test
    void laToucheDeRechargeNEstPlusX() {
        assertEquals("pas assez de chakra (10 / 20), maintiens ta touche de recharge",
                TextesFr.corriger("pas assez de chakra (10 / 20), maintiens X"));
        assertEquals(25, Touches.RECHARGE.code, "V, en position physique");
        assertEquals(Touches.values().length, java.util.Arrays.stream(Touches.values()).mapToInt(t -> t.code == 0 ? -1 - t.ordinal() : t.code)
                .distinct().count(), "deux touches du combat au même endroit");
    }

    @Test
    void lesNomsDeCodeNeBougentPas() {
        for (String s : new String[] {"katon_meteores", "energie", "poing/chaine", "energie.cout-par-grade.genin", "tete", "{\"a\":\"tete a tete\"}"}) {
            assertEquals(s, TextesFr.corriger(s));
        }
        assertEquals("débloquée", TextesFr.corriger("debloquee"));
        assertEquals("/combat style <chaines|poings>", TextesFr.corriger("/murasama style <chaines|poings>"));
    }

    @Test
    void aucunKanjiALEcran() {
        assertEquals("●", TextesFr.kanji("巳"));
        assertEquals("Chakra", TextesFr.kanji("チャクラ"));
        assertEquals("Feu", TextesFr.kanji("Feu"));
    }

    @Test
    void lesNomsDOrigineDeviennentCeuxDeReborn() {
        assertEquals("reborn:armes", Renommage.texte("shinoda:murasama"));
        assertEquals("assets/reborn-combat/lang/fr_fr.json", Renommage.texte("assets/shinoda_murasama/lang/fr_fr.json"));
        assertEquals("reborncombat.admin", Renommage.texte("testreborn.admin"));
        assertEquals("fr/reborn/combat/RebornCombat", Renommage.classe("fr/shinoda/murasama/ShinodaMurasama"));
        assertEquals("fr/reborn/combat/client/Anim", Renommage.classe("fr/shinoda/murasama/client/Anim"));
    }

    @Test
    void unJarDejaAuxNomsRebornNeChangePas() {
        for (String s : new String[] {"reborn:armes", "reborn-combat", "reborncombat", "fr.reborn.combat.RebornCombat", "Reborn Combat"}) {
            assertEquals(s, Renommage.texte(s));
            assertFalse(s.toLowerCase().contains("shinoda"));
        }
        assertEquals("fr/reborn/combat/Combat", Renommage.classe("fr/reborn/combat/Combat"));
    }
}
