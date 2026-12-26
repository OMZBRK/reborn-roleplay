package fr.reborn.hud.creature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.hud.creature.CreatureAnimation.Mode;
import fr.reborn.hud.creature.CreatureAnimation.Nom;
import fr.reborn.hud.creature.CreatureAnimation.Piste;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lit un modèle {@code assets/reborn/creatures/<id>.json} (§2 de {@code docs/technique/CREATURES.md}), le contrôle, et calcule
 * une fois pour toutes les sommets de chaque os. Un modèle hors bornes est refusé avec une phrase claire : seule son
 * espèce est perdue. Mêmes bornes que {@code tools/creatures/verifier.py}.
 */
final class CreatureLecteur {

    static final int OCTETS_MAX = 256 * 1024;
    static final int TEXTURE_MIN = 16, TEXTURE_MAX = 512;
    static final int OS_MAX = 48, CUBES_MAX = 160, FACES_MAX = 900, LOIN_MAX = 32;
    static final int ANIMATIONS_MAX = 16, CLES_MAX = 64;
    static final float DUREE_MIN = 0.05f, DUREE_MAX = 20f;
    static final float COORD_MAX = 128f, ROTATION_MAX = 1080f;
    static final float ECHELLE_MIN = 0.1f, ECHELLE_MAX = 4f, BOITE_MIN = 0.1f, BOITE_MAX = 8f;

    /** Le modèle sort des bornes. Le message est écrit au journal. */
    static final class Refus extends Exception {
        Refus(String message) { super(message, null, false, false); }
    }

    /**
     * Faces dans l'ordre nord, sud, est, ouest, haut, bas ; pour chaque coin, 1 = grand côté. Le premier coin reçoit (u1, v1),
     * puis (u1, v2), (u2, v2), (u2, v1) : sens inverse des aiguilles d'une montre, vu de dehors.
     */
    private static final String[] FACES = {"nord", "sud", "est", "ouest", "haut", "bas"};
    private static final int[][] COINS = {
        {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0}, {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1}, {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0},
        {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1}, {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}};
    private static final int[][] NORMALES = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    private int largeur, hauteur;
    private int cubes, faces, loin;

    private CreatureLecteur() {}

    /** @param nom nom du fichier, sans {@code .json} ; {@code pngLargeur} et {@code pngHauteur} : taille réelle de l'image */
    static CreatureEspece lire(String nom, String json, int pngLargeur, int pngHauteur) throws Refus {
        try {
            return new CreatureLecteur().tout(nom, JsonParser.parseString(json), pngLargeur, pngHauteur);
        } catch (RuntimeException e) {   // JSON mal formé, ou valeur d'un autre genre que prévu
            throw new Refus("fichier illisible (" + e.getMessage() + ")");
        }
    }

