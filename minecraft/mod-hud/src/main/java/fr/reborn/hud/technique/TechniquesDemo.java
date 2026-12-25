package fr.reborn.hud.technique;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Données et petit serveur simulé des bancs ({@code REBORN_FICHE_DEBUG}, {@code REBORN_TECHNIQUES_DEBUG}), <b>jamais
 * utilisés en jeu</b> : les identifiants et les noms du combat, pour voir les vraies images et les vraies longueurs ;
 * descriptions d'exemple, l'une aussi longue que la plus longue du catalogue, une autre à la limite du serveur (300).
 *
 * <p>Emplacements libres et sans délai, comme en ligne ; un cas « empl_rang_ » joue un serveur qui répartit par rang, avec un
 * délai de 7 jours, et ne dit rien de « libre ».
 */
public final class TechniquesDemo {

    private static final String[][] CONNUES = {
        // id, nom, rang, nature, style, description
        {"katon_souffle", "Katon : Souffle de feu", "D", "Katon", null, "Une langue de feu devant toi, courte et large. Elle repousse et enflamme ce qu'elle touche."},
        {"suiton_balles", "Suiton : Balles d'eau", "D", "Suiton", null, "Trois projectiles d'eau rapides, l'un après l'autre."},
        {"y", "Dégainage éclair", "D", null, "Katana", "La lame sort du fourreau et coupe dans le même geste."},
        {"poing_crit", "Tourbillon", "D", null, "Poings", "Tu fauches les jambes, puis le talon remonte."},
        {"katon_boule", "Katon : Boule de feu suprême", "C", "Katon", null, "Une boule de feu qui grossit en avançant et explose au contact. La technique de tous les enfants du clan, et celle que l'on craint encore à l'âge adulte."},
        {"suiton_canon", "Suiton : Canon d'eau", "C", "Suiton", null, "Un jet d'eau tendu qui perce les barrières de terre."},
        {"doton_colosse", "Doton : Poing du colosse", "C", "Doton", null, "Un poing de roche sort du sol et suit le tien."},
        {"futon_vide", "Futon : Souffle du vide", "C", "Futon", null, "Tu aspires l'air devant toi, puis tu le relâches d'un coup : la rafale couche les arbustes, éteint les flammes et repousse tout ce qui n'est pas ancré au sol. Plus ta cible est proche, plus elle recule."},
        {"raiton_orbe", "Raiton : Orbe foudroyant", "C", "Raiton", null, "Une sphère d'éclairs lente, qui engourdit ceux qu'elle frôle."},
        {"xxy", "Taille croisée", "C", null, "Katana", "Deux tailles croisées puis un pas en avant."},
        {"tanto_brise", "Danse des lames", "C", null, "Tanto", "La lame passe sous la garde, encore et encore."},
        {"claw_prise", "Prise de la bête", "C", null, "Griffes", "Attrape ta cible et la jette au sol."},
        {"katon_eruption", "Katon : Éruption", "B", "Katon", null, "Le sol s'ouvre sous ta cible et la projette en l'air."},
        {"dash_y", "Brise rigide", "B", null, "Katana", "Tu traverses ta cible en une seule taille."},
        {"katon_meteores", "Katon : Pluie de météores", "A", "Katon", null, "Des rochers en feu tombent sur une large zone."},
        {"katon_soleil", "Katon : Astre ardent", "S", "Katon", null, "Un astre de feu descend lentement, puis tout disparaît."},
        {"raiton_jugement", "Raiton : Jugement du tonnerre", "S", "Raiton", null, "Le ciel se couvre au-dessus de ta cible, puis la foudre tombe trois fois au même endroit. Le premier éclair cloue au sol, les deux autres frappent ceux qui n'ont pas fui. Tu restes immobile jusqu'au dernier, et le tonnerre s'entend d'un bout à l'autre de la vallée. Personne n'oublie qui l'a lancé."},
    };

    /** Posées sans être connues (oubliée, refermée dans l'arbre, retirée du jeu) : id, nom, rang. */
    private static final String[][] AUTRES = {
        {"doton_steles", "Doton : Chute des stèles", "C"}, {"poing_xxy", "Poings jumeaux", "C"}, {"suiton_brume", "Suiton : Voile de brume", null}};

    private static final String LIBRE = "katon_boule suiton_balles katon_soleil raiton_jugement dash_y xxy raiton_orbe katon_souffle",
        PAR_RANG = "D:katon_souffle D:suiton_balles C:katon_boule C:xxy B:katon_eruption B:dash_y A:katon_meteores S:katon_soleil";

    /** Une case : son rang (répartition par rang, sinon vide), sa technique (vide si aucune, suivie de « ! » si perdue). */
    private static List<String[]> cases = List.of();
    private static boolean libre;
    private static int jetons;
    private static long prochain;
    private static String verrou;
    /** Libre : aucune technique connue. Par rang : aucune au-dessus du rang D. */
    private static boolean debutant;
    /** Demandes reçues, pour les bancs qui vérifient ce que le mod envoie. */
    public static final List<String> DEMANDES = new ArrayList<>();

    private TechniquesDemo() {}

