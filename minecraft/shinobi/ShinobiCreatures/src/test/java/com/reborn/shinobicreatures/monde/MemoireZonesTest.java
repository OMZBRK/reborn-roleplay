package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.regles.Apparition;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.ZoneInterdite;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoireZonesTest {

    private static final Case ZONE = new Case("world", 0, 0);
    private static final int MIN = MemoireZones.TICKS_PAR_MINUTE;
    private static final Apparition SANGLIER = new Apparition("sanglier", 1, Apparition.Habitat.SURFACE, 1, 3, 10);

    private double hasard = 0.5;
    private final MemoireZones zones = new MemoireZones(() -> hasard, 0);

    private Regles regles(boolean pause, List<String> mondes, Apparition... forets) {
        return new Regles(1, 0, "", pause, 6, 60, mondes, List.<ZoneInterdite>of(),
                Map.of(GroupeBiomes.FORETS, List.of(forets)));
    }

    @Test
    void premiereEcheanceAuHasardDepuisLeDemarrage() {
        assertTrue(zones.aVoir(ZONE, 0));   // jamais vue
        assertEquals(5 * MIN, zones.suivi(ZONE, SANGLIER, 0).pretA());
        hasard = 0.99;
        assertTrue(zones.suivi(new Case("world", 1, 0), SANGLIER, 0).pretA() < 10 * MIN);
    }

    @Test
    void uneDecimaleEstUneChance() {
        hasard = 0.29;
        assertEquals(3, zones.aPoser(zones.suivi(ZONE, SANGLIER, 0), 2.3));
        hasard = 0.31;
        assertEquals(2, zones.aPoser(zones.suivi(new Case("world", 1, 0), SANGLIER, 0), 2.3));
        assertEquals(0, zones.aPoser(zones.suivi(new Case("world", 2, 0), SANGLIER, 0), 0.2));
    }

    @Test
    void unTirageNonPoseNEstPasRefait() {
        hasard = 0.5;
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        assertEquals(0, zones.aPoser(s, 0.2));
        hasard = 0;   // un nouveau tirage gagnerait
        assertEquals(0, zones.aPoser(s, 0.2));
        zones.servie(s, 0);
        assertEquals(1, zones.aPoser(s, 0.2));
    }

    /** Serveur plein pendant des heures : le tirage suit quand même les échéances, donc les réglages du moment. */
    @Test
    void unTirageImpossibleASuivreEstRefaitALEcheanceSuivante() {
        hasard = 0;
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        assertEquals(1, zones.aPoser(s, 0.2));
        hasard = 0.5;   // un nouveau tirage perdrait
        for (int essai = 1; essai < 20; essai++) {   // toutes les trente secondes
            zones.remise(s, essai * 600L, 600);
            assertEquals(1, zones.aPoser(s, 0.2));
        }
        zones.remise(s, 20 * 600L, 600);   // dix minutes
        assertEquals(0, zones.aPoser(s, 0.2));
    }

    @Test
    void zoneVideeAttendLeRepeuplement() {
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        assertEquals(1, zones.aPoser(s, 1));
        zones.pose(s, 1, 2);
        assertEquals(0, zones.aPoser(s, 1));
        zones.servie(s, 100);
        assertEquals(0, zones.aPoser(s, 1));   // le groupe est encore là
        zones.partie(ZONE, "sanglier", 1, 9000);
        assertEquals(100 + 10 * MIN, s.pretA());   // il en reste un
        zones.partie(ZONE, "sanglier", 1, 11_000);
        assertEquals(11_000 + 10 * MIN, s.pretA());
        zones.partie(ZONE, "sanglier", 1, 99_000);   // déjà parti : sans effet
        assertEquals(11_000 + 10 * MIN, s.pretA());
        assertEquals(1, zones.aPoser(s, 1));
    }

    @Test
    void lesGroupesEnTropSontCeuxDuTirageDeLEcheance() {
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        for (int g = 1; g <= 3; g++) zones.pose(s, g, 1);
        hasard = 0.1;
        assertEquals(2, zones.enTrop(s, 0.2));   // le tirage en veut un
        assertEquals(0, zones.aPoser(s, 0.2));
        hasard = 0.9;
        assertEquals(2, zones.enTrop(s, 0.2));   // pas refait tant qu'il n'est pas suivi
        zones.servie(s, 0);
        assertEquals(3, zones.enTrop(s, 0.2));   // le suivant n'en veut aucun
        zones.servie(s, 0);
        assertEquals(0, zones.enTrop(s, 5));
        assertEquals(2, zones.aPoser(s, 5));
    }

    /**
     * « Rare » veut dire une zone sur cinq, au bout de dix minutes comme de six heures. Un tirage qui ne ferait
     * qu'ajouter remplirait toutes les zones occupées en deux heures.
     */
    @Test
    void rareResteRareApresSixHeures() {
        Random des = new Random(26);
        MemoireZones m = new MemoireZones(des::nextDouble, 0);
        Apparition loup = new Apparition("loup_blanc", 0.2, Apparition.Habitat.SURFACE, 1, 1, 10);
        int n = 2000, groupe = 0;
        List<List<Integer>> presents = new ArrayList<>();
        for (int i = 0; i < n; i++) presents.add(new ArrayList<>());
        for (int minute = 0; minute <= 6 * 60; minute++) {
            long t = (long) minute * MIN;
            for (int i = 0; i < n; i++) {
                Case zone = new Case("world", i, 0);
                MemoireZones.Suivi s = m.suivi(zone, loup, t);
                if (s.pretA() > t) continue;
                List<Integer> ici = presents.get(i);
                int enTrop = m.enTrop(s, 0.2);
                for (int k = 0; k < enTrop; k++) m.partie(zone, "loup_blanc", ici.removeLast(), t);
                while (enTrop == 0 && m.aPoser(s, 0.2) > 0) {
                    ici.add(++groupe);
                    m.pose(s, groupe, 1);
                }
                m.servie(s, t);
            }
            if (minute < 10) continue;   // la première échéance de chaque zone est étalée sur dix minutes
            double moyenne = presents.stream().mapToInt(List::size).sum() / (double) n;
            assertEquals(0.2, moyenne, 0.05, "à la minute " + minute);
        }
    }

    @Test
    void enregistrerUnReglageNeReveilleRien() {
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        zones.servie(s, 1000);
        zones.ranger(ZONE, s.pretA(), 1000);
        Apparition commun = new Apparition("sanglier", 3, Apparition.Habitat.SURFACE, 1, 3, 1);
        Apparitions.changement(zones, regles(false, List.of("world"), SANGLIER), regles(false, List.of("world"), commun), 2000);
        assertFalse(zones.aVoir(ZONE, 2000));
        assertEquals(1000 + 10 * MIN, zones.suivi(ZONE, commun, 2000).pretA());
    }

    @Test
    void finDePauseNouvelleEcheanceAuHasard() {
        MemoireZones.Suivi s = zones.suivi(ZONE, SANGLIER, 0);
        zones.ranger(ZONE, s.pretA(), 0);
        long t = 100 * MIN;   // la pause a duré : toutes les zones seraient prêtes d'un coup
        Apparitions.changement(zones, regles(true, List.of("world"), SANGLIER), regles(false, List.of("world"), SANGLIER), t);
        assertEquals(t + 5 * MIN, s.pretA());
        assertEquals(t + 5 * MIN, zones.suivi(new Case("world", 9, 9), SANGLIER, t).pretA());
    }

    @Test
    void mondeAutorisePeuAPeu() {
        zones.ranger(ZONE, Long.MAX_VALUE, 0);
        long t = 100 * MIN;
        Apparitions.changement(zones, regles(false, List.of(), SANGLIER), regles(false, List.of("world"), SANGLIER), t);
        assertTrue(zones.aVoir(ZONE, t));
        assertEquals(t + 5 * MIN, zones.suivi(ZONE, SANGLIER, t).pretA());
        assertEquals(5 * MIN, zones.suivi(new Case("ancien", 0, 0), SANGLIER, t).pretA());
    }

    @Test
    void especeAjouteePeuAPeu() {
        long t = 100 * MIN;
        Apparition loup = new Apparition("loup_blanc", 1, Apparition.Habitat.SURFACE, 1, 3, 20);
        Apparitions.changement(zones, regles(false, List.of("world"), SANGLIER),
                regles(false, List.of("world"), SANGLIER, loup), t);
        assertEquals(t + 10 * MIN, zones.suivi(ZONE, loup, t).pretA());
        assertEquals(5 * MIN, zones.suivi(ZONE, SANGLIER, t).pretA());
    }

    @Test
    void laMemoireEstBornee() {
        long t = 60 * MIN;
        for (int i = 0; i < 25_000; i++) {
            Case c = new Case("world", i, 0);
            MemoireZones.Suivi s = zones.suivi(c, SANGLIER, t);
            zones.ranger(c, s.pretA(), t);
        }
        assertTrue(zones.zones() <= 20_000, String.valueOf(zones.zones()));
    }
}
