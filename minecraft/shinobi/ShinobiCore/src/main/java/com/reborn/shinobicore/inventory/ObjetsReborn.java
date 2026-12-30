package com.reborn.shinobicore.inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ce que le serveur sait d'office des objets de la livraison du 29/12 (armes, armures, masques, cape, colliers, sceaux) :
 * reconnaissance, poids, rareté, emplacement. Un serveur déjà configuré n'a rien à ajouter ; chaque table se corrige
 * dans {@code config.yml} (mêmes motifs : id exact, ou début d'id suivi de {@code *}). Les identifiants viennent de
 * {@code mod-hud/tools/modeles/catalogue.py}, dont les raretés sont écrites dans la description des objets : les garder
 * d'accord.
 */
final class ObjetsReborn {

    /** Son par défaut à l'enfilage (son d'équipement de Minecraft). */
    static final String SON_ARMURE = "item.armor.equip_iron";

    static final List<String> ARMURES = List.of("armure_*");

    static final List<String> ARMES = List.of("katana_*", "tanto_*", "kusanagi_*", "brise_ecume*", "faux_*", "kusarigama*",
        "lance_*", "bashosen*", "benihisago*", "kohaku_no_johei*", "kokinjo*", "shichiseiken*", "lames_*", "raijin*", "eventail_*");

    /** Une seule armure et un seul éventail, dans toutes leurs couleurs : elles sont dans la fiche de l'objet, côté pack. */
    static final Set<String> TEINTABLES = Set.of("armure_madara", "armure_hashirama", "armure_tobirama", "eventail_temari");

    static final Map<String, String> SONS = Map.of(   // gilets et tenues de tissu
        "armure_konoha_*", "item.armor.equip_leather",
        "armure_kakashi_*", "item.armor.equip_leather");

    static final Map<String, CosmeticSlot> EMPLACEMENTS = Map.of(
        "masque_*", CosmeticSlot.MASQUE,
        "bandeau_*", CosmeticSlot.BANDEAU,
        "marque_hyuga", CosmeticSlot.BANDEAU,
        "cape_*", CosmeticSlot.MANTEAU,
        "collier_*", CosmeticSlot.HAUT);

    /** kg. La base porte 12 kg : une armure de clan et la plus lourde des armes tiennent encore ensemble. */
    static final Map<String, Double> POIDS = poids();
    static final Map<String, RpRarity> RARETES = raretes();

    private ObjetsReborn() {}

    private static Map<String, Double> poids() {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("armure_*", 5.0);
        m.put("armure_konoha_*", 2.5);
        m.put("armure_kakashi_*", 2.5);
        m.put("katana_*", 1.6);
        m.put("katana_equinoxe", 2.4);
        m.put("tanto_*", 0.8);
        m.put("kusanagi_*", 1.5);
        m.put("brise_ecume*", 6.0);
        m.put("faux_*", 5.0);
        m.put("kusarigama*", 2.5);
        m.put("lance_*", 3.0);
        m.put("bashosen*", 2.5);
        m.put("benihisago*", 2.0);
        m.put("kohaku_no_johei*", 5.0);
        m.put("kokinjo*", 0.8);
        m.put("shichiseiken*", 2.5);
        m.put("lames_*", 1.2);
        m.put("raijin*", 1.2);
        m.put("eventail_*", 5.0);
        m.put("cape_*", 1.0);
        m.put("collier_*", 0.1);
        return m;
    }

    private static Map<String, RpRarity> raretes() {
        Map<String, RpRarity> m = new LinkedHashMap<>();
        for (String s : List.of("kusanagi_orochimaru", "faux_*", "bashosen*", "benihisago*", "kohaku_no_johei*", "kokinjo*",
            "shichiseiken*", "raijin*", "collier_*",
            "katana_raiton")) m.put(s, RpRarity.LEGENDAIRE);   // déjà sur le serveur dev, « Légendaire » dans sa description
        for (String s : List.of("armure_*", "kusanagi_*", "brise_ecume*", "lames_*", "eventail_*", "masque_kitsune",
            "collier_de_rosee_cristal", "cercle_jashin")) m.put(s, RpRarity.EPIQUE);
        for (String s : List.of("armure_kakashi_gilet", "armure_konoha_tenue", "katana_equinoxe", "kusarigama*", "lance_*",
            "masque_*", "cape_*", "sceau_quatre_fleches", "marque_hyuga", "pilules_trois_couleurs")) m.put(s, RpRarity.RARE);
        for (String s : List.of("armure_konoha_gilet", "katana_*", "tanto_*", "sceau_explosif", "presentoir_*",
            "masque_anbu_sourire_simple", "masque_anbu_rapace_simple", "masque_anbu_ours_simple", "masque_anbu_felin_simple")) {
            m.put(s, RpRarity.PEU_COMMUN);
        }
        return m;
    }
}
