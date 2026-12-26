package fr.reborn.hud.creature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import fr.reborn.hud.creature.CreatureAnimation.Nom;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lecture d'un modèle : l'exemple du dépôt passe, et chaque borne du contrat (§2.3) refuse avec une phrase claire. */
class CreatureLecteurTest {

    private static JsonElement json(String s) { return JsonParser.parseString(s); }

    private static CreatureEspece lire(JsonObject o) throws CreatureLecteur.Refus {
        JsonArray t = o.getAsJsonArray("texture");
        return CreatureLecteur.lire("cube", o.toString(), t.get(0).getAsInt(), t.get(1).getAsInt());
    }

    private static void refuse(String attendu, Consumer<JsonObject> abime) {
        JsonObject o = Exemple.json();
        abime.accept(o);
        String message = assertThrows(CreatureLecteur.Refus.class, () -> lire(o), attendu).getMessage();
        assertTrue(message.contains(attendu), message + " ← attendu : " + attendu);
    }

    private static void accepte(Consumer<JsonObject> change) {
        JsonObject o = Exemple.json();
        change.accept(o);
        assertDoesNotThrow(() -> lire(o));
    }

    private static JsonObject os(JsonObject o, int i) { return o.getAsJsonArray("os").get(i).getAsJsonObject(); }

    private static JsonObject cube(JsonObject o) { return os(o, 0).getAsJsonArray("cubes").get(0).getAsJsonObject(); }

    private static JsonObject animation(JsonObject o) { return o.getAsJsonObject("animations").getAsJsonObject("marche"); }

    private static JsonObject piste(JsonObject o) { return animation(o).getAsJsonArray("pistes").get(0).getAsJsonObject(); }

    /** Un os avec {@code cubes} cubes de {@code faces} faces chacun. */
    private static JsonObject unOs(int cubes, int faces, boolean loin) {
        String[] noms = {"nord", "sud", "est", "ouest", "haut", "bas"};
        JsonArray liste = new JsonArray();
        for (int i = 0; i < cubes; i++) {
            JsonObject c = json("{\"de\":[0,0,0],\"a\":[1,1,1],\"faces\":{}}").getAsJsonObject();
            for (int f = 0; f < faces; f++) c.getAsJsonObject("faces").add(noms[f], json("[0,0,1,1]"));
            if (loin) c.addProperty("loin", true);
            liste.add(c);
        }
        JsonObject os = json("{\"nom\":\"x\",\"parent\":-1,\"pivot\":[0,0,0],\"rotation\":[0,0,0]}").getAsJsonObject();
        os.add("cubes", liste);
        return os;
    }

    /** Remplace le squelette, sans animation ni regard. */
    private static void squelette(JsonObject o, JsonObject... os) {
        JsonArray liste = new JsonArray();
        for (JsonObject un : os) liste.add(un);
        o.add("os", liste);
        o.add("regard", JsonNull.INSTANCE);
        o.add("animations", new JsonObject());
    }

    private static void cles(JsonObject o, int n) {
        JsonArray cles = new JsonArray();
        for (int i = 0; i < n; i++) cles.add(json("[" + i / 100.0 + ",0,0,0]"));
        piste(o).add("cles", cles);
    }

    @Test
    void exempleDuDepot() {
        CreatureEspece e = Exemple.espece();
        assertEquals(4, e.parents.length);
        assertEquals(44, CreatureEspece.faces(e.detail));
        assertTrue(CreatureEspece.faces(e.simple) < 44 && CreatureEspece.faces(e.simple) > 0);
        assertEquals(1, e.regard);
        assertEquals("reborn:textures/creature/cube.png", e.texture.toString());
        assertNotNull(e.animation(Nom.MARCHE));
        assertNull(e.animation(Nom.REPOS));
        assertEquals(1 / 16f, e.echelle);
        assertEquals(13 / 16f, e.debout, 0.03f);   // le nom se pose au-dessus de la crête
    }

    @Test
    void formatVersionEtNom() {
        refuse("reborn-creature", o -> o.addProperty("format", "geckolib"));
        refuse("format", o -> o.remove("format"));
        refuse("version 2", o -> o.addProperty("version", 2));
        refuse("id « autre »", o -> o.addProperty("id", "autre"));
        assertThrows(CreatureLecteur.Refus.class, () -> CreatureLecteur.lire("Cube", Exemple.texte(), 16, 16));
        for (String abime : new String[] {"", "{", "[]", "null", "42", "{\"format\":[]}"}) {
            assertThrows(CreatureLecteur.Refus.class, () -> CreatureLecteur.lire("cube", abime, 16, 16), abime);
        }
    }

    @Test
    void texture() {
        for (String t : new String[] {"[8,16]", "[16,1024]", "[24,16]", "[0,0]", "[-16,16]"}) refuse("puissances de deux", o -> o.add("texture", json(t)));
        refuse("nombre entier", o -> o.add("texture", json("[16.5,16]")));
        accepte(o -> o.add("texture", json("[512,512]")));
        assertThrows(CreatureLecteur.Refus.class, () -> CreatureLecteur.lire("cube", Exemple.texte(), 32, 16));
        refuse("hors de la texture", o -> cube(o).getAsJsonObject("faces").add("nord", json("[0,0,17,4]")));
        refuse("hors de la texture", o -> cube(o).getAsJsonObject("faces").add("nord", json("[0,-1,4,4]")));
    }

