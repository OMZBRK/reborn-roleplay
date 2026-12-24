package com.reborn.shinobicore.technique;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Les techniques du moteur de combat à côté de celles des fichiers, et la lecture des rangs. */
class AbilityRegistryTest {

    private static Ability fiche(String id, JutsuRank rang) {
        return new Ability(id, id, "ninjutsu/katon", rang, ExecutionType.PHYSICAL, MinigameType.MUDRA, Difficulty.MEDIUM,
                List.of(), List.of(), "", null, List.of(), null);
    }

    @Test
    void complement_survitAuRechargement_etSeRemplace() {
        Logger muet = Logger.getAnonymousLogger();
        muet.setLevel(Level.OFF);
        AbilityRegistry r = new AbilityRegistry(null, muet);
        r.complement(List.of(fiche("katon_boule", JutsuRank.C), fiche("commune", JutsuRank.D)));
        r.load(null);   // /sa reload vide le registre avant de relire les fichiers
        assertEquals(List.of("katon_boule", "commune"), List.copyOf(r.all().keySet()));
        assertEquals(2, r.byCategoryPrefix("ninjutsu/").size());
        assertEquals(JutsuRank.C, r.byId("KATON_BOULE").rank());

        // rang changé par le staff, technique retirée
        r.complement(List.of(fiche("katon_boule", JutsuRank.A)));
        assertEquals(JutsuRank.A, r.byId("katon_boule").rank());
        assertNull(r.byId("commune"));
    }

    @Test
    void ficheDesFichiers_passeAvantCelleDuCombat() {
        Ability fichier = fiche("commune", JutsuRank.B);
        Map<String, Ability> m = AbilityRegistry.reunir(Map.of("commune", fichier),
                Map.of("commune", fiche("commune", JutsuRank.D), "katon_boule", fiche("katon_boule", JutsuRank.C)));
        assertEquals(2, m.size());
        assertEquals(fichier, m.get("commune"));
    }

    @Test
    void rang_sEstHiden_inconnuEstE() {
        assertEquals(JutsuRank.HIDEN, JutsuRank.from("S"));
        assertEquals(JutsuRank.HIDEN, JutsuRank.from(" s "));
        assertEquals(JutsuRank.HIDEN, JutsuRank.from("Kinjutsu"));
        assertEquals(JutsuRank.B, JutsuRank.from("b"));
        assertEquals(JutsuRank.E, JutsuRank.from("genin"));
        assertEquals(JutsuRank.E, JutsuRank.from(null));
        assertNull(JutsuRank.lire("genin"));
    }
}
