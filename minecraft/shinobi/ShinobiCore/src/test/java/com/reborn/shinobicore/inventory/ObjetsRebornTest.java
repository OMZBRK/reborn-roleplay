package com.reborn.shinobicore.inventory;

import com.reborn.shinobicore.inventory.FauxObjets.Objet;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reconnaissance, poids, rareté : ce qu'un serveur déjà configuré obtient, et ce qu'il peut changer. */
class ObjetsRebornTest {

    /** Une bonne part du catalogue livré, et des objets d'avant. */
    private static final String[] IDS = {"armure_madara_v1", "armure_tobirama_noire", "armure_hashirama_jade", "armure_konoha_gilet",
        "armure_konoha_tenue", "armure_kakashi_gilet", "armure_kakashi_tenue", "katana_classique", "katana_equinoxe", "tanto_bande",
        "kusanagi_orochimaru", "kusanagi_sasuke", "kusanagi_noire_fourreau", "brise_ecume", "brise_ecume_v2", "faux_jashin",
        "kusarigama", "lance_marlin", "bashosen", "benihisago", "kohaku_no_johei", "kokinjo", "shichiseiken_darui", "lames_asuma_futon",
        "raijin", "raijin_foudre_eveil", "eventail_temari", "eventail_temari_iris", "masque_anbu_ours", "masque_anbu_ours_simple",
        "masque_kitsune", "masque_hibou", "cape_des_cimes", "collier_de_rosee", "collier_de_rosee_cristal", "sceau_explosif",
        "cercle_jashin", "marque_hyuga", "presentoir_renard", "pilules_trois_couleurs", "bambou_en_pot",
        "katana", "tanto", "kunai", "kendo", "gunbai", "madara_scythe", "baton_enma", "bandeau_konoha", "masque_anbu", "masque_hannya",
        "akatsuki_hat", "sac_dos", "oreillette", "rouleau_jaune"};

    private static InventaireConfig lire(String yaml) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(yaml);
        return new InventaireConfig(y);
    }

    @Test void lExactGagnePuisLePlusLong() {
        MotifsId<Integer> m = new MotifsId<Integer>().mettre("armure_*", 1).mettre("armure_konoha_*", 2).mettre("ARMURE_konoha_x", 3)
            .mettre("*", 9).mettre("  ", 9).mettre(null, 9);
        assertEquals(1, m.get("armure_madara"));
        assertEquals(2, m.get("armure_konoha_gilet"));
        assertEquals(3, m.get("armure_konoha_x"));
        assertNull(m.get("katana"), "une étoile seule ne prend pas tout");
        assertNull(m.get(null));
    }

    @Test void ancienneConfigSansNouvellesCles() throws Exception {
        InventaireConfig c = lire("inventaire:\n  arme:\n    ids: [katana]\n");
        assertTrue(c.armesEnPlus.contient("kusanagi_sasuke"));
        assertTrue(c.armures.contient("armure_tobirama"));
        assertTrue(c.armureProtection.vide(), "aucune protection par défaut");
        assertEquals(CosmeticSlot.MASQUE, c.emplacements.get("masque_hannya"));
        assertNull(c.poidsParId.get("katana"), "le poids des objets existants ne change pas");
        assertNull(c.poidsParId.get("kunai"));
        assertEquals(RpRarity.RARE, c.rareteParId.get("masque_anbu"));
    }

    @Test void leFichierDuServeurGagne() throws Exception {
        InventaireConfig c = lire("""
            inventaire:
              armure:
                ids: [cuirasse]
                sons: {cuirasse: "pas un son !", armure_madara: item.armor.equip_netherite}
                protection-pourcent: {cuirasse: 15, armure_madara: 500, armure_x: beaucoup, armure_y: -3}
              poids:
                par-id: {"armure_*": 9, armure_z: lourd}
              cosmetiques:
                emplacement-par-id: {masque_x: NULLE_PART, cape_x: DOS}
            rarete:
              par-id: {"armure_*": LEGENDAIRE}
            """);
        assertTrue(c.armures.contient("cuirasse"));
        assertFalse(c.armures.contient("armure_madara"));
        assertNull(c.armureSons.get("cuirasse"));
        assertEquals("item.armor.equip_netherite", c.armureSons.get("armure_madara"));
        assertEquals(0.15, c.armureProtection.get("cuirasse"), 1e-9);
        assertEquals(0.80, c.armureProtection.get("armure_madara"), 1e-9, "bornée");
        assertNull(c.armureProtection.get("armure_x"));
        assertEquals(0, c.armureProtection.get("armure_y"), 1e-9);
        assertEquals(9, c.poidsParId.get("armure_z"));
        assertEquals(CosmeticSlot.MASQUE, c.emplacements.get("masque_x"));
        assertEquals(CosmeticSlot.DOS, c.emplacements.get("cape_x"));
        assertEquals(RpRarity.LEGENDAIRE, c.rareteParId.get("armure_hashirama"));
    }

    /** Le config.yml livré dit la même chose que les défauts du code (serveur neuf ou ancien : même résultat). */
    @Test void leConfigLivreRediteLesDefauts() throws Exception {
        InventaireConfig livre = lire(Files.readString(Path.of("src/main/resources/config.yml")));
        InventaireConfig defaut = new InventaireConfig(null);
        for (String id : IDS) {
            assertEquals(defaut.armures.contient(id), livre.armures.contient(id), id);
            assertEquals(defaut.armesEnPlus.contient(id), livre.armesEnPlus.contient(id), id);
            assertEquals(defaut.armureSons.get(id), livre.armureSons.get(id), id);
            assertEquals(defaut.poidsParId.get(id), livre.poidsParId.get(id), id);
            assertEquals(defaut.emplacements.get(id), livre.emplacements.get(id), id);
            assertEquals(defaut.rareteParId.get(id), livre.rareteParId.get(id), id);
        }
        assertTrue(livre.armureProtection.vide());
    }

    @Test void objetsReconnus() {
        assertTrue(RareteItems.armure(new Objet("armure_madara", 1, 1)));
        assertFalse(RareteItems.armure(new Objet("katana_classique", 1, 1)));
        assertFalse(RareteItems.armure(null));
        assertTrue(RareteItems.arme(new Objet("bashosen", 1, 1)));
        assertFalse(RareteItems.arme(new Objet("cercle_jashin", 1, 1)), "un sceau n'est pas une arme");
        assertFalse(RareteItems.arme(new Objet("armure_madara", 1, 1)));
        assertEquals(CosmeticSlot.HAUT, RareteItems.emplacement(new Objet("collier_de_rosee", 1, 1)));
        assertEquals(CosmeticSlot.MANTEAU, RareteItems.emplacement(new Objet("cape_des_cimes", 1, 1)));
        assertNull(RareteItems.emplacement(new Objet("katana_classique", 1, 1)));
        assertEquals(RpRarity.PEU_COMMUN, RareteItems.of(new Objet("armure_konoha_gilet", 1, 1)));
        assertEquals(RpRarity.EPIQUE, RareteItems.of(new Objet("armure_madara_v1", 1, 1)));
        assertEquals(RpRarity.LEGENDAIRE, RareteItems.of(new Objet("kusanagi_orochimaru", 1, 1)));
        assertEquals(5.0, RpWeights.of(new Objet("armure_madara_v1", 1, 1)), 1e-9);
        assertEquals(2.5, RpWeights.of(new Objet("armure_konoha_gilet", 1, 1)), 1e-9);
        assertEquals(0.4, RpWeights.of(new Objet("katana", 1, 1)), 1e-9);
    }
}