    @Test
    void echelleEtBoite() {
        for (double v : new double[] {0.09, 4.1, 0, -1}) refuse("echelle", o -> o.addProperty("echelle", v));
        for (double v : new double[] {0.1, 4}) accepte(o -> o.addProperty("echelle", v));
        refuse("boite", o -> o.add("boite", json("[1,1,8.1]")));
        refuse("boite", o -> o.add("boite", json("[0.05,1,1]")));
        refuse("boite", o -> o.add("boite", json("[1,1]")));
        refuse("nombre attendu", o -> o.addProperty("echelle", "1"));
        refuse("nombre attendu", o -> o.add("echelle", new JsonPrimitive(1e300)));   // infini une fois en float
    }

    @Test
    void squeletteEtNombres() {
        refuse("aucun os", o -> squelette(o));
        refuse("aucune face", o -> squelette(o, unOs(1, 0, false)));
        JsonObject[] trop = new JsonObject[49], juste = new JsonObject[48];
        for (int i = 0; i < 49; i++) trop[i] = unOs(1, 1, false);
        System.arraycopy(trop, 0, juste, 0, 48);
        refuse("49 os, 48 au plus", o -> squelette(o, trop));
        accepte(o -> squelette(o, juste));
        refuse("161 cubes, 160 au plus", o -> squelette(o, unOs(100, 1, false), unOs(61, 1, false)));
        accepte(o -> squelette(o, unOs(160, 5, false)));
        refuse("901 faces, 900 au plus", o -> squelette(o, unOs(150, 6, false), unOs(1, 1, false)));
        accepte(o -> squelette(o, unOs(150, 6, false)));
        refuse("33 cubes dans la version simple, 32 au plus", o -> squelette(o, unOs(33, 1, true)));
        accepte(o -> squelette(o, unOs(32, 1, true)));
    }

    @Test
    void osEtCubes() {
        refuse("parent", o -> os(o, 0).addProperty("parent", 0));
        refuse("parent", o -> os(o, 1).addProperty("parent", 3));
        refuse("parent", o -> os(o, 1).addProperty("parent", -2));
        for (int r : new int[] {4, -1}) refuse("regard", o -> o.addProperty("regard", r));
        accepte(o -> o.add("regard", JsonNull.INSTANCE));
        refuse("pivot", o -> os(o, 0).add("pivot", json("[0,129,0]")));
        refuse("rotation", o -> os(o, 0).add("rotation", json("[0,1081,0]")));
        refuse("cube", o -> cube(o).add("de", json("[-129,0,0]")));
        refuse("à l'envers", o -> cube(o).add("de", json("[50,4,-5]")));
        refuse("vont ensemble", o -> cube(o).add("rotation", json("[0,0,0]")));
        refuse("« devant » inconnue", o -> cube(o).getAsJsonObject("faces").add("devant", json("[0,0,1,1]")));
        refuse("vrai ou faux", o -> cube(o).addProperty("brillant", "oui"));
    }

    @Test
    void animations() {
        for (double d : new double[] {0.04, 20.1}) refuse("duree", o -> animation(o).addProperty("duree", d));
        refuse("mode", o -> animation(o).addProperty("mode", "aller_retour"));
        refuse("17 animations, 16 au plus", o -> {
            for (int i = o.getAsJsonObject("animations").size(); i < 17; i++) o.getAsJsonObject("animations").add("autre" + i, new JsonObject());
        });
        accepte(o -> o.getAsJsonObject("animations").add("danse", json("{\"duree\":-4}")));   // nom inconnu : ignorée
        refuse("0 clés", o -> cles(o, 0));
        refuse("65 clés", o -> cles(o, 65));
        accepte(o -> cles(o, 64));
        refuse("os 4 inconnu", o -> piste(o).addProperty("os", 4));
        refuse("canal", o -> piste(o).addProperty("canal", "scale"));
        refuse("doivent augmenter", o -> piste(o).add("cles", json("[[0.5,0,0,0],[0.5,1,0,0]]")));
        refuse("temps d'une clé", o -> piste(o).add("cles", json("[[1.5,0,0,0]]")));
        refuse("clé", o -> piste(o).add("cles", json("[[0,0,0]]")));
        refuse("clé", o -> {
            piste(o).addProperty("canal", "rotation");
            piste(o).add("cles", json("[[0,1081,0,0]]"));
        });
        refuse("clé", o -> {
            piste(o).addProperty("canal", "position");
            piste(o).add("cles", json("[[0,0,129,0]]"));
        });
    }

    @Test
    void sansCubeLoinLeModeleEntierSertPartout() throws CreatureLecteur.Refus {
        JsonObject o = Exemple.json();
        squelette(o, unOs(3, 6, false));
        CreatureEspece e = lire(o);
        assertSame(e.detail, e.simple);
    }

    @Test
    void fichierTropGrosOuSansImage() {
        Resource gros = new Resource(null, () -> new ByteArrayInputStream(new byte[CreatureLecteur.OCTETS_MAX + 1]));
        assertTrue(assertThrows(CreatureLecteur.Refus.class, () -> CreatureEspeces.lire("cube", gros, ResourceManager.Empty.INSTANCE))
            .getMessage().contains("plus de 256 Ko"));
        Resource bon = new Resource(null, () -> new ByteArrayInputStream(Exemple.texte().getBytes()));
        assertTrue(assertThrows(CreatureLecteur.Refus.class, () -> CreatureEspeces.lire("cube", bon, ResourceManager.Empty.INSTANCE))
            .getMessage().contains("image absente"));
    }
}
