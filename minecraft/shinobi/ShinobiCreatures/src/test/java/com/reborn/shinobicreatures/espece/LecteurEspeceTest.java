package com.reborn.shinobicreatures.espece;

import com.reborn.shinobicreatures.Faux;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LecteurEspeceTest {

    private final List<String> avis = new ArrayList<>();

    private LecteurEspece.Resultat lire(String ligne, String remplace) {
        String yaml = Faux.ressource("creatures/sanglier.yml");
        assertTrue(yaml.contains(ligne), ligne);
        return LecteurEspece.lire("sanglier", yaml.replace(ligne, remplace), avis::add);
    }

    @Test
    void uneValeurHorsBornesEstRameneeALaBorne() {
        assertEquals(1000, lire("vie: 40 ", "vie: 99999 ").espece().vie());
        assertEquals(60, lire("degats: 8 ", "degats: 500 ").espece().degats());
        assertEquals(0.05, lire("vitesse: 0.25", "vitesse: -3").espece().vitesse());
        assertEquals(3, lire("taille: 1.25", "taille: 12").espece().taille());
        assertEquals(60, lire("recharge-ticks: 160", "recharge-ticks: 1").espece().special().rechargeTicks());
        assertEquals(5, avis.size());
        assertTrue(avis.getFirst().contains("99999") && avis.getFirst().contains("1000"), avis.getFirst());
    }

    @ParameterizedTest
    @CsvSource({
            "'entite: PIG', 'entite: ZOMBIE'",
            // Son comportement ne passe pas par les objectifs de Paper : elle garderait le sien.
            "'entite: PIG', 'entite: GOAT'",
            "'vie: 40 ', 'vie: beaucoup '",
            "'vie: 40 ', 'vie: .nan '",
            "'caractere: neutre', 'caractere: méchant'",
            "'type: charge', 'type: laser'",
            "'portee-min: 6', 'portee-min: 20'",
            "'feminin: false', 'feminin: peut-être'",
            "'version: 1', 'version: 2'",
            "'son: entity.pig.ambient', 'son: \"entity pig\"'",
            "'attaque: 16', 'attaque: 16.5'",
    })
    void unMauvaisFichierNEteintQueSonEspece(String ligne, String remplace) {
        LecteurEspece.Resultat r = lire(ligne, remplace);
        assertNull(r.espece());
        assertNotNull(r.probleme());
        assertEquals("Sanglier", r.nom());
    }

    @Test
    void unYamlCasseDonneSaLigne() {
        LecteurEspece.Resultat r = LecteurEspece.lire("renard", "version: 1\nnom: Renard\nvie: [1\ndegats: 3\n", avis::add);
        assertNull(r.espece());
        assertTrue(r.probleme().contains("renard.yml") && r.probleme().contains("ligne"), r.probleme());
    }

    @Test
    void niOrNiAndesiteDansLeButin() {
        LecteurEspece.Resultat r = lire("butin: [] ", """
                butin:
                  - { objet: GOLD_INGOT }
                  - { objet: "minecraft:raw_gold" }
                  - { objet: ANDESITE }
                  - { objet: POLISHED_ANDESITE }
                  - { objet: VIANDE_INCONNUE }
                  - { objet: "nexo:viande", min: 1, max: 2, chance: 0.5 }
                  - { objet: LEATHER, max: 3 }
                #""");
        assertEquals(List.of(new Espece.Butin("nexo:viande", 1, 2, 0.5), new Espece.Butin("LEATHER", 1, 3, 1)),
                r.espece().butin());
        assertEquals(5, avis.size());
    }

    @Test
    void accords() {
        Espece loup = Faux.espece("loup_blanc");
        assertEquals("loup blanc", loup.compter(1));
        assertEquals("loups blancs", loup.compter(3));
        assertEquals("s", loup.accord(3));
        Espece biche = Faux.espece("loup_blanc", "feminin: false", "feminin: true");
        assertEquals("e", biche.accord(1));
        assertEquals("es", biche.accord(2));
    }

    @Test
    void leCatalogueGardeLesEspecesEnPanne(@TempDir Path dossier) throws Exception {
        Files.writeString(dossier.resolve("sanglier.yml"), Faux.ressource("creatures/sanglier.yml"));
        Files.writeString(dossier.resolve("renard.yml"), "nom: Renard\nvie: trop\n");
        Files.write(dossier.resolve("ours.yml"), new byte[] {'n', 'o', 'm', ':', ' ', (byte) 0xE9, '\n'});   // ANSI
        Files.writeString(dossier.resolve("Mauvais Nom.yml"), "nom: x\n");
        Files.writeString(dossier.resolve("notes.txt"), "rien");
        Catalogue c = Catalogue.lire(dossier, avis::add);
        assertEquals(List.of("ours", "renard", "sanglier"), List.copyOf(c.toutes().keySet()));
        assertNotNull(c.trouver("sanglier"));
        assertNull(c.trouver("renard"));
        assertTrue(c.connait("renard"));
        assertNull(c.trouver("inconnu"));
        assertNull(c.trouver(null));
    }

    @Test
    void trenteDeuxEspecesAuPlus(@TempDir Path dossier) throws Exception {
        for (int i = 0; i < 40; i++) Files.writeString(dossier.resolve("e" + i + ".yml"), "nom: E\n");
        assertEquals(Catalogue.MAX, Catalogue.lire(dossier, avis::add).toutes().size());
    }
}
