package fr.reborn.hud.modele;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lit {@code modeles/<forme>.json} (section « Modèles et armures » de {@code docs/technique/MOD_HUD.md}), le contrôle et calcule
 * ses faces. Un fichier faux est refusé avec une phrase claire : seule cette forme est perdue.
 */
final class FormeLecteur {

    static final int OCTETS_MAX = 4 << 20, CUBES_MAX = 4096;
    private static final float COORD_MAX = 512, GONFLE_MAX = 16, UV_MAX = 8192;

    /** Le fichier ne convient pas. Le message est écrit au journal. */
    static final class Refus extends Exception {
        Refus(String message) { super(message, null, false, false); }
    }

    private FormeLecteur() {}

    static Forme lire(String nom, String json) throws Refus {
        try {
            return tout(nom, JsonParser.parseString(json));
        } catch (RuntimeException e) {   // JSON mal formé, ou valeur d'un autre genre que prévu
            throw new Refus("fichier illisible (" + e.getMessage() + ")");
        }
    }

    private static Forme tout(String nom, JsonElement racine) throws Refus {
        JsonObject o = objet(racine, "fichier");
        if (!o.has("format") || nombre(o.get("format"), "format", 0, 1000) != 1) throw new Refus("« format » " + o.get("format") + ", seul le 1 est connu");
        float[] uv = nombres(o.get("uv"), "uv", 2, 1, UV_MAX);
        List<Forme.Groupe> groupes = new ArrayList<>();
        List<Cube> cubes = new ArrayList<>();
        boolean armure = false, ordinaire = false;
        for (JsonElement e : liste(o.get("groupes"), "groupes")) {
            JsonObject g = objet(e, "groupe " + groupes.size());
            String ou = "groupe « " + texte(g, "nom", String.valueOf(groupes.size())) + " »";
            String cleOs = texte(g, "os", null), cleRole = texte(g, "role", "rigide");
            Forme.Os os = cleOs == null ? null : Forme.Os.de(cleOs);
            if (cleOs != null && os == null) throw new Refus(ou + " : os « " + cleOs + " » inconnu");
            Forme.Role role = Forme.Role.de(cleRole);
            if (role == null) throw new Refus(ou + " : rôle « " + cleRole + " » inconnu");
            if (os == null) ordinaire = true;
            else armure = true;
            if (os != null) accorder(ou, os, role);
            List<Cube> siens = new ArrayList<>();
            for (JsonElement c : liste(g.get("cubes"), ou + ", cubes")) {
                if (cubes.size() == CUBES_MAX) throw new Refus("plus de " + CUBES_MAX + " cubes");
                Cube cube = cube(objet(c, ou + ", cube"), ou + ", cube " + siens.size());
                siens.add(cube);
                cubes.add(cube);
            }
            boolean yeux = g.has("cache_1p") && g.get("cache_1p").getAsBoolean();
            groupes.add(new Forme.Groupe(texte(g, "nom", ""), os, role, yeux, siens));
        }
        if (cubes.isEmpty()) throw new Refus("aucun cube");
        if (armure && ordinaire) throw new Refus("certains groupes ont un « os », d'autres non");
        int images = o.has("images") ? (int) nombre(o.get("images"), "images", 1, 256) : 1;
        Rangement rangement = Rangement.faire(cubes, (int) uv[0], (int) uv[1], images);
        if (rangement.largeur > UV_MAX || rangement.hauteur * (long) images > UV_MAX) throw new Refus("image trop grande une fois rangée (" + rangement.largeur + " × " + rangement.hauteur + ", " + images + " fois)");
        Maillage objet = Maillage.objet(cubes, rangement.largeur, rangement.hauteur);
        if (objet.nombre() == 0) throw new Refus("aucune face");
        Set<String> couvre = null;
        if (o.has("couvre")) {
            couvre = new HashSet<>();
            for (JsonElement e : liste(o.get("couvre"), "couvre")) {
                if (!Forme.COUCHES.contains(e.getAsString())) throw new Refus("couvre : « " + e.getAsString() + " » inconnu");
                couvre.add(e.getAsString());
            }
        }
        return new Forme(nom, affichage(o.get("affichage")), o.has("affichage_dos") ? affichage(o.get("affichage_dos")) : null, rangement, objet,
            armure ? ArmureForme.batir(groupes, rangement.largeur, rangement.hauteur, couvre) : null, Forme.bornes(objet));
    }

    /** Un rôle n'a de sens que sur son os. */
    private static void accorder(String ou, Forme.Os os, Forme.Role role) throws Refus {
        boolean bon = switch (role) {
            case RIGIDE -> true;
            case EPAULE, AVANT_BRAS -> os.bras();
            case MOLLET -> os.jambe();
            default -> os == Forme.Os.BUSTE;
        };
        if (!bon) throw new Refus(ou + " : le rôle « " + role.cle + " » ne va pas avec l'os « " + os.cle + " »");
    }

