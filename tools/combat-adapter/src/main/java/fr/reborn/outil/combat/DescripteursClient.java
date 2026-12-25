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
    /**
     * Le serveur joue ce son à la prise du style 9. Un seul Byakugan, celui de Reborn : l'événement rend le son que les autres
     * styles à mains nues jouent (mailles, 0,7 et 1,15 chez le développeur ; il envoie celui-ci à 0,9 et 1).
     */
    private static final String EVEIL = "juken.byakugan",
            PRISE = "{\"sounds\":[{\"name\":\"minecraft:item.armor.equip_chain\",\"type\":\"event\",\"volume\":0.78,\"pitch\":1.15}]}";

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

        String langues = "assets/" + Noms.ESPACE + "/lang/", fr = langues + "fr_fr.json";
        Map<String, String> avant = jar.a(fr) ? GSON.fromJson(jar.texte(fr), new TypeToken<Map<String, String>>() { }) : Map.of();
        String libelles = GSON.toJson(Touches.langue(avant));
        jar.texte(fr, libelles);
        jar.texte(langues + "en_us.json", libelles);
        j.fait("libellés des touches en français, jeu en anglais compris");

        String sons = "assets/" + Noms.ESPACE + "/sounds.json";
        JsonObject o = jar.a(sons) ? GSON.fromJson(jar.texte(sons), JsonObject.class) : new JsonObject();
        if (o.has(EVEIL)) {
            o.add(EVEIL, GSON.fromJson(PRISE, JsonObject.class));
            jar.texte(sons, GSON.toJson(o));
            jar.entrees.remove("assets/" + Noms.ESPACE + "/sounds/juken/byakugan.ogg");   // plus joué
            j.fait("prendre le Juken : même son que les autres styles, celui du Byakugan est coupé");
        }
    }
}
