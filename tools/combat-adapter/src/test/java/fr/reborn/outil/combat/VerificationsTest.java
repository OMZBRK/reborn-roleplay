package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le dernier contrôle : un modèle absent ou un ancien nom oublié ne se livre pas. */
class VerificationsTest {

    /** Un objet qui cite ce modèle, avec ou sans l'archive dont le mod tire les siens au premier lancement. */
    private static List<String> erreurs(String modele, boolean archive) throws Exception {
        Jar jar = new Jar();
        jar.texte("assets/" + Noms.ESPACE + "/items/kenjutsu.json", "{\"model\": \"" + Noms.ESPACE + ":item/" + modele + "\"}");
        ByteArrayOutputStream vide = new ByteArrayOutputStream();
        new ZipOutputStream(vide).close();
        if (archive) jar.entrees.put(Noms.ESPACE + "_data/nightfall-data.jar", vide.toByteArray());
        Journal j = new Journal();
        new Verifications(List.of()).appliquer(jar, j);
        return j.erreurs;
    }

    @Test
    void unModeleFabriqueDemandeSonArchive() throws Exception {
        for (String m : List.of("blade", "sheath", "sheathed", "icon", "claw_0", "claw_12", "claw_icon", "poings_icon")) {
            assertEquals(List.of(), erreurs(m, true), m);
            assertEquals(1, erreurs(m, false).size(), m + " sans l'archive");
        }
    }

    @Test
    void toutAutreModeleAbsentResteUneErreur() throws Exception {
        for (String m : List.of("blade_2", "claw_", "kenjutsu_lame", "sous/blade")) assertEquals(1, erreurs(m, true).size(), m);
    }

    /** Les noms de variables restent dans une classe compilée avec ses informations de débogage. */
    @Test
    void lesVariablesPerdentLAncienNom() throws Exception {
        Jar jar = MoteurFactice.compiler(Map.of("fr/shinoda/murasama/Debug.java", """
                package fr.shinoda.murasama;
                final class Debug {
                    static String dire(Object shinodaMurasama) {
                        String shinodaMurasamaTexte = "" + shinodaMurasama;
                        return shinodaMurasamaTexte;
                    }
                }
                """));
        Journal j = new Journal();
        new Renommage().appliquer(jar, j);
        new Verifications(List.of()).appliquer(jar, j);
        assertEquals(List.of(), j.erreurs);
        assertTrue(new String(jar.entrees.get(Noms.P + "Debug.class"), java.nio.charset.StandardCharsets.ISO_8859_1).contains("rebornCombatTexte"));
    }
}
