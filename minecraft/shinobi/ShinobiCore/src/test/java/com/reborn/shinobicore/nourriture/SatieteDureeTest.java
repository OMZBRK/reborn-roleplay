package com.reborn.shinobicore.nourriture;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 20/12 : un repas tient 3 à 4 h de jeu actif avant « affamé », techniques comptées en part de la réserve ; /rassasier. */
class SatieteDureeTest {

    private static final double D = 1.0e-9, H = 3600;

    @Test
    void troisHeuresDeJeuActifJusquAAffame() {
        // un ramen de 60 % pris à « affamé » (15 → 75 %)
        double ramen = NourritureConfig.secondesJusqua(15 + 60, 15, NourritureConfig.PERTE_PS_DEFAUT, NourritureConfig.FACTEUR_JEU_ACTIF);
        assertTrue(ramen >= 3 * H && ramen <= 4 * H, "un ramen en jeu actif : " + ramen / H + " h");
        double s = NourritureConfig.secondesJusqua(100, 15, NourritureConfig.PERTE_PS_DEFAUT, NourritureConfig.FACTEUR_JEU_ACTIF);
        assertTrue(s > ramen, "de 100 % : plus long encore, " + s / H + " h");
        double marche = NourritureConfig.secondesJusqua(100, 15, NourritureConfig.PERTE_PS_DEFAUT, 1.0);
        assertTrue(marche > s, "en marchant seulement, plus long encore");
        double avant = NourritureConfig.secondesJusqua(100, 15, NourritureConfig.ANCIENNE_PERTE_PS, NourritureConfig.FACTEUR_JEU_ACTIF);
        assertTrue(avant < 1.5 * H, "avant le 20/12 : " + avant / H + " h");
    }

    @Test
    void lesTechniquesNeCreusentPasPlusVite() {
        // 5 % de la réserve : 0,05 % de satiété (16 % avec l'ancien 0,2 par 10 chakra)
        assertEquals(0.05, SatieteService.perteChakra(16_000, 15_200, 0, 16_000, NourritureConfig.TECHNIQUE_PAR_PCT_RESERVE_DEFAUT), 1e-9);
        // la taille de la réserve ne change rien
        assertEquals(SatieteService.perteChakra(100_000, 95_000, 0, 100_000, 0.01), SatieteService.perteChakra(16_000, 15_200, 0, 16_000, 0.01), 1e-9);
        // jeu actif et une réserve entière vidée par heure : toujours 3 h au moins de 100 % à « affamé »
        double ps = NourritureConfig.PERTE_PS_DEFAUT * NourritureConfig.FACTEUR_JEU_ACTIF + 100 * NourritureConfig.TECHNIQUE_PAR_PCT_RESERVE_DEFAUT / 3600.0;
        assertTrue(85 / ps >= 3 * H, "jeu actif + une réserve vidée par heure : " + 85 / ps / H + " h");
    }

    @Test
    void casLimitesDeLaDuree() {
        assertEquals(0, NourritureConfig.secondesJusqua(10, 15, 0.01, 1), D, "déjà affamé");
        assertEquals(Double.POSITIVE_INFINITY, NourritureConfig.secondesJusqua(100, 15, 0.01, 0), "figée");
    }

    @Test
    void configYmlEtCodeDisentLaMemeChose() {
        File f = new File("src/main/resources/config.yml");
        assertTrue(f.isFile(), f.getAbsolutePath());
        NourritureConfig k = NourritureConfig.lire(YamlConfiguration.loadConfiguration(f));
        assertEquals(NourritureConfig.PERTE_PS_DEFAUT, k.pertePs, D);
        assertEquals(NourritureConfig.TECHNIQUE_PAR_PCT_RESERVE_DEFAUT, k.techniqueParPctReserve, D);
        NourritureConfig vide = NourritureConfig.lire(new YamlConfiguration());
        assertEquals(NourritureConfig.PERTE_PS_DEFAUT, vide.pertePs, D);
        assertEquals(NourritureConfig.TECHNIQUE_PAR_PCT_RESERVE_DEFAUT, vide.techniqueParPctReserve, D);
    }

    @Test
    void unServeurQuiGardeLAncienDefautPasseAuNouveau() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("nourriture.satiete.perte-par-seconde", 0.0125);
        y.set("nourriture.satiete.technique-par-10-chakra", 0.2);
        NourritureConfig k = NourritureConfig.lire(y);
        assertEquals(NourritureConfig.PERTE_PS_DEFAUT, k.pertePs, D);
        assertEquals(NourritureConfig.TECHNIQUE_PAR_PCT_RESERVE_DEFAUT, k.techniqueParPctReserve, D, "l'ancienne clé est ignorée (unité changée)");
        y.set("nourriture.satiete.perte-par-seconde", 0.008);
        y.set("nourriture.satiete.technique-par-10-chakra", 0.15);
        k = NourritureConfig.lire(y);
        assertEquals(0.008, k.pertePs, D, "réglé à la main : gardé");
    }

    @Test
    void pourcentageDeRassasier() {
        assertEquals(75, RassasierCommand.lirePourcentage("75"), D);
        assertEquals(75, RassasierCommand.lirePourcentage("75%"), D);
        assertEquals(62.5, RassasierCommand.lirePourcentage("62,5"), D);
        assertEquals(100, RassasierCommand.lirePourcentage("250"), D);
        assertEquals(0, RassasierCommand.lirePourcentage("-3"), D);
        assertTrue(Double.isNaN(RassasierCommand.lirePourcentage("Ren")));
        assertTrue(Double.isNaN(RassasierCommand.lirePourcentage("%")));
        assertTrue(Double.isNaN(RassasierCommand.lirePourcentage("NaN")));
        assertTrue(Double.isNaN(RassasierCommand.lirePourcentage(null)));
    }
}