    private CreatureEspece tout(String nom, JsonElement racine, int pngLargeur, int pngHauteur) throws Refus {
        JsonObject o = objet(racine, "fichier");
        if (!"reborn-creature".equals(texte(o, "format"))) throw new Refus("ce n'est pas un modèle « reborn-creature »");
        if (nombre(o.get("version"), "version") != 1) throw new Refus("version " + o.get("version") + ", seule la 1 est connue");
        if (!CreaturePayload.nomValable(nom)) throw new Refus("nom de fichier : minuscules, chiffres et _ seulement, 32 au plus");
        if (!nom.equals(texte(o, "id"))) throw new Refus("id « " + texte(o, "id") + " », mais le fichier s'appelle « " + nom + " »");

        JsonArray texture = liste(o.get("texture"), "texture", 2);
        largeur = entier(texture.get(0), "texture");
        hauteur = entier(texture.get(1), "texture");
        if (!cote(largeur) || !cote(hauteur)) {
            throw new Refus("texture " + largeur + " × " + hauteur + " : puissances de deux, de " + TEXTURE_MIN + " à " + TEXTURE_MAX);
        }
        if (pngLargeur != largeur || pngHauteur != hauteur) {
            throw new Refus("PNG de " + pngLargeur + " × " + pngHauteur + ", " + largeur + " × " + hauteur + " annoncés");
        }
        float echelle = nombre(o.get("echelle"), "echelle", ECHELLE_MIN, ECHELLE_MAX);
        float[] boite = new float[3];
        JsonArray b = liste(o.get("boite"), "boite", 3);
        for (int i = 0; i < 3; i++) boite[i] = nombre(b.get(i), "boite", BOITE_MIN, BOITE_MAX);

        JsonArray os = liste(o.get("os"), "os", -1);
        int n = os.size();
        if (n == 0) throw new Refus("aucun os");
        if (n > OS_MAX) throw new Refus(n + " os, " + OS_MAX + " au plus");
        int[] parents = new int[n];
        float[] pivots = new float[n * 3], decalages = new float[n * 3], rotations = new float[n * 3];
        float[][] detail = new float[n][], simple = new float[n][];
        for (int i = 0; i < n; i++) {
            JsonObject un = objet(os.get(i), "os " + i);
            String ou = "os « " + texte(un, "nom") + " »";
            int parent = parents[i] = entier(un.get("parent"), ou + ", parent");
            if (parent < -1 || parent >= i) throw new Refus(ou + " : parent " + parent + ", il doit venir avant lui");
            trois(un.get("pivot"), ou + ", pivot", COORD_MAX, pivots, i * 3);
            trois(un.get("rotation"), ou + ", rotation", ROTATION_MAX, rotations, i * 3);
            for (int k = i * 3; k < i * 3 + 3; k++) {
                decalages[k] = pivots[k] - (parent < 0 ? 0 : pivots[parent * 3 + k % 3]);
                rotations[k] = (float) Math.toRadians(rotations[k]);
            }
            cubes(liste(un.get("cubes"), ou + ", cubes", -1), ou, pivots, i, detail, simple);
        }
        if (cubes > CUBES_MAX) throw new Refus(cubes + " cubes, " + CUBES_MAX + " au plus");
        if (faces > FACES_MAX) throw new Refus(faces + " faces, " + FACES_MAX + " au plus");
        if (faces == 0) throw new Refus("aucune face");
        if (loin > LOIN_MAX) throw new Refus(loin + " cubes dans la version simple, " + LOIN_MAX + " au plus");

        int regard = -1;
        JsonElement r = o.get("regard");
        if (r != null && !r.isJsonNull()) {
            regard = entier(r, "regard");
            if (regard < 0 || regard >= n) throw new Refus("regard : os " + regard + " inconnu");
        }
        return new CreatureEspece(nom, echelle, boite[0], boite[1], boite[2], regard, parents, decalages, rotations,
            detail, simple, animations(o.get("animations"), n));
    }

    private static boolean cote(int v) { return v >= TEXTURE_MIN && v <= TEXTURE_MAX && (v & (v - 1)) == 0; }

    /* ================================================================ cubes */

    private void cubes(JsonArray liste, String ou, float[] pivots, int i, float[][] detail, float[][] simple) throws Refus {
        List<float[]> tous = new ArrayList<>(), gros = new ArrayList<>();
        for (JsonElement e : liste) {
            if (++cubes > CUBES_MAX) continue;   // compté pour le message, plus rien à calculer
            JsonObject c = objet(e, ou + ", cube");
            float[] cotes = new float[6], origine = new float[3], rotation = new float[3];
            trois(c.get("de"), ou + ", cube", COORD_MAX, cotes, 0);
            trois(c.get("a"), ou + ", cube", COORD_MAX, cotes, 3);
            for (int k = 0; k < 3; k++) {
                if (cotes[k] > cotes[k + 3]) throw new Refus(ou + " : cube à l'envers (« de » plus grand que « a »)");
            }
            if (c.has("origine") != c.has("rotation")) throw new Refus(ou + " : « origine » et « rotation » vont ensemble");
            if (c.has("origine")) {
                trois(c.get("origine"), ou + ", origine", COORD_MAX, origine, 0);
                trois(c.get("rotation"), ou + ", rotation de cube", ROTATION_MAX, rotation, 0);
            }
            // sommet = origine + rotation × (coin − origine) − pivot de l'os
            Matrix4f m = new Matrix4f()
                .translation(origine[0] - pivots[i * 3], origine[1] - pivots[i * 3 + 1], origine[2] - pivots[i * 3 + 2])
                .rotateZYX((float) Math.toRadians(rotation[2]), (float) Math.toRadians(rotation[1]), (float) Math.toRadians(rotation[0]))
                .translate(-origine[0], -origine[1], -origine[2]);
            boolean brille = vrai(c, "brillant", ou), estLoin = vrai(c, "loin", ou);
            if (estLoin) loin++;
            for (Map.Entry<String, JsonElement> f : objet(c.get("faces"), ou + ", faces").entrySet()) {
                faces++;
                float[] face = face(f.getKey(), f.getValue(), ou, cotes, m, brille);
                tous.add(face);
                if (estLoin) gros.add(face);
            }
        }
        detail[i] = bout(tous);
        simple[i] = bout(gros);
    }

