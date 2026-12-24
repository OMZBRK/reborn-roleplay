package fr.reborn.outil.combat;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Des jars au contenu changé ne gardent jamais le numéro de ceux déjà en ligne. */
class VersionTest {

    @Test
    void leModPorteLaRevision() {
        Jar j = new Jar();
        j.texte("fabric.mod.json", "{\"id\": \"x\", \"version\": \"2.45.0\", \"depends\": {}}");
        new DescripteursClient().appliquer(j, new Journal());
        String v = JsonParser.parseString(j.texte("fabric.mod.json")).getAsJsonObject().get("version").getAsString();
        assertEquals("2.45.0+r" + Noms.REVISION, v);
        assertEquals("reborn-combat-2.45.0-r" + Noms.REVISION + "-sans-tiers.jar", Noms.fichier(Noms.ESPACE, v, "-sans-tiers"));
    }

    @Test
    void lePluginPorteLaRevision() throws Exception {
        Jar j = new Jar();
        j.texte("plugin.yml", "name: X\nversion: 1.32.0\nmain: a.B\napi-version: '26.3'\n");
        j.texte("config.yml", "degats-base: 11\n");
        new DescripteursPlugin().appliquer(j, new Journal());
        Map<String, Object> fiche = new Yaml().load(j.texte("plugin.yml"));
        assertEquals("1.32.0-r" + Noms.REVISION, fiche.get("version"));
        assertEquals("reborn-combat-plugin-1.32.0-r" + Noms.REVISION + ".jar",
                Noms.fichier("reborn-combat-plugin", String.valueOf(fiche.get("version")), ""));
    }
}
