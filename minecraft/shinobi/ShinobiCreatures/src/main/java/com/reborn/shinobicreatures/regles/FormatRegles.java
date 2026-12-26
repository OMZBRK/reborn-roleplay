package com.reborn.shinobicreatures.regles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.reborn.shinobicreatures.ValeurInvalide;
import com.reborn.shinobicreatures.espece.Catalogue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Les règles en JSON, dans les deux sens. Une seule lecture pour le disque et pour le panel : mêmes bornes partout. */
public final class FormatRegles {

    public static final int SCHEMA = 1;
    public static final int PLAFOND_JOUEUR_MAX = 15;
    public static final int PLAFOND_SERVEUR_MAX = 120;
    public static final int MONDES_MAX = 20;
    public static final int ZONES_MAX = 50;
    public static final int APPARITIONS_MAX = 8;
    private static final int COORDONNEE_MAX = 30_000_000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private FormatRegles() {}

    /* ================================================================ écriture */

    public static String ecrire(Regles r) {
        JsonObject o = new JsonObject();
        o.addProperty("schema", SCHEMA);
        o.addProperty("version", r.version());
        o.addProperty("modifieA", r.modifieA());
        o.addProperty("modifiePar", r.modifiePar());
        o.addProperty("pause", r.pause());
        contenu(o, r);
        return GSON.toJson(o) + "\n";
    }

    /** Plafonds, mondes, zones et groupes : la même forme dans le fichier et dans le détail envoyé au panel. */
    public static void contenu(JsonObject o, Regles r) {
        JsonObject plafonds = new JsonObject();
        plafonds.addProperty("joueur", r.plafondJoueur());
        plafonds.addProperty("serveur", r.plafondServeur());
        o.add("plafonds", plafonds);
        JsonArray mondes = new JsonArray();
        r.mondes().forEach(mondes::add);
        o.add("mondes", mondes);
        JsonArray zones = new JsonArray();
        for (ZoneInterdite z : r.zones()) {
            JsonObject j = new JsonObject();
            j.addProperty("nom", z.nom());
            j.addProperty("monde", z.monde());
            j.addProperty("x1", z.x1());
            j.addProperty("z1", z.z1());
            j.addProperty("x2", z.x2());
            j.addProperty("z2", z.z2());
            zones.add(j);
        }
        o.add("zonesInterdites", zones);
        JsonArray groupes = new JsonArray();
        r.groupes().forEach((g, liste) -> {
            JsonArray apparitions = new JsonArray();
            for (Apparition a : liste) {
                JsonObject j = new JsonObject();
                j.addProperty("espece", a.espece());
                j.addProperty("quantite", a.quantite());
                j.addProperty("habitat", a.habitat().name().toLowerCase(Locale.ROOT));
                j.addProperty("groupeMin", a.groupeMin());
                j.addProperty("groupeMax", a.groupeMax());
                j.addProperty("repeuplementMin", a.repeuplementMin());
                apparitions.add(j);
            }
            JsonObject j = new JsonObject();
            j.addProperty("id", g.id());
            j.add("apparitions", apparitions);
            groupes.add(j);
        });
        o.add("groupes", groupes);
    }

    /* ================================================================ lecture */

    /** Lit un fichier entier, ou lève {@link ValeurInvalide}. */
    public static Regles lire(String json) {
        try {
            JsonObject o = Champs.objet(JsonParser.parseString(json), "fichier");
            Champs.entier(o, "schema", SCHEMA, SCHEMA);
            JsonObject plafonds = Champs.objet(o.get("plafonds"), "plafonds");
            return new Regles(
                    Champs.entier(o, "version", 1, Integer.MAX_VALUE),
                    Champs.instant(o, "modifieA"),
                    Champs.texte(o, "modifiePar", 0, 40),
                    Champs.booleen(o, "pause"),
                    plafondJoueur(plafonds), plafondServeur(plafonds),
                    mondes(o), zones(o), groupes(o));
        } catch (JsonParseException | IllegalStateException | StackOverflowError e) {
            throw new ValeurInvalide("fichier : JSON mal écrit.");
        }
    }