    private float[] face(String nom, JsonElement valeur, String ou, float[] cotes, Matrix4f m, boolean brille) throws Refus {
        int f = 0;
        while (f < FACES.length && !FACES[f].equals(nom)) f++;
        if (f == FACES.length) throw new Refus(ou + " : face « " + nom + " » inconnue");
        JsonArray uv = liste(valeur, ou + ", face " + nom, 4);
        float[] t = new float[4];
        for (int k = 0; k < 4; k++) {
            t[k] = nombre(uv.get(k), ou + ", face " + nom);
            if (t[k] < 0 || t[k] > (k % 2 == 0 ? largeur : hauteur)) throw new Refus(ou + " : face " + nom + " hors de la texture");
        }
        float[] face = new float[CreatureEspece.FACE];
        Vector3f p = m.transformDirection(new Vector3f(NORMALES[f][0], NORMALES[f][1], NORMALES[f][2])).normalize();
        face[0] = p.x;
        face[1] = p.y;
        face[2] = p.z;
        face[3] = brille ? 1 : 0;
        for (int coin = 0; coin < 4; coin++) {
            int c = coin * 3, ici = 4 + coin * 5;
            m.transformPosition(p.set(cotes[COINS[f][c] * 3], cotes[COINS[f][c + 1] * 3 + 1], cotes[COINS[f][c + 2] * 3 + 2]));
            face[ici] = p.x;
            face[ici + 1] = p.y;
            face[ici + 2] = p.z;
            face[ici + 3] = t[coin < 2 ? 0 : 2] / largeur;
            face[ici + 4] = t[coin == 0 || coin == 3 ? 1 : 3] / hauteur;
        }
        return face;
    }

    private static float[] bout(List<float[]> faces) {
        float[] tout = new float[faces.size() * CreatureEspece.FACE];
        for (int i = 0; i < faces.size(); i++) System.arraycopy(faces.get(i), 0, tout, i * CreatureEspece.FACE, CreatureEspece.FACE);
        return tout;
    }

    /* ================================================================ animations */

    private static CreatureAnimation[] animations(JsonElement e, int nombreOs) throws Refus {
        CreatureAnimation[] toutes = new CreatureAnimation[Nom.values().length];
        if (e == null) return toutes;
        JsonObject o = objet(e, "animations");
        if (o.size() > ANIMATIONS_MAX) throw new Refus(o.size() + " animations, " + ANIMATIONS_MAX + " au plus");
        for (Nom nom : Nom.values()) {
            String cle = nom.name().toLowerCase(Locale.ROOT);
            if (!o.has(cle)) continue;
            String ou = "animation « " + cle + " »";
            JsonObject a = objet(o.get(cle), ou);
            float duree = nombre(a.get("duree"), ou + ", duree", DUREE_MIN, DUREE_MAX);
            Mode mode = switch (texte(a, "mode")) {
                case "boucle" -> Mode.BOUCLE;
                case "une_fois" -> Mode.UNE_FOIS;
                case "fige" -> Mode.FIGE;
                default -> throw new Refus(ou + " : mode « " + texte(a, "mode") + " » inconnu");
            };
            JsonArray pistes = liste(a.get("pistes"), ou + ", pistes", -1);
            Piste[] lues = new Piste[pistes.size()];
            for (int i = 0; i < lues.length; i++) lues[i] = piste(objet(pistes.get(i), ou + ", piste"), ou, duree, nombreOs);
            toutes[nom.ordinal()] = new CreatureAnimation(duree, mode, lues);
        }
        return toutes;
    }

