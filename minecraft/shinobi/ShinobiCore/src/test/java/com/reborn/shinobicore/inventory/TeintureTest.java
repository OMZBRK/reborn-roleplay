package com.reborn.shinobicore.inventory;

import com.reborn.shinobicore.inventory.FauxObjets.Objet;
import com.reborn.shinobicore.inventory.FauxObjets.Porteur;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.IdentityHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Teindre ce qu'on porte : quels objets, quelles valeurs, et jamais un objet de plus ou de moins. */
class TeintureTest {

    /** Les couleurs posées, objet par objet : le vrai composant demande un serveur. */
    private final Map<ItemStack, Integer> couleurs = new IdentityHashMap<>();
    private final Teinture.Couleur faux = new Teinture.Couleur() {
        @Override public int lire(ItemStack s) { return couleurs.getOrDefault(s, -1); }

        @Override public void poser(ItemStack s, int rgb) { couleurs.put(s, rgb); }
    };
    private final Porteur j = new Porteur(BagTier.values()[0]);
    private final Objet armure = new Objet("armure_madara", 1, 1), eventail = new Objet("eventail_temari", 1, 1);
    private InventaireConfig config;

    @BeforeEach void porter() throws Exception {
        // la config du serveur de dev, écrite avant les armures : elle n'est jamais réécrite
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString("inventaire:\n  teinture:\n    ids: [bandeau_ninja]\n");
        config = new InventaireConfig(y);
        j.sac.equipped().put(CosmeticSlot.ARMURE, armure);
        j.sac.equipped().put(CosmeticSlot.ARME, eventail);
    }

    private String teindre(CosmeticSlot cs, String valeur) {
        return Teinture.teindre(j.sac.equipped(), cs, valeur, config::teintable, faux);
    }

    @Test void leCodeDecideMemeAvecUneVieilleConfig() {
        for (String id : new String[] {"armure_madara", "armure_hashirama", "armure_tobirama", "eventail_temari", "bandeau_ninja", "bandeau_konoha"}) {
            assertTrue(config.teintable(id), id);
        }
        for (String id : new String[] {"armure_madara_v1", "armure_kakashi_tenue", "armure_konoha_gilet", "katana_classique", null}) {
            assertFalse(config.teintable(id), String.valueOf(id));
        }
    }

    @Test void armureEtEventail() {
        var avant = j.compte();
        String ligne = teindre(CosmeticSlot.ARMURE, "1F6B4F");
        assertNotNull(ligne);
        assertTrue(ligne.endsWith("(armure) : couleur d'origine → #1F6B4F"), ligne);
        assertNotNull(teindre(CosmeticSlot.ARME, "#aabbcc"));
        assertEquals(0x1F6B4F, couleurs.get(armure));
        assertEquals(0xAABBCC, couleurs.get(eventail));
        assertSame(armure, j.porte(CosmeticSlot.ARMURE), "le même objet, pas une copie");
        assertSame(eventail, j.porte(CosmeticSlot.ARME));
        assertEquals(avant, j.compte());
    }

    @Test void origine() {
        assertNull(teindre(CosmeticSlot.ARMURE, "origine"), "déjà d'origine");
        teindre(CosmeticSlot.ARMURE, "1F6B4F");
        assertTrue(teindre(CosmeticSlot.ARMURE, "origine").endsWith("#1F6B4F → couleur d'origine"));
        assertEquals(-1, couleurs.get(armure));
    }

    @Test void refus() {
        teindre(CosmeticSlot.ARMURE, "1F6B4F");
        for (String v : new String[] {"1f6b4f", "", "#", "12345", "1234567", "GGGGGG", "-1", null}) assertNull(teindre(CosmeticSlot.ARMURE, v), v);
        assertEquals(0x1F6B4F, couleurs.get(armure));
        assertNull(teindre(CosmeticSlot.MASQUE, "1F6B4F"), "rien de porté");
        Objet tenue = new Objet("armure_konoha_tenue", 1, 1);
        j.sac.equipped().put(CosmeticSlot.ARMURE, tenue);
        assertNull(teindre(CosmeticSlot.ARMURE, "1F6B4F"));
        assertNull(couleurs.get(tenue));
    }

    /** Dégainé, l'éventail n'est plus à l'étui : la demande ne touche ni la main ni l'étui. */
    @Test void armeDegainee() {
        j.sac.equipped().remove(CosmeticSlot.ARME);
        j.barre[0] = eventail;
        var avant = j.compte();
        assertNull(teindre(CosmeticSlot.ARME, "1F6B4F"));
        assertNull(j.porte(CosmeticSlot.ARME));
        assertEquals(avant, j.compte());
    }
}
