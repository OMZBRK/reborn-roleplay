package fr.reborn.hud.audit;

import fr.reborn.hud.meteo.MeteoClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PerfCalculTest {

    private static List<String> noms(String spec) {
        return PerfCalcul.lire(spec).stream().map(PerfCalcul.Cas::nom).toList();
    }

    @Test
    void lesCasesSontLuesDansLOrdre() {
        List<PerfCalcul.Cas> c = PerfCalcul.lire("rien, lumiere,rien:tempete,LUMIERE:tempete,cochons12,creatures30,rien");
        assertEquals(7, c.size());
        assertTrue(c.get(0).repere());
        assertTrue(c.get(1).lumiere());
        assertEquals(MeteoClient.TEMPETE, c.get(2).meteo());
        assertEquals(0.75f, c.get(2).intensite());
        assertTrue(!c.get(2).repere() && !c.get(2).lumiere());
        assertTrue(c.get(3).lumiere());
        assertEquals("lumiere-tempete", c.get(3).fichier());
        assertEquals(12, c.get(4).cochons());
        assertEquals(30, c.get(5).creatures());
    }

    @Test
    void chaqueLumiereASaCase() {
        List<PerfCalcul.Cas> c = PerfCalcul.lire("rien,lumiere,complete:pluie,cinema+cochons12:blizzard100,rien");
        assertEquals(List.of(0, 1, 2, 3, 0), c.stream().map(PerfCalcul.Cas::niveau).toList());
        assertTrue(c.get(2).lumiere() && c.get(3).lumiere() && !c.get(4).lumiere());
        assertEquals(MeteoClient.PLUIE, c.get(2).meteo());
        assertEquals(12, c.get(3).cochons());
        assertEquals("complete-pluie", c.get(2).fichier());
        assertTrue(!PerfCalcul.lire("complete").get(1).repere());
    }

    @Test
    void uneCaseRienOuvreEtFermeToujours() {
        assertEquals(List.of("rien", "lumiere", "rien"), noms("lumiere"));
        assertEquals(List.of("rien", "rien"), noms("rien"));
        assertEquals(List.of("rien", "rien"), noms(" "));
        assertEquals(List.of("rien", "rien:pluie", "rien"), noms("rien,rien:pluie"), "sous la pluie, ce n'est pas un repère");
    }

    @Test
    void lesChosesSeMelangentEtLaMeteoADesForces() {
        PerfCalcul.Cas c = PerfCalcul.lire("lumiere+cochons:pluie40").get(1);
        assertTrue(c.lumiere());
        assertEquals(30, c.cochons());
        assertEquals(MeteoClient.PLUIE, c.meteo());
        assertEquals(0.4f, c.intensite());
        assertEquals(1f, PerfCalcul.lire("rien:brume900").get(1).intensite());
    }

    @Test
    void unMotInconnuEstRefuse() {
        assertThrows(IllegalArgumentException.class, () -> PerfCalcul.lire("lumieres"));
        assertThrows(IllegalArgumentException.class, () -> PerfCalcul.lire("rien:neige"));
        assertThrows(IllegalArgumentException.class, () -> PerfCalcul.lire("rien:"));
    }

    @Test
    void laChauffeAttendLesPlusLonguesVolutes() {
        List<PerfCalcul.Cas> c = PerfCalcul.lire("rien,lumiere,rien:brume,rien:pluie,lumiere:tempete,rien");
        assertEquals(120, PerfCalcul.chauffe(null, c.get(0)));
        assertEquals(120, PerfCalcul.chauffe(c.get(0), c.get(1)), "temps clair : rien à attendre de plus");
        assertEquals(440, PerfCalcul.chauffe(c.get(1), c.get(2)), "la brume se remplit");
        assertEquals(440, PerfCalcul.chauffe(c.get(2), c.get(3)), "la brume d'avant se vide");
        assertEquals(270, PerfCalcul.chauffe(c.get(3), c.get(4)));
        assertEquals(270, PerfCalcul.chauffe(c.get(4), c.get(5)));
        assertEquals(440, PerfCalcul.chauffe(null, PerfCalcul.lire("rien:blizzard").get(1)));
    }

    @Test
    void leBilanCompteLesImagesLentes() {
        long[] d = new long[1000];
        for (int i = 0; i < 200; i++) d[i] = 10_000_000L;   // 10 ms
        d[50] = 30_000_000L;
        d[120] = 50_000_000L;
        long[] avant = d.clone();
        PerfCalcul.Bilan b = PerfCalcul.bilan(d, 200);
        assertArrayEquals(avant, d, "le tableau de mesure n'est pas trié sur place");
        assertEquals(200, b.images());
        assertEquals((198 * 10 + 30 + 50) / 200.0, b.moyenneMs(), 1e-9);
        assertEquals(40.0, b.lentesMs(), 1e-9, "1 % de 200 images : les deux plus lentes");
        assertEquals(25.0, b.lentesIps(), 1e-9);
        assertEquals(50.0, b.pireMs(), 1e-9);
        assertEquals(50.0, PerfCalcul.bilan(d, 130).lentesMs(), 1e-9, "moins de 200 images : la plus lente seule");
    }

    @Test
    void sansImageRienNEstInvente() {
        assertEquals(0, PerfCalcul.bilan(new long[4], 0).images());
        assertEquals(0.0, PerfCalcul.ips(0));
    }

    @Test
    void lEcartSeCompteSurLaPlusCourte() {
        assertEquals(5.0, PerfCalcul.ecart(10.0, 10.5), 1e-9);
        assertEquals(5.0, PerfCalcul.ecart(10.5, 10.0), 1e-9);
        assertEquals(100.0, PerfCalcul.ecart(0, 10));
    }
}