    private static Cube cube(JsonObject c, String ou) throws Refus {
        float[] de = nombres(c.get("de"), ou + ", de", 3, -COORD_MAX, COORD_MAX), a = nombres(c.get("a"), ou + ", a", 3, -COORD_MAX, COORD_MAX);
        float gonfle = c.has("gonfle") ? nombre(c.get("gonfle"), ou + ", gonfle", -GONFLE_MAX, GONFLE_MAX) : 0;
        for (int i = 0; i < 3; i++) {
            if (de[i] > a[i]) throw new Refus(ou + " à l'envers (« de » plus grand que « a »)");
            de[i] -= gonfle;
            a[i] += gonfle;
        }
        float[] rot = c.has("rot") ? nombres(c.get("rot"), ou + ", rot", 3, -3600, 3600) : new float[3];
        float[] pivot = c.has("pivot") ? nombres(c.get("pivot"), ou + ", pivot", 3, -COORD_MAX, COORD_MAX) : new float[]{8, 8, 8};
        int lumiere = c.has("lumiere") ? (int) nombre(c.get("lumiere"), ou + ", lumiere", 0, 15) : 0;
        float[][] faces = new float[6][];
        JsonObject f = objet(c.get("faces"), ou + ", faces");
        for (String cle : f.keySet()) {
            int i = 0;
            while (i < 6 && !Cube.FACES[i].equals(cle)) i++;
            if (i == 6) throw new Refus(ou + " : face « " + cle + " » inconnue");
            JsonArray l = liste(f.get(cle), ou + ", face " + cle);
            if (l.size() != 4 && l.size() != 5) throw new Refus(ou + ", face " + cle + " : 4 ou 5 nombres attendus, " + l.size() + " lus");
            faces[i] = new float[5];
            for (int k = 0; k < 4; k++) faces[i][k] = nombre(l.get(k), ou + ", face " + cle, -UV_MAX, UV_MAX);
            float tour = l.size() == 5 ? nombre(l.get(4), ou + ", face " + cle, -360, 360) : 0;
            if (tour % 90 != 0) throw new Refus(ou + ", face " + cle + " : rotation " + tour + ", seuls 0, 90, 180 et 270 existent");
            faces[i][4] = ((int) tour / 90 + 4) & 3;
        }
        return new Cube(de, a, pivot, rot, lumiere, faces);
    }

    /** Mêmes réglages, mêmes bornes et même repli de la main gauche que dans un modèle du jeu. */
    private static Map<ItemDisplayContext, ItemTransform> affichage(JsonElement e) throws Refus {
        Map<ItemDisplayContext, ItemTransform> r = new EnumMap<>(ItemDisplayContext.class);
        if (e == null || e.isJsonNull()) return r;
        JsonObject o = objet(e, "affichage");
        for (ItemDisplayContext ou : ItemDisplayContext.values()) {
            JsonElement un = o.get(ou.getSerializedName());
            if (un == null || !un.isJsonObject() || un.getAsJsonObject().isEmpty()) continue;
            JsonObject t = un.getAsJsonObject();
            String quoi = "affichage " + ou.getSerializedName();
            float[] tour = t.has("rotation") ? nombres(t.get("rotation"), quoi, 3, -3600, 3600) : new float[3];
            float[] place = t.has("translation") ? nombres(t.get("translation"), quoi, 3, -4096, 4096) : new float[3];
            float[] taille = t.has("scale") ? nombres(t.get("scale"), quoi, 3, -64, 64) : new float[]{1, 1, 1};
            for (int i = 0; i < 3; i++) {
                place[i] = Math.clamp(place[i] / 16, -5f, 5f);
                taille[i] = Math.clamp(taille[i], -4f, 4f);
            }
            r.put(ou, new ItemTransform(new Vector3f(tour), new Vector3f(place), new Vector3f(taille)));
        }
        repli(r, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
        repli(r, ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
        return r;
    }

    private static void repli(Map<ItemDisplayContext, ItemTransform> r, ItemDisplayContext gauche, ItemDisplayContext droite) {
        if (!r.containsKey(gauche) && r.containsKey(droite)) r.put(gauche, r.get(droite));
    }

    /* ================================================================ lecture stricte */

    private static JsonObject objet(JsonElement e, String quoi) throws Refus {
        if (e == null || !e.isJsonObject()) throw new Refus(quoi + " : objet attendu");
        return e.getAsJsonObject();
    }

    private static JsonArray liste(JsonElement e, String quoi) throws Refus {
        if (e == null || !e.isJsonArray()) throw new Refus(quoi + " : liste attendue");
        return e.getAsJsonArray();
    }

    private static String texte(JsonObject o, String cle, String absent) {
        JsonElement e = o.get(cle);
        return e == null || e.isJsonNull() ? absent : e.getAsString();
    }

    private static float nombre(JsonElement e, String quoi, float min, float max) throws Refus {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new Refus(quoi + " : nombre attendu");
        float v = e.getAsFloat();
        if (!(v >= min && v <= max)) throw new Refus(quoi + " : " + v + " hors de " + min + " à " + max);
        return v;
    }

    private static float[] nombres(JsonElement e, String quoi, int combien, float min, float max) throws Refus {
        JsonArray l = liste(e, quoi);
        if (l.size() != combien) throw new Refus(quoi + " : " + combien + " nombres attendus, " + l.size() + " lus");
        float[] r = new float[combien];
        for (int i = 0; i < combien; i++) r[i] = nombre(l.get(i), quoi, min, max);
        return r;
    }
}
