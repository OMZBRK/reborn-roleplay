package com.reborn.shinobicore.inventory;

import com.reborn.shinobicore.inventory.FauxObjets.Objet;
import com.reborn.shinobicore.inventory.FauxObjets.Porteur;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emplacement Armure : aucun objet perdu ni dupliqué, quoi qu'on clique. */
class ArmureTest {

    private final InventoryManager im = new InventoryManager(null);

    private static Objet madara() { return new Objet("armure_madara", 1, 1); }
    private static Objet hashirama() { return new Objet("armure_hashirama", 1, 1); }

    @Test void enfilerVideLaCase() {
        Porteur p = new Porteur(BagTier.NONE);
        p.barre[3] = madara();
        assertTrue(im.equipArmure(p.joueur, p.sac, "H3"));
        assertNull(p.barre[3]);
        assertEquals(madara(), p.porte(CosmeticSlot.ARMURE));
        assertFalse(im.equipArmure(p.joueur, p.sac, "H3"), "second clic : la case est vide");
        assertEquals(Map.of("armure_madara", 1), p.compte());
    }

    @Test void echangerAvecSacochePleine() {
        Porteur p = plein(BagTier.SACOCHE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        p.barre[0] = hashirama();
        Map<String, Integer> avant = p.compte();
        assertTrue(im.equipArmure(p.joueur, p.sac, "H0"));
        assertEquals(hashirama(), p.porte(CosmeticSlot.ARMURE));
        assertEquals(madara(), p.barre[0], "l'ancienne prend la case libérée");
        assertTrue(p.sol.isEmpty());
        assertEquals(avant, p.compte());
    }

    @Test void retirerAvecSacochePleineEstRefuse() {
        Porteur p = plein(BagTier.SACOCHE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        assertFalse(im.unequipArmure(p.joueur, p.sac, null));
        assertFalse(im.unequipArmure(p.joueur, p.sac, "B0"), "lâchée sur une case prise");
        assertEquals(madara(), p.porte(CosmeticSlot.ARMURE));
        assertTrue(p.sol.isEmpty());
    }

    @Test void retirerVersLaCaseVisee() {
        Porteur p = new Porteur(BagTier.SACOCHE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        assertTrue(im.unequipArmure(p.joueur, p.sac, "B2"));
        assertEquals(madara(), p.sac.getStorage(2));
        assertNull(p.porte(CosmeticSlot.ARMURE));
        assertFalse(im.unequipArmure(p.joueur, p.sac, "B2"), "répété : plus rien à retirer");
        assertEquals(Map.of("armure_madara", 1), p.compte());
    }

    @Test void lacherLArmureSurUneAutreEchange() {
        Porteur p = plein(BagTier.SACOCHE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        p.sac.setStorage(1, hashirama());
        assertTrue(im.unequipArmure(p.joueur, p.sac, "B1"));
        assertEquals(hashirama(), p.porte(CosmeticSlot.ARMURE));
        assertEquals(madara(), p.sac.getStorage(1));
    }

    @Test void caseInconnueRetireQuandMemeDansUneCaseLibre() {
        Porteur p = new Porteur(BagTier.NONE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        assertTrue(im.unequipArmure(p.joueur, p.sac, "B4"), "le sac a été retiré entre-temps");
        assertEquals(Map.of("armure_madara", 1), p.compte());
        assertTrue(p.sol.isEmpty());
    }

    @Test void pileDArmures() {
        Porteur p = plein(BagTier.NONE);
        p.barre[0] = new Objet("armure_madara", 5, 64);
        assertTrue(im.equipArmure(p.joueur, p.sac, "H0"), "rien à rendre : une seule quitte la pile");
        assertEquals(4, p.barre[0].getAmount());
        assertEquals(1, p.porte(CosmeticSlot.ARMURE).getAmount());
        p.sac.equipped().put(CosmeticSlot.ARMURE, hashirama());
        assertFalse(im.equipArmure(p.joueur, p.sac, "H0"), "pas de case pour l'ancienne");
        assertEquals(4, p.barre[0].getAmount());
        assertEquals(hashirama(), p.porte(CosmeticSlot.ARMURE));
        assertTrue(p.sol.isEmpty());
    }

    @Test void seuleUneArmureVaDansLEmplacementEtNullePartAilleurs() {
        Porteur p = new Porteur(BagTier.NONE);
        p.barre[0] = new Objet("katana_classique", 1, 1);
        p.barre[1] = madara();
        assertFalse(im.equipArmure(p.joueur, p.sac, "H0"));
        assertFalse(im.equipCos(p.joueur, p.sac, "H1", CosmeticSlot.TENUE));
        assertFalse(im.equipArme(p.joueur, p.sac, "H1"));
        assertTrue(p.sac.equipped().isEmpty());
        assertEquals(Map.of("armure_madara", 1, "katana_classique", 1), p.compte());
    }

    @Test void joueurPartiAvantLeTraitement() {
        Porteur p = new Porteur(BagTier.NONE);
        p.barre[0] = madara();
        p.connecte = false;
        im.handle(p.joueur, "armure:equip:H0");
        assertFalse(im.enfilerEnMain(p.joueur));
        assertEquals(madara(), p.barre[0]);
        assertTrue(p.sac.equipped().isEmpty());
    }

    @Test void echangeVersUneCaseQuiNExistePas() {
        Porteur p = new Porteur(BagTier.NONE);
        p.barre[0] = madara();
        for (String mauvaise : new String[] {"B0", "B99", "H9", "H00", "H+0", "H-1", "X0", "H", "", "H0 "}) {
            assertFalse(im.doSwap(p.joueur, p.sac, "H0", mauvaise), mauvaise);
            assertFalse(im.doSwap(p.joueur, p.sac, mauvaise, "H0"), mauvaise);
        }
        assertEquals(madara(), p.barre[0]);
    }

    @Test void jeterPoseAuSolUneSeuleFois() {
        Porteur p = new Porteur(BagTier.NONE);
        p.sac.equipped().put(CosmeticSlot.ARMURE, madara());
        assertTrue(im.jeterArmure(p.joueur, p.sac));
        assertFalse(im.jeterArmure(p.joueur, p.sac));
        assertEquals(1, p.sol.size());
        assertEquals(Map.of("armure_madara", 1), p.compte());
    }

    /** Cent mille actions au hasard, bonnes ou mauvaises : le compte des objets ne bouge jamais. */
    @Test void rienNeSePerdAuHasard() {
        Random r = new Random(2912);
        String[] sacs = {"sac_sacoche", "sac_dos"};
        for (int partie = 0; partie < 200; partie++) {
            Porteur p = new Porteur(BagTier.values()[r.nextInt(BagTier.values().length)]);
            for (int i = 0; i < 9; i++) if (r.nextInt(4) > 0) p.barre[i] = hasard(r, sacs);
            for (int i = 0; i < p.sac.extraSlots(); i++) if (r.nextInt(3) > 0) p.sac.setStorage(i, hasard(r, sacs));
            Map<String, Integer> avant = p.compte();
            for (int k = 0; k < 500; k++) {
                String a = ref(r), b = ref(r);
                CosmeticSlot cs = CosmeticSlot.values()[r.nextInt(CosmeticSlot.values().length)];
                int action = r.nextInt(11);
                switch (action) {
                    case 0, 1 -> im.equipArmure(p.joueur, p.sac, a);
                    case 2 -> im.unequipArmure(p.joueur, p.sac, r.nextBoolean() ? a : null);
                    case 3 -> im.equipArme(p.joueur, p.sac, a);
                    case 4 -> { if (!cs.reserve()) im.equipCos(p.joueur, p.sac, a, cs); }
                    case 5 -> { if (cs != CosmeticSlot.ARMURE) im.unequipCos(p.joueur, p.sac, cs); }
                    case 6 -> im.equipBag(p.joueur, p.sac, a);
                    case 7 -> im.unequipBag(p.joueur, p.sac);
                    case 8 -> { if (r.nextInt(20) == 0) im.jeterArmure(p.joueur, p.sac); }
                    default -> im.doSwap(p.joueur, p.sac, a, b);
                }
                assertEquals(avant, p.compte(), "partie " + partie + ", action " + action + " " + a + " " + b + " " + cs);
                assertDistincts(p);
            }
        }
    }

    /** Deux cases ne partagent jamais la même instance (modifier l'une changerait l'autre). */
    private static void assertDistincts(Porteur p) {
        Object porte = p.porte(CosmeticSlot.ARMURE);
        if (porte == null) return;
        for (Object o : p.barre) assertNotSame(porte, o);
        for (Object o : p.sac.storage()) assertNotSame(porte, o);
    }

    private static String ref(Random r) {
        return switch (r.nextInt(12)) {
            case 0 -> "H9";
            case 1 -> "B" + r.nextInt(100);
            case 2 -> "H0" + r.nextInt(9);
            case 3, 4, 5, 6 -> "B" + r.nextInt(12);
            default -> "H" + r.nextInt(9);
        };
    }

    private static Objet hasard(Random r, String[] sacs) {
        return switch (r.nextInt(7)) {
            case 0 -> madara();
            case 1 -> hashirama();
            case 2 -> new Objet("armure_konoha", 1 + r.nextInt(5), 64);
            case 3 -> new Objet("katana_classique", 1, 1);
            case 4 -> new Objet("masque_hibou", 1 + r.nextInt(3), 64);
            case 5 -> new Objet(sacs[r.nextInt(sacs.length)], 1, 1);
            default -> new Objet("kunai", 1 + r.nextInt(64), 64);
        };
    }

    private static Porteur plein(BagTier t) {
        Porteur p = new Porteur(t);
        for (int i = 0; i < 9; i++) p.barre[i] = new Objet("pierre_" + i, 1, 1);
        for (int i = 0; i < p.sac.extraSlots(); i++) p.sac.setStorage(i, new Objet("caillou_" + i, 1, 1));
        return p;
    }
}
