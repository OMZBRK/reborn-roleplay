package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Issue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReglesTest {

    @Test
    void natureLueDansLIdentifiant() {
        assertEquals("katon", Regles.nature("katon_boule"));
        assertEquals("raiton", Regles.nature("raiton_chaine"));
        assertEquals("raiton", Regles.nature("kaminari_panthere"), "la foudre noire demande l'affinité Raiton");
        assertNull(Regles.nature("div_flux"));
        assertNull(Regles.nature("tanto_x1"));
        assertNull(Regles.nature("katonnerre"));
        assertNull(Regles.nature(null));
    }

    @Test
    void techniqueEstCeQuiFrappeEnChakra() {
        for (String id : List.of("doton_pics", "div_ultime", "clan_uchiha_boule", "clan_uchiha_flamme", "clan_uchiha_fin", "corbeau_feu")) assertTrue(Regles.technique(id), id);
        for (String id : List.of("poing_x4", "ken_lune", "juken_64", "corbeau_air_p", "clan_uchiha_copie")) assertFalse(Regles.technique(id), id);
        assertFalse(Regles.technique(null));
    }

    @Test
    void lesFeuxUchihaSontDuKatonSansSApprendre() {
        assertEquals("katon", Regles.natureDuCoup("clan_uchiha_boule"));
        assertEquals("katon", Regles.natureDuCoup("corbeau_feu"));
        assertNull(Regles.nature("clan_uchiha_boule"), "ni parchemin, ni affinité");
        assertEquals("suiton", Regles.natureDuCoup("suiton_canon"));
        assertNull(Regles.natureDuCoup("juken_64"));
        assertNull(Regles.natureDuCoup(null));
    }

    @Test
    void lePlusLongDebutGagne() {
        assertEquals("jk/u_", Regles.debut(List.of("jk/", "jk/u_"), "jk/u_boule"));
        assertEquals("jk/", Regles.debut(List.of("jk/", "jk/u_"), "jk/x1"));
        assertNull(Regles.debut(List.of("jk/"), "poing/x1"));
        assertNull(Regles.debut(List.of("jk/"), null));
    }

    @Test
    void unCoupPorteQuandLeMoteurLAccepte() {
        assertTrue(Regles.porte(Issue.TOUCHE, true));
        assertFalse(Regles.porte(Issue.TOUCHE, false), "technique gardée");
        assertTrue(Regles.porte(Issue.KO, false));
        assertFalse(Regles.porte(Issue.SANS_EFFET, true));
        assertFalse(Regles.porte(Issue.REFUSE, false));
    }

    @Test
    void lesCoutsDuPnjTiennentDansSaJauge() {
        assertEquals(13, Regles.coutPnj(2000));
        assertEquals(75, Regles.coutPnj(12000));
        assertEquals(94, Regles.coutPnj(15000));
        assertEquals(100, Regles.coutPnj(50000));
        assertEquals(0, Regles.coutPnj(0));
    }

    @Test
    void poingsJambesEtJukenSontDesMains() {
        assertEquals(Action.COUP_ARME, Regles.coup(1));
        assertEquals(Action.COUP_ARME, Regles.coup(2));
        assertEquals(Action.COUP_MAINS, Regles.coup(3));
        assertEquals(Action.COUP_MAINS, Regles.coup(4));
        assertEquals(Action.COUP_ARME, Regles.coup(5));
        assertEquals(Action.COUP_ARME, Regles.coup(6));
        assertEquals(Action.COUP_ARME, Regles.coup(7), "les os servent de lames");
        assertEquals(Action.COUP_ARME, Regles.coup(8));
        assertEquals(Action.COUP_ARME, Regles.coup(9), "l'épée lourde");
        assertEquals(Action.COUP_MAINS, Regles.coup(10), "le Juken frappe de la paume");
        assertEquals(Action.COUP_ARME, Regles.coup(11), "un style inconnu suit la règle la plus stricte");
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
        assertEquals("Style Shikotsumyaku réservé au clan Kaguya.", Regles.reserve("Style Shikotsumyaku réservé", List.of("Kaguya")));
        assertEquals("Technique réservée aux clans A, B et C.", Regles.reserve("Technique réservée", List.of("A", "B", "C")));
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
    void lesCoupsGratuitsDuSabreNeSontPasPayants() {
        for (String id : List.of("ken_lune", "ken_hfaille", "ken_hrempart", "tai_singe", "juken_64_rafale")) assertTrue(Regles.payante(id), id);
        for (String id : List.of("ken_h1", "ken_hcrit", "ken_hbalaye", "ken_x6b", "ken_aura", "poing_x1", "juken_lions")) assertFalse(Regles.payante(id), id);
        assertFalse(Regles.payante(null));
        assertTrue(Regles.aura("tai_aura"));
        assertFalse(Regles.aura("ken_lune") || Regles.aura(null));
        assertEquals("kaminari", Regles.famille("kaminari_percee"));
        assertEquals("", Regles.famille("saut"));
        assertEquals("", Regles.famille(null));
        assertEquals(320, Regles.points(2));
        assertEquals(0, Regles.points(-1));
    }

    @Test
    void uneLongueDescriptionSArreteEntreDeuxPhrases() {
        String phrase = "a".repeat(140) + ".", longue = String.join(" ", phrase, phrase, phrase);
        assertEquals(phrase + " " + phrase, Regles.resume(longue));
        assertEquals("Courte.", Regles.resume("Courte."));
        assertEquals("b".repeat(400), Regles.resume("b".repeat(400)), "sans phrase finie, rien à couper ici");
        assertNull(Regles.resume(null));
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