    public static int plafondJoueur(JsonObject o) { return Champs.entier(o, "joueur", 0, PLAFOND_JOUEUR_MAX); }

    public static int plafondServeur(JsonObject o) { return Champs.entier(o, "serveur", 0, PLAFOND_SERVEUR_MAX); }

    public static List<String> mondes(JsonObject o) {
        List<String> noms = new ArrayList<>();
        for (JsonElement e : Champs.liste(o, "mondes", MONDES_MAX)) {
            String nom = Champs.texte(e, "mondes", 1, 128);
            if (!noms.contains(nom)) noms.add(nom);
        }
        return noms;
    }

    public static List<ZoneInterdite> zones(JsonObject o) {
        List<ZoneInterdite> zones = new ArrayList<>();
        for (JsonElement e : Champs.liste(o, "zonesInterdites", ZONES_MAX)) {
            JsonObject z = Champs.objet(e, "zonesInterdites");
            zones.add(new ZoneInterdite(Champs.texte(z, "nom", 1, 40), Champs.texte(z, "monde", 1, 128),
                    coordonnee(z, "x1"), coordonnee(z, "z1"), coordonnee(z, "x2"), coordonnee(z, "z2")));
        }
        return zones;
    }

    public static int coordonnee(JsonObject o, String nom) {
        return Champs.entier(o, nom, -COORDONNEE_MAX, COORDONNEE_MAX);
    }

    public static Map<GroupeBiomes, List<Apparition>> groupes(JsonObject o) {
        Map<GroupeBiomes, List<Apparition>> groupes = new EnumMap<>(GroupeBiomes.class);
        for (JsonElement e : Champs.liste(o, "groupes", GroupeBiomes.values().length)) {
            JsonObject g = Champs.objet(e, "groupes");
            String id = Champs.texte(g, "id", 1, 32);
            GroupeBiomes groupe = GroupeBiomes.parId(id);
            if (groupe == null) throw new ValeurInvalide("groupes : « " + id + " » n'existe pas.");
            if (groupes.containsKey(groupe)) throw new ValeurInvalide("groupes : « " + id + " » est là deux fois.");
            List<Apparition> liste = new ArrayList<>();
            for (JsonElement a : Champs.liste(g, "apparitions", APPARITIONS_MAX)) {
                Apparition lue = apparition(Champs.objet(a, "apparitions"));
                for (Apparition autre : liste) {
                    if (autre.espece().equals(lue.espece())) {
                        throw new ValeurInvalide("apparitions : « " + lue.espece() + " » est deux fois dans un groupe.");
                    }
                }
                liste.add(lue);
            }
            groupes.put(groupe, liste);
        }
        return groupes;
    }

    private static Apparition apparition(JsonObject o) {
        String espece = espece(o, "espece");
        double quantite = Champs.nombre(o, "quantite", 0.05, 10);
        Apparition.Habitat habitat = switch (Champs.texte(o, "habitat", 1, 20)) {
            case "surface" -> Apparition.Habitat.SURFACE;
            case "souterrain" -> Apparition.Habitat.SOUTERRAIN;
            default -> throw new ValeurInvalide("habitat : surface ou souterrain.");
        };
        int min = Champs.entier(o, "groupeMin", 1, 8);
        int max = Champs.entier(o, "groupeMax", 1, 8);
        if (min > max) throw new ValeurInvalide("groupeMin : plus grand que groupeMax.");
        return new Apparition(espece, quantite, habitat, min, max, Champs.entier(o, "repeuplementMin", 1, 1440));
    }

    public static String espece(JsonObject o, String nom) {
        String id = Champs.texte(o, nom, 1, 32);
        if (!Catalogue.ID.matcher(id).matches()) throw new ValeurInvalide(nom + " : nom de créature invalide.");
        return id;
    }
}
