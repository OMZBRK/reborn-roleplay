package com.reborn.shinobicore.combat;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Issue;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.chakra.ChakraPool;
import com.reborn.shinobicore.character.ChakraAffinity;
import com.reborn.shinobicore.ko.injury.DamageOrigin;
import com.reborn.shinobicore.medic.yeux.Oeil;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CombatReglesTest {

    @Test
    void chaqueActionPoseUneQuestionDifferenteALaMatrice() {
        Set<Capacite> vues = EnumSet.noneOf(Capacite.class);
        for (Action a : Action.values()) assertTrue(vues.add(CombatRegles.capacite(a)), a + " double");
        assertEquals(Capacite.FRAPPER_MAINS, CombatRegles.capacite(Action.COUP_MAINS));
        assertEquals(Capacite.FRAPPER_ARME, CombatRegles.capacite(Action.COUP_ARME));
    }

    @Test
    void laGardeResteSeulePermisePendantLEtourdiDuMoteur() {
        assertTrue(CombatRegles.toleree(Action.GARDE, "controle.ETOURDI", true));
        assertFalse(CombatRegles.toleree(Action.GARDE, "controle.ETOURDI", false), "étourdi d'une technique Reborn");
        assertFalse(CombatRegles.toleree(Action.COUP_ARME, "controle.ETOURDI", true));
        assertFalse(CombatRegles.toleree(Action.GARDE, "vital.A_TERRE", true));
        assertFalse(CombatRegles.toleree(Action.GARDE, null, true));
    }

    @Test
    void leCoutSuitLaReductionDeControle() {
        assertEquals(2000, CombatRegles.cout(2000, 0), 1e-9);
        assertEquals(1700, CombatRegles.cout(2000, 0.15), 1e-9);
        assertEquals(0, CombatRegles.cout(2000, 3), 1e-9);
        assertEquals(0, CombatRegles.cout(-5, 0), 1e-9);
        assertEquals(0, CombatRegles.cout(Double.NaN, 0), 1e-9);
    }

    @Test
    void payerNeVideJamaisLaReserve() {
        assertTrue(CombatRegles.peutPayer(2001, 2000));
        assertFalse(CombatRegles.peutPayer(2000, 2000), "une réserve à zéro serait un KO d'épuisement");
        assertFalse(CombatRegles.peutPayer(10, 2000));
        assertTrue(CombatRegles.peutPayer(0, 0));
    }

    private static boolean sharingan(Oeil oeil, boolean clan, String natif) {
        return CombatRegles.oeilOuvre(oeil, 25, "sharingan", clan, natif);
    }

    @Test
    void leSharinganDemandeUnOeilQuiVoit_duClanOuGreffe() {
        Oeil sien = Oeil.intact("sharingan"), ordinaire = Oeil.intact("normal");
        assertTrue(sharingan(sien, true, "sharingan"), "Uchiha");
        assertTrue(sharingan(sien, false, "normal"), "greffé");
        assertFalse(sharingan(ordinaire, false, "normal"), "ni clan ni greffe");
        assertFalse(sharingan(Oeil.intact("byakugan"), false, "byakugan"), "Hyūga");
        assertFalse(sharingan(sien.retire(), true, "sharingan"), "orbite vide");
        assertFalse(sharingan(new Oeil("sharingan", Oeil.Etat.NORMAL, 24), true, "sharingan"), "crevé");
        assertFalse(sharingan(ordinaire, true, "sharingan"), "yeux ordinaires reçus à la place des siens");
        assertTrue(sharingan(ordinaire, true, "normal"), "clan ajouté dans config.yml, sans œil à lui dans la chirurgie");
    }

    @Test
    void leStadeVientDeLaFiche_borneATroisTomoe() {
        assertEquals(0, CombatRegles.stade(true, 0, false), "pas encore éveillé");
        assertEquals(2, CombatRegles.stade(true, 2, false));
        assertEquals(3, CombatRegles.stade(true, 9, false));
        assertEquals(0, CombatRegles.stade(false, 3, false), "le stade seul n'ouvre rien");
        assertEquals(1, CombatRegles.stade(false, 3, true), "staff, pour essayer");
        assertEquals(1, CombatRegles.stade(true, 0, true));
        assertEquals(3, CombatRegles.stade(true, 3, true));
    }

    @Test
    void laRechargeRendUnePartDeLaReserveParSeconde() {
        assertEquals(304, CombatRegles.recharge(16000, 1000, 0, 0.38, 0.05, 1), 1e-9);
        assertEquals(380, CombatRegles.recharge(16000, 1000, 0, 0.38, 0.05, 1.25), 1e-9, "thé vert");
        assertEquals(100, CombatRegles.recharge(16000, 15900, 0, 0.38, 0.05, 1), 1e-9, "jamais plus que le plein");
        assertEquals(0, CombatRegles.recharge(16000, 16000, 0, 0.38, 0.05, 1), 1e-9);
        assertEquals(0, CombatRegles.recharge(16000, 0, 0, -1, 0.05, 1), 1e-9, "un réglage négatif ne vide rien");
        assertEquals(0, CombatRegles.recharge(0, 0, 0, 0.38, 0.05, 1), 1e-9);
    }

    /** La dette se rembourse d'abord, puis la réserve se remplit, sans dépasser. */
    @Test
    void laRechargeRembourseLaDette() {
        ChakraPool reserve = new ChakraPool(16000);
        reserve.overdraw(16500);
        int ticks = 0;
        while (reserve.inDeficit() || reserve.current() < reserve.max()) {
            reserve.regen(CombatRegles.recharge(reserve.max(), reserve.current(), reserve.debt(), 0.38, 0.05, 1));
            assertTrue(!reserve.inDeficit() || reserve.current() == 0, "rien dans la réserve avant la fin de la dette");
            assertTrue(++ticks < 100, "la recharge n'aboutit pas");
        }
        assertEquals(55, ticks, "16 500 points à 304 par tick");
        assertEquals(16000, reserve.current(), 1e-9);
    }

    @Test
    void laFinDUnComboNAchevePas() {
        assertFalse(CombatRegles.achevable(10_000, 10_000, 1500));
        assertFalse(CombatRegles.achevable(10_000, 11_499, 1500));
        assertTrue(CombatRegles.achevable(10_000, 11_500, 1500));
        assertTrue(CombatRegles.achevable(10_000, 10_000, 0), "0 = comme avant");
        assertTrue(CombatRegles.achevable(10_000, 10_000, -5));
    }

    @Test
    void laBlessureSuitLArmeOuLaNature() {
        assertEquals(DamageOrigin.KENJUTSU, CombatRegles.origine(true, ChakraAffinity.NONE));
        assertEquals(DamageOrigin.TAIJUTSU, CombatRegles.origine(false, null));
        assertEquals(DamageOrigin.KATON, CombatRegles.origine(true, ChakraAffinity.KATON));
        assertEquals(DamageOrigin.FUUTON, CombatRegles.origine(false, ChakraAffinity.FUTON));
    }

    @Test
    void unCoupPorteSeulementSIlTouche() {
        assertTrue(Issue.TOUCHE.porte());
        assertTrue(Issue.KO.porte());
        assertFalse(Issue.SANS_EFFET.porte());
        assertFalse(Issue.REFUSE.porte());
    }
}