    private static Piste piste(JsonObject p, String ou, float duree, int nombreOs) throws Refus {
        int os = entier(p.get("os"), ou + ", os");
        if (os < 0 || os >= nombreOs) throw new Refus(ou + " : os " + os + " inconnu");
        String canal = texte(p, "canal");
        boolean rotation = "rotation".equals(canal);
        if (!rotation && !"position".equals(canal)) throw new Refus(ou + " : canal « " + canal + " » inconnu");
        JsonArray cles = liste(p.get("cles"), ou + ", clés", -1);
        int n = cles.size();
        if (n == 0 || n > CLES_MAX) throw new Refus(ou + " : " + n + " clés dans une piste, de 1 à " + CLES_MAX);
        float[] instants = new float[n], valeurs = new float[n * 3];
        float borne = rotation ? ROTATION_MAX : COORD_MAX;
        for (int i = 0; i < n; i++) {
            JsonArray cle = liste(cles.get(i), ou + ", clé", 4);
            instants[i] = nombre(cle.get(0), ou + ", temps d'une clé", 0, duree);
            if (i > 0 && instants[i] <= instants[i - 1]) throw new Refus(ou + " : les temps des clés doivent augmenter");
            for (int k = 0; k < 3; k++) {
                float v = nombre(cle.get(k + 1), ou + ", clé", -borne, borne);
                valeurs[i * 3 + k] = rotation ? (float) Math.toRadians(v) : v;
            }
        }
        return new Piste(os, rotation, instants, valeurs);
    }

    /* ================================================================ valeurs du JSON */

    private static JsonObject objet(JsonElement e, String ou) throws Refus {
        if (e == null || !e.isJsonObject()) throw new Refus(ou + " : objet attendu");
        return e.getAsJsonObject();
    }

    private static JsonArray liste(JsonElement e, String ou, int taille) throws Refus {
        if (e == null || !e.isJsonArray() || taille >= 0 && e.getAsJsonArray().size() != taille) {
            throw new Refus(ou + " : liste" + (taille < 0 ? "" : " de " + taille + " valeurs") + " attendue");
        }
        return e.getAsJsonArray();
    }

    private static String texte(JsonObject o, String champ) throws Refus {
        JsonElement e = o.get(champ);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new Refus(champ + " : texte attendu");
        return e.getAsString();
    }

    private static boolean vrai(JsonObject o, String champ, String ou) throws Refus {
        JsonElement e = o.get(champ);
        if (e == null) return false;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw new Refus(ou + ", " + champ + " : vrai ou faux attendu");
        return e.getAsBoolean();
    }

    private static float nombre(JsonElement e, String ou) throws Refus {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new Refus(ou + " : nombre attendu");
        float v = (float) e.getAsDouble();
        if (!Float.isFinite(v)) throw new Refus(ou + " : nombre attendu");
        return v;
    }

    private static float nombre(JsonElement e, String ou, float mini, float maxi) throws Refus {
        float v = nombre(e, ou);
        if (v < mini || v > maxi) throw new Refus(ou + " : " + v + ", il faut entre " + mini + " et " + maxi);
        return v;
    }

    private static int entier(JsonElement e, String ou) throws Refus {
        float v = nombre(e, ou);
        if (v != (int) v) throw new Refus(ou + " : nombre entier attendu");
        return (int) v;
    }

    private static void trois(JsonElement e, String ou, float borne, float[] cible, int de) throws Refus {
        JsonArray a = liste(e, ou, 3);
        for (int i = 0; i < 3; i++) cible[de + i] = nombre(a.get(i), ou, -borne, borne);
    }
}
