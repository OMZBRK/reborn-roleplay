package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService.Action;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReglesTest {

    @Test
    void natureLueDansLIdentifiant() {
        assertEquals("katon", Regles.nature("katon_boule"));
        assertEquals("raiton", Regles.nature("raiton_chaine"));
        assertNull(Regles.nature("div_flux"));
        assertNull(Regles.nature("tanto_x1"));
        assertNull(Regles.nature("katonnerre"));
        assertNull(Regles.nature(null));
    }

    @Test
    void techniqueEstCeQuiCouteDuChakra() {
        assertTrue(Regles.technique("doton_pics"));
        assertTrue(Regles.technique("div_ultime"));
        assertFalse(Regles.technique("poing_x4"));
        assertFalse(Regles.technique(null));
    }

    @Test
    void poingsEtJambesSontDesMains() {
        assertEquals(Action.COUP_ARME, Regles.coup(1));
        assertEquals(Action.COUP_ARME, Regles.coup(2));
        assertEquals(Action.COUP_MAINS, Regles.coup(3));
        assertEquals(Action.COUP_MAINS, Regles.coup(4));
        assertEquals(Action.COUP_ARME, Regles.coup(5));
        assertEquals(Action.COUP_ARME, Regles.coup(6));
        assertEquals(Action.COUP_ARME, Regles.coup(7), "les os servent de lames");
        assertEquals(Action.COUP_ARME, Regles.coup(8), "un style inconnu suit la règle la plus stricte");
        assertFalse(Regles.arme(0));
    }

    @Test
    void unStyleReserveNAccepteQueSesClans() {
        assertTrue(Regles.clanPermis(List.of("Kaguya"), " kaguyà "));
        assertFalse(Regles.clanPermis(List.of("Kaguya"), "Uchiha"));
        assertFalse(Regles.clanPermis(List.of("Kaguya"), null));
        assertFalse(Regles.clanPermis(List.of("Kaguya", ""), ""), "sans clan, une ligne vide n'ouvre rien");
        assertTrue(Regles.clanPermis(List.of(), null), "liste vide : ouvert à tous");
        assertEquals("chaines", Regles.cle("Chaînes"));
        assertEquals("Style Shikotsumyaku réservé au clan Kaguya.", Regles.reserve("Shikotsumyaku", List.of("Kaguya")));
        assertEquals("Style X réservé aux clans A, B et C.", Regles.reserve("X", List.of("A", "B", "C")));
    }

    @Test
    void unClanEcritSansCrochetsResteUnClan() {
        assertEquals(List.of("Inuzuka"), Regles.clans("Inuzuka"));
        assertEquals(List.of("Kaguya", "Inuzuka"), Regles.clans(" Kaguya , Inuzuka"));
        assertEquals(List.of("Kaguya"), Regles.clans(List.of("Kaguya", " ")));
        assertEquals(List.of(), Regles.clans(null));
        assertEquals(List.of(), Regles.clans(List.of()), "crochets vides : ouvert à tous");
    }

    @Test
    void unSeulMessageQuandLeChakraManque() {
        // Le mod compare un octet (demi-points de jauge) au double du coût en part de réserve.
        assertFalse(Regles.modAccepte(12.4f, 13));
        assertTrue(Regles.modAccepte(12.8f, 13), "arrondi à 13 : le mod dit oui, le serveur doit parler");
        assertTrue(Regles.modAccepte(100f, 0));
        assertFalse(Regles.modAccepte(100f, 127));
    }

    @Test
    void identifiantCourtEtSimple() {
        assertTrue(Regles.idValide("katon_grande_boule"));
        assertFalse(Regles.idValide(""));
        assertFalse(Regles.idValide("Katon"));
        assertFalse(Regles.idValide("a\nb"));
        assertFalse(Regles.idValide("a".repeat(49)));
    }

    @Test
    void jaugeEnPartDeLaReserve() {
        assertEquals(50f, Regles.pourcent(8000, 16000));
        assertEquals(100f, Regles.pourcent(20000, 16000));
        assertEquals(0f, Regles.pourcent(-5, 16000));
        assertEquals(0f, Regles.pourcent(10, 0));
    }

    @Test
    void coutArrondiAuDessusPourNeJamaisPromettreTrop() {
        assertEquals(13, Regles.coutPourcent(2000, 16000));     // 12,5 %
        assertEquals(25, Regles.coutPourcent(4000, 16000));     // juste : pas de 26
        assertEquals(0, Regles.coutPourcent(0, 16000));
        assertEquals(1, Regles.coutPourcent(1, 16000));
        assertEquals(127, Regles.coutPourcent(35000, 16000));   // au-delà de la réserve, tient dans un octet
    }

    /** 23/12/2026 : attaqué à mains nues, un joueur ne pouvait plus jamais sortir son arme. */
    @Test
    void etourdiAMainsNuesOnPeutSortirSonArme() {
        assertTrue(Regles.peutChangerDeStyle(0, false, true));
        assertTrue(Regles.peutChangerDeStyle(1, false, false));
        assertFalse(Regles.peutChangerDeStyle(1, false, true), "étourdi une arme en main : la récupération serait gratuite");
        assertFalse(Regles.peutChangerDeStyle(0, true, false), "en plein geste");
        assertFalse(Regles.peutChangerDeStyle(0, true, true));
    }
}
