package com.reborn.shinobicore.jetons;

import com.google.gson.JsonParser;
import com.reborn.shinobicore.jetons.JetonsRegles.Demande;
import com.reborn.shinobicore.jetons.JetonsRegles.Type;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class JetonsReglesTest {

    private static Demande lire(String json) { return JetonsRegles.lire(JsonParser.parseString(json).getAsJsonObject()); }

    @Test
    void unSoldeResteEntreZeroEtLeMaximum() {
        assertEquals(4, JetonsRegles.solde(1, 3));
        assertEquals(0, JetonsRegles.solde(2, -10));
        assertEquals(999, JetonsRegles.solde(998, 5));
        // l'ancien calcul débordait et effaçait le solde
        assertEquals(999, JetonsRegles.solde(1, Integer.MAX_VALUE));
        assertEquals(0, JetonsRegles.solde(1, Integer.MIN_VALUE));
        assertEquals(999, JetonsRegles.solde(999, Long.MAX_VALUE));
        // un solde d'avant la limite : donner n'en retire pas, reprendre en retire ce qu'il faut
        assertEquals(5000, JetonsRegles.solde(5000, 1));
        assertEquals(4999, JetonsRegles.solde(5000, -1));
    }

    @Test
    void uneDemandeValideEstLue() {
        Demande d = lire("{\"type\":\"technique\",\"n\":3,\"motif\":\"  event\\n§cdu soir \"}");
        assertNull(d.refus());
        assertEquals(Type.TECHNIQUE, d.type());
        assertEquals(3, d.n());
        assertEquals("event cdu soir", d.motif());
        assertNull(lire("{\"type\":\"stats\",\"n\":10}").refus());
    }

    @Test
    void uneQuantiteFausseEstRefusee() {
        for (String n : new String[] {"0", "-1", "11", "2.5", "\"3\"", "null", "true", "[]", "1e40"})
            assertNotNull(lire("{\"type\":\"technique\",\"n\":" + n + "}").refus(), n);
        assertNotNull(lire("{\"type\":\"technique\"}").refus());
    }

    @Test
    void unTypeInconnuEstRefuse() {
        for (String t : new String[] {"\"ryo\"", "\"\"", "null", "{}"})
            assertNotNull(lire("{\"type\":" + t + ",\"n\":1}").refus(), t);
    }

    @Test
    void leMotifEstCoupeEtLeDetailDitTout() {
        assertEquals(JetonsRegles.MOTIF_MAX, JetonsRegles.motif("a".repeat(500)).length());
        assertEquals("+3 · technique · 1 → 4 · motif : event", JetonsRegles.detail(Type.TECHNIQUE, 1, 4, "event"));
        assertEquals("-2 · stats · 5 → 3", JetonsRegles.detail(Type.STATS, 5, 3, ""));
        assertEquals("1 jeton de technique", Type.TECHNIQUE.compte(1));
        assertEquals("3 jetons de réinitialisation des stats", Type.STATS.compte(3));
    }
}
