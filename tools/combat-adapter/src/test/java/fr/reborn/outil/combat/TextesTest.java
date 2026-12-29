package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextesTest {

    @Test
    void lesAccentsReviennentDansLesPhrases() {
        assertEquals("§cDégâts : tête brûle", TextesFr.corriger("§cDegats : tete brule"));
        assertEquals("ÉNERGIE à zéro", TextesFr.corriger("ENERGIE a zero"));
        assertEquals("§aÉvénements en direct activés.", TextesFr.corriger("§aEvenements en direct actives."));
        assertEquals("il y a deux coups, là où tu vises", TextesFr.corriger("il y a deux coups, la ou tu vises"));
    }

    /** X est la course de chakra (24/12) : le serveur ne doit plus la donner pour la recharge. */
    @Test
    void laToucheDeRechargeNEstPlusX() {
        assertEquals("pas assez de chakra (10 / 20), maintiens ta touche de recharge",
                TextesFr.corriger("pas assez de chakra (10 / 20), maintiens X"));
        assertEquals(25, Touches.RECHARGE.code, "V, en position physique");
        assertEquals(Touches.values().length, java.util.Arrays.stream(Touches.values()).mapToInt(t -> t.code == 0 ? -1 - t.ordinal() : t.code)
                .distinct().count(), "deux touches du combat au même endroit");
    }

    @Test
    void lesNomsDeCodeNeBougentPas() {
        for (String s : new String[] {"katon_meteores", "energie", "poing/chaine", "energie.cout-par-grade.genin", "tete", "{\"a\":\"tete a tete\"}"}) {
            assertEquals(s, TextesFr.corriger(s));
        }
        // La liste de techniques posée par la greffe : des identifiants séparés par des espaces.
        assertEquals(" kaminari_percee suiton_dome tai_meteore ", TextesFr.corriger(" kaminari_percee suiton_dome tai_meteore "));
        assertEquals("énergie de katon_meteores", TextesFr.corriger("energie de katon_meteores"));
        assertEquals("débloquée", TextesFr.corriger("debloquee"));
        assertEquals("/combat style <chaines|poings>", TextesFr.corriger("/murasama style <chaines|poings>"));
    }

    /** Livraison 1.74 : le verbe « a » reste un verbe, la commande est la nôtre, le coup lourd n'a pas de lettre en dur. */
    @Test
    void lesTextesDeLa174() {
        assertEquals("Royaume Cauchemardesque : la cible t'a échappé",
                TextesFr.corriger("Royaume Cauchemardesque : la cible a échappé à ton regard"));
        assertEquals("§c/combat tomoe <1|2|3> [joueur]", TextesFr.corriger("§c/reborn tomoe <1|2|3> [joueur]"));
        assertEquals("Coup lourd en course : \u0001 s", TextesFr.corriger("R en course : \u0001 s"));
        assertEquals("Coup lourd \u0001 : \u0001 s", TextesFr.corriger("R \u0001 : \u0001 s"));
        assertEquals("ÉCLAIR NOIR", TextesFr.corriger("BLACK FLASH"));
        assertEquals("Les 64 Poings", TextesFr.corriger("[A] Les 64 Poings"));
        assertEquals("Jūken", TextesFr.corriger("Jûken"));
        assertEquals("Jūken", TextesFr.corriger("Juken"));
        assertEquals("juken", TextesFr.corriger("juken"));
        assertEquals("RebornCombat-juken", TextesFr.corriger("RebornCombat-juken"));
        assertEquals("Katana", TextesFr.corriger("HF-Murasama"));
        assertEquals("Éclats", TextesFr.corriger("Murasama"), "un style de viseur");
        assertEquals("Katon : Boule de feu", TextesFr.corriger("Katon : Boule de feu supreme"));
        assertEquals("Uchiha : Boule de Feu Suprême", TextesFr.corriger("Uchiha : Boule de Feu Suprême"));
    }

    /** Ce que lit le staff dans /combat : le rapport, l'aide, et l'aide des délais. */
    @Test
    void lesTextesDuStaff() {
        assertEquals("Le mod de ce joueur n'envoie pas de rapport (désactivé par défaut).\n",
                TextesFr.corriger("Aucune reponse du mod (version trop ancienne, attendue 2.168.0, ou joueur deconnecte).\n"));
        assertEquals("§7/combat cooldown <esquive|double-saut|jutsu-interrompu|garde> <secondes>",
                TextesFr.corriger("§7/murasama cooldown <double-saut|jutsu-interrompu|garde> <secondes>"));
        assertEquals("§7/combat <style <nom> [joueur]|couleur <nom> [joueur]|tomoe [joueur]|cauchemar [joueur]|points <joueur> [n]>",
                TextesFr.corriger("§7/murasama <give|griffes|taijutsu|jambes|tanto|chaines|shikotsumyaku|juken [joueur]|points <joueur> [n]>"));
        assertEquals(" (DÉSACTIVÉ)", TextesFr.corriger(" (DESACTIVE)"));
        assertEquals("coup local corrigé \u0001", TextesFr.corriger("coup local corrige \u0001"));
        assertEquals("{\"pack\":{\"description\":\"Reborn Combat (modèles)\",\"min_format\":88}}",
                TextesFr.corriger("{\"pack\":{\"description\":\"HF-Murasama (genere depuis EpicFight Nightfall)\",\"min_format\":88}}"));
    }

    /** Un joueur dont le jeu est en anglais lit les mêmes touches que les autres. */
    @Test
    void lesTouchesSontEnFrancaisPourTous() {
        Jar jar = new Jar();
        jar.texte("fabric.mod.json", "{\"version\":\"2.90.0\",\"depends\":{}}");
        jar.texte("assets/reborn-combat/lang/fr_fr.json", "{\"key.category.reborn-combat.main\":\"x\",\"key.reborn-combat.neuve\":\"Une touche neuve\"}");
        jar.texte("assets/reborn-combat/lang/en_us.json", "{\"key.reborn-combat.neuve\":\"A new key\"}");
        new DescripteursClient().appliquer(jar, new Journal());
        String fr = jar.texte("assets/reborn-combat/lang/fr_fr.json");
        assertEquals(fr, jar.texte("assets/reborn-combat/lang/en_us.json"));
        assertTrue(fr.contains("Coup lourd (maintenir : charge)") && fr.contains("Une touche neuve"), fr);
    }

    @Test
    void lesSousTitresSontCorriges() {
        int[] n = {0};
        String r = TextesFr.sousTitres("""
                {"a":{"sounds":["reborn-combat:x"],"subtitle":"Une vague deferle"},"b":{"sounds":[]},"black_flash":{"sounds":[],"subtitle":"Black Flash"}}
                """, n);
        assertTrue(r.contains("\"Une vague déferle\""), r);
        assertTrue(r.contains("\"Éclair noir\""), r);
        assertTrue(r.contains("reborn-combat:x"), r);
        assertEquals(2, n[0]);
    }

    @Test
    void aucunKanjiALEcran() {
        assertEquals("●", TextesFr.kanji("巳"));
        assertEquals("Chakra", TextesFr.kanji("チャクラ"));
        assertEquals("Feu", TextesFr.kanji("Feu"));
    }

    @Test
    void lesNomsDOrigineDeviennentCeuxDeReborn() {
        assertEquals("reborn:armes", Renommage.texte("shinoda:murasama"));
        assertEquals("assets/reborn-combat/lang/fr_fr.json", Renommage.texte("assets/shinoda_murasama/lang/fr_fr.json"));
        assertEquals("reborncombat.admin", Renommage.texte("testreborn.admin"));
        assertEquals("fr/reborn/combat/RebornCombat", Renommage.classe("fr/shinoda/murasama/ShinodaMurasama"));
        assertEquals("fr/reborn/combat/client/Anim", Renommage.classe("fr/shinoda/murasama/client/Anim"));
    }

    @Test
    void unJarDejaAuxNomsRebornNeChangePas() {
        for (String s : new String[] {"reborn:armes", "reborn-combat", "reborncombat", "fr.reborn.combat.RebornCombat", "Reborn Combat"}) {
            assertEquals(s, Renommage.texte(s));
            assertFalse(s.toLowerCase().contains("shinoda"));
        }
        assertEquals("fr/reborn/combat/Combat", Renommage.classe("fr/reborn/combat/Combat"));
    }

    /** Descriptions des techniques reçues avec 1.209 : participes, « là où », « où que tu sois ». */
    @Test
    void lesTechniquesDe1209() {
        assertEquals("Tout ce qui t'entoure est frappé et repoussé.", TextesFr.corriger("Tout ce qui t'entoure est frappe et repousse."));
        assertEquals("Tu te téléportes là où l'épée arrive. Un mur l'arrête.", TextesFr.corriger("Tu te teleportes la ou l'epee arrive. Un mur l'arrete."));
        assertEquals("Là où elle s'arrête, elle s'ouvre.", TextesFr.corriger("La ou elle s'arrete, elle s'ouvre."));
        assertEquals("La Brise-Écume revient dans ta main où que tu sois.", TextesFr.corriger("La Brise-Ecume revient dans ta main ou que tu sois."));
        assertEquals("Taïjutsu : Le Poing qui arrête le monde", TextesFr.corriger("Taijutsu : Le Poing qui arrete le monde"));
        assertEquals("Trois signes (Tigre, Lapin, Bœuf), la nuit tombe.", TextesFr.corriger("Kekkai, rang S. Trois signes (Tigre, Lapin, Boeuf), la nuit tombe."));
        assertEquals("Trois signes (Bœuf, Tigre, Serpent), la foudre.", TextesFr.corriger("Kekkai. Trois signes (Boeuf, Tigre, Serpent), la foudre."));
        assertEquals("§aReborn Combat : config rechargée.", TextesFr.corriger("§aTest Reborn : config rechargee."));
    }
}
