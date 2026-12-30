package fr.reborn.hud.modele;

import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Les couleurs d'une fiche : ce qui est bon passe, ce qui est faux est signalé et laisse l'objet d'origine. */
class TeintesTest {

    private static final Identifier NOIRE = Identifier.parse("reborn:modeles/armure_noire"), PLIE = Identifier.parse("reborn:modeles/eventail_plie");
    private static final String ORIGINE = "{\"nom\":\"Garance\",\"couleur\":\"#9E2A34\",\"accent\":\"#C9A14E\",\"texture\":\"reborn:modeles/armure_noire\"}";
    private static final String JADE = "{\"nom\":\"Jade\",\"couleur\":\"#1f6b4f\",\"texture\":\"reborn:modeles/armure_jade\"}";
    private static final String LIBRE = "\"libre\":{\"texture\":\"reborn:modeles/armure_libre\"}";

    private final List<String> soucis = new ArrayList<>();

    private Teintes lire(String champs) { return lire(champs, null); }

    private Teintes lire(String champs, Identifier dos) {
        soucis.clear();
        return Teintes.lire(JsonParser.parseString("{" + champs + "}").getAsJsonObject(), NOIRE, dos, soucis::add);
    }

    private void souci(String morceau) {
        assertEquals(1, soucis.size(), soucis.toString());
        assertTrue(soucis.getFirst().contains(morceau), soucis.getFirst());
    }

    @Test
    void ficheSansCouleurs() {
        assertNull(lire("\"format\":1"));
        assertTrue(soucis.isEmpty());
    }

    @Test
    void ficheComplete() {
        Teintes t = lire("\"teintes\":[" + ORIGINE + "," + JADE + "]," + LIBRE);
        assertTrue(soucis.isEmpty(), soucis.toString());
        assertEquals(2, t.proposees().size());
        assertEquals("Garance", t.proposees().getFirst().nom());
        assertEquals(0xC9A14E, t.proposees().getFirst().accent());
        Teintes.Teinte jade = t.proposee(0x1F6B4F);
        assertEquals("reborn:modeles/armure_jade", jade.texture().toString());
        assertEquals(jade.texture(), jade.textureDos(), "sans version portée à part, la même image");
        assertEquals(0x1F6B4F, jade.accent(), "pas d'accent : la couleur elle-même");
        assertNull(t.proposee(0x1F6B50), "à un point près, c'est une couleur libre");
        assertEquals("reborn:modeles/armure_libre", t.libre().toString());
        assertEquals(t.libre(), t.libreDos());
    }

    @Test
    void noirPurGardeDuRelief() {
        assertEquals(0x202020, Teintes.peinte(0x000000));
        assertEquals(0x200101, Teintes.peinte(0x1F0000), "la teinte reste, un cran plus claire");
        for (int c : new int[] {0x200000, 0x202024, 0x1F6B4F, 0xFFFFFF}) assertEquals(c, Teintes.peinte(c));
    }

    @Test
    void versionPortee() {
        String o = ORIGINE.replace("}", ",\"dos_texture\":\"reborn:modeles/eventail_plie\"}");
        Teintes t = lire("\"teintes\":[" + o + "," + JADE + "]", PLIE);
        souci("teintes[1]");
        assertEquals(PLIE, t.proposee(0x1F6B4F).textureDos(), "pas d'image portée : celle d'origine");
        t = lire("\"teintes\":[" + o + "]," + LIBRE, PLIE);
        souci("libre");
        assertNotNull(t.libre());
        assertNull(t.libreDos());
    }

    @Test
    void champsFaux() {
        assertNull(lire("\"teintes\":5"));
        souci("teintes");
        assertNull(lire("\"teintes\":[" + JADE + "]"), "la première doit être celle d'origine");
        souci("origine");
        assertNull(lire("\"teintes\":[{\"nom\":\"Garance\"}," + JADE + "]"));
        souci("teintes[0]");

        Teintes t = lire("\"teintes\":[" + ORIGINE + ",{\"couleur\":\"vert\",\"texture\":\"reborn:a\"}," + JADE + "]");
        souci("#RRGGBB");
        assertEquals(2, t.proposees().size(), "une couleur fausse n'emporte pas les autres");
        t = lire("\"teintes\":[" + ORIGINE + "," + ORIGINE + "]");
        souci("déjà prise");
        assertEquals(1, t.proposees().size());
        t = lire("\"teintes\":[" + ORIGINE + ",3,{\"couleur\":\"#000000\",\"texture\":\"Pas Bon\"}]");
        assertEquals(2, soucis.size());
        assertEquals(1, t.proposees().size());
        for (String l : new String[] {"5", "{}", "{\"texture\":\"Pas Bon\"}", "{\"texture\":{}}"}) {
            t = lire("\"teintes\":[" + ORIGINE + "],\"libre\":" + l);
            souci("libre");
            assertNull(t.libre());
        }
    }
}
