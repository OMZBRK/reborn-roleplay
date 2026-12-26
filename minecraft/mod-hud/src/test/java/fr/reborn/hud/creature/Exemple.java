package fr.reborn.hud.creature;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Le petit modèle d'essai du dépôt, converti par {@code tools/creatures/convertir.py}. */
final class Exemple {

    static final Path DOSSIER = Path.of("../../tools/creatures/exemple/assets/reborn");

    static String texte() {
        try {
            return Files.readString(DOSSIER.resolve("creatures/cube.json"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonObject json() { return JsonParser.parseString(texte()).getAsJsonObject(); }

    static CreatureEspece espece() {
        try {
            return CreatureLecteur.lire("cube", texte(), 16, 16);
        } catch (CreatureLecteur.Refus e) {
            throw new AssertionError(e);
        }
    }

    private Exemple() {}
}
