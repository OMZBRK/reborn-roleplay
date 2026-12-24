package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le verrou doit parler dès qu'un seul fichier tiers revient dans le jar, même renommé. */
class ControleTiersTest {

    private static final byte[] TIERS = octets("un fichier d'une archive tierce");

    private static byte[] octets(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** Contrôle un jar minimal plus une entrée. */
    private static Journal controler(String nom, byte[] contenu) {
        Jar jar = new Jar();
        jar.entrees.put(Noms.ESPACE + ".mixins.json", octets("{\"package\":\"x\",\"client\":[]}"));
        jar.entrees.put(SansTiers.ANIMS + "liste.txt", octets("poing/repos repos.json"));
        jar.entrees.put(SansTiers.ANIMS + "repos.json", octets("{}"));
        jar.entrees.put(nom, contenu);
        Journal j = new Journal();
        new ControleTiers(Map.of(ControleTiers.empreinte(TIERS), "archive.jar!son.ogg")).appliquer(jar, j);
        return j;
    }

    private static void refuse(String nom, byte[] contenu, String attendu) {
        Journal j = controler(nom, contenu);
        assertTrue(j.erreurs.stream().anyMatch(e -> e.contains(attendu)), attendu + " attendu, reçu " + j.erreurs);
    }

    @Test
    void unJarPropreEstAccepte() {
        assertEquals(0, controler("son.ogg", octets("un son du mod")).erreurs.size());
    }

    @Test
    void unFichierTiersRenommeEstVu() {
        refuse("assets/reborn-combat/sounds/a_nous.ogg", TIERS, "fichier tiers");
    }

    @Test
    void uneArchiveEstVueSousNImporteQuelNom() {
        refuse("donnees.bin", new byte[] {'P', 'K', 3, 4}, "archive embarquée");
    }

    @Test
    void uneAdresseOuUnIdentifiantTiersEstVu() {
        refuse("a.json", octets("{\"son\":\"efn:parry\"}"), "efn:");
        refuse("b.txt", octets("https://cdn.Modrinth.com/x"), "modrinth");
    }

    @Test
    void uneAnimationListeeMaisAbsenteEstVue() {
        refuse(SansTiers.ANIMS + "liste.txt", octets("poing/repos repos.json\npoing/direct direct.json"), "animation absente");
    }
}