    /** Installe l'état d'un cas et l'envoie comme le ferait le serveur. */
    public static void charger(String cas) {
        libre = !cas.startsWith("empl_rang_");
        String pose = switch (cas) {
            case "empl_vide" -> "katon_souffle suiton_balles katon_soleil - katon_eruption - - -";
            case "empl_perdue", "empl_perdue_choix" -> "katon_souffle poing_crit doton_steles! xxy katon_eruption dash_y - -";
            case "empl_retiree" -> "katon_souffle poing_crit suiton_brume! xxy katon_eruption dash_y - -";
            case "empl_fermee" -> "katon_souffle poing_crit poing_xxy xxy katon_eruption - - -";
            case "empl_neuf", "empl_aucune" -> "- - - - - - - -";
            case "empl_rang_neuf", "empl_rang_aucune" -> "D: D: C: C: B: B: A: S:";
            default -> libre ? LIBRE : PAR_RANG;
        };
        cases = new ArrayList<>();
        for (String s : pose.split(" ")) cases.add(libre ? new String[] {"", s.equals("-") ? "" : s} : s.split(":", 2));
        jetons = cas.equals("empl_sans_jeton") ? 0 : cas.equals("empl_jetons") ? 2 : 1;
        prochain = cas.equals("empl_rang_delai") ? (3 * 24 + 4) * 3_600_000L : 0L;
        verrou = cas.equals("empl_combat") ? "Tu es en combat (encore 12 s)." : null;
        debutant = cas.endsWith("_aucune");
        DEMANDES.clear();
        TechniquesClient.debugOublier();
        TechniquesClient.debugServeur(TechniquesDemo::demande);
        envoyer("barre");
        envoyer("etat");
    }

    /** Plus de serveur simulé : l'état d'un ancien serveur. */
    public static void eteindre() {
        TechniquesClient.debugServeur(null);
        TechniquesClient.debugOublier();
    }

    private static void envoyer(String type) {
        JsonObject o = JsonParser.parseString("{\"v\":1,\"actif\":true}").getAsJsonObject();
        o.addProperty("t", type);
        o.addProperty("delai", libre ? 0 : 7);
        if (libre) o.addProperty("libre", true);
        JsonArray l = new JsonArray();
        for (String[] c : cases) {
            JsonObject k = new JsonObject();
            String id = c[1].replace("!", "");
            String[] t = decrite(id);
            if (!libre) k.addProperty("r", c[0]);
            else if (t != null && t[2] != null) k.addProperty("r", t[2]);
            if (!id.isEmpty()) {
                k.addProperty("id", id);
                if (t != null) k.addProperty("nom", t[1]);
                if (c[1].endsWith("!")) k.addProperty("perdu", true);
            }
            l.add(k);
        }
        o.add("cases", l);
        o.addProperty("jetons", jetons);
        o.addProperty("prochain", prochain);
        if (verrou != null) o.addProperty("verrou", verrou);
        JsonArray t = new JsonArray();
        for (String[] c : CONNUES) {
            if (debutant && (libre || !c[2].equals("D"))) continue;
            JsonObject k = new JsonObject();
            k.addProperty("id", c[0]);
            k.addProperty("nom", c[1]);
            k.addProperty("r", c[2]);
            if (c[3] != null) k.addProperty("nature", c[3]);
            if (c[4] != null) k.addProperty("style", c[4]);
            k.addProperty("desc", c[5]);
            t.add(k);
        }
        o.add("techniques", t);
        TechniquesClient.debugRecevoir(o.toString());
    }

    /** Sa ligne (id, nom, rang…), ou null. */
    private static String[] decrite(String id) {
        for (String[][] l : new String[][][] {CONNUES, AUTRES}) for (String[] c : l) if (c[0].equals(id)) return c;
        return null;
    }

    /** Le joueur est mis à terre ({@code raison}) ou relevé (null) : comme le vrai serveur, sans le dire à l'écran. */
    public static void verrouiller(String raison) { verrou = raison; }

    /** Le staff repasse les cases sans rang : le même personnage, un autre réglage du serveur. */
    public static void liberer() {
        libre = true;
        prochain = 0L;
        envoyer("barre");
        envoyer("etat");
    }

    /** Une case vidée par le staff : seule la barre repart. */
    public static void vider(int n) {
        cases.get(n)[1] = "";
        envoyer("barre");
    }

    /** Ce que ferait le serveur, sans ses règles : les bancs montrent l'écran, les règles ont leurs tests. */
    private static void demande(JsonObject o) {
        DEMANDES.add(o.toString());
        String a = o.get("a").getAsString();
        if (a.equals("ouvrir")) { envoyer("etat"); return; }
        if (verrou != null) {
            JsonObject r = JsonParser.parseString("{\"v\":1,\"t\":\"avis\",\"ok\":false}").getAsJsonObject();
            r.addProperty("texte", verrou);
            TechniquesClient.debugRecevoir(r.toString());
            return;
        }
        int n = o.get("c").getAsInt();
        if (a.equals("poser")) {
            boolean change = !cases.get(n)[1].isEmpty() && !cases.get(n)[1].endsWith("!");
            cases.get(n)[1] = o.get("id").getAsString();
            if (change) {
                jetons--;
                prochain = libre ? 0L : 7 * 86_400_000L;
            }
        } else {
            String[] b = cases.get(o.get("d").getAsInt());
            cases.set(o.get("d").getAsInt(), cases.get(n));
            cases.set(n, b);
        }
        envoyer("barre");
        envoyer("etat");
    }
}
