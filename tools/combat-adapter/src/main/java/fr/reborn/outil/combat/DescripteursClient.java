package fr.reborn.outil.combat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import java.util.Map;

/** Fiche du mod et fichiers de langue. */
final class DescripteursClient implements Etape {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    @Override
    public String nom() { return "Fiche du mod et langues"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        JsonObject f = GSON.fromJson(jar.texte("fabric.mod.json"), JsonObject.class);
        f.addProperty("id", Noms.ESPACE);
        f.addProperty("name", Noms.MOD);
        f.addProperty("version", Noms.versionClient(f.get("version").getAsString()));
        f.addProperty("description", "Le système de combat de Reborn : styles d'armes, gardes, parades et techniques.");
        JsonArray auteurs = new JsonArray();
        auteurs.add(Noms.AUTEUR);
        f.add("authors", auteurs);
        f.getAsJsonObject("depends").addProperty("minecraft", Noms.MINECRAFT);
        jar.texte("fabric.mod.json", GSON.toJson(f));
        j.fait("mod " + Noms.ESPACE + " " + f.get("version").getAsString() + ", Minecraft " + Noms.MINECRAFT);

        for (String l : new String[] {"fr_fr", "en_us"}) {
            String chemin = "assets/" + Noms.ESPACE + "/lang/" + l + ".json";
            Map<String, String> avant = jar.a(chemin)
                    ? GSON.fromJson(jar.texte(chemin), new TypeToken<Map<String, String>>() { }) : Map.of();
            jar.texte(chemin, GSON.toJson(Touches.langue(avant, l.equals("fr_fr"))));
        }
        j.fait("libellés des touches (français et anglais)");
    }
}
