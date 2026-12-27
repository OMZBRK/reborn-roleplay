package fr.reborn.hud.staff;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.reborn.hud.menu.RebornSounds;
import net.minecraft.client.gui.components.EditBox;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static fr.reborn.hud.staff.GardeArt.*;

/**
 * Outil « Jetons » du volet : choisir un joueur (en ligne ou non), un type de jeton, une quantité, donner. Le serveur
 * refait tous les contrôles et écrit le don au journal (messages {@code jetons} et {@code jetons_donner},
 * PLUGINS_REFERENCE §4 bis). L'outil n'apparaît que si le serveur l'annonce dans son instantané.
 */
final class GardeJetons {

    private static final int[] QUANTITES = {1, 2, 3, 5, 10};
    private static final int LIGNES_MAX = 8;

    private final StaffScreen s;
    private EditBox recherche, motif;
    private String type = "technique", uuid, perso;
    /** Personnage visé par le résultat cliqué : la recherche trouve un personnage, pas un compte. */
    private String pidVoulu = "";
    private int n = 1, req;
    private long modifAt = -1, demandeAt;
    /** Demande en attente de réponse : le bouton est éteint, pour ne pas donner deux fois. */
    private String enAttente;
    private long envoyeAt;
    /** Le bouton reste éteint ce temps-là même si la réponse est déjà là : un double clic n'est qu'un don. */
    private static final long REPOS_MS = 600, SILENCE_MS = 5000;

    GardeJetons(StaffScreen s) { this.s = s; }

    void init() {
        recherche = s.box(recherche, "Nom, pseudo ou #N°", 40);
        recherche.setResponder(v -> modifAt = System.currentTimeMillis());
        motif = s.box(motif, "Facultatif, inscrit au journal", 160);
    }

    /** Le serveur connaît-il l'outil ? */
    static boolean disponible(JsonObject snap) { return snap != null && snap.has("jetons"); }

    static int gradeMin(JsonObject snap) { return disponible(snap) ? StaffScreen.num(snap.getAsJsonObject("jetons"), "min") : 2; }

    private static int max(JsonObject snap) { return disponible(snap) ? StaffScreen.num(snap.getAsJsonObject("jetons"), "max") : 10; }

    String resume(JsonObject snap) {
        return StaffScreen.grade(snap) < gradeMin(snap) ? "Réservé au grade " + StaffScreen.gradeName(gradeMin(snap)) + " et plus"
                : "Technique et réinitialisation des stats";
    }

    void ouvrir() {
        if (uuid == null) s.setFocused(recherche);
    }

    /** Joueur choisi : dans la liste de l'outil, ou par l'action « Donner des jetons… » d'une fiche. */
    void choisir(JsonObject p) {
        uuid = StaffScreen.str(p, "uuid");
        pidVoulu = StaffClient.normPid(StaffScreen.str(p, "pid"));
        perso = null;
        enAttente = null;
        recherche.setValue("");
        s.setFocused(null);
        s.scroll = 0;
        demander();
    }

    private void demander() {
        demandeAt = System.currentTimeMillis();
        JsonObject o = new JsonObject();
        o.addProperty("a", "jetons");
        o.addProperty("t", uuid);
        StaffClient.send(o);
    }

    void tick() {
        if (modifAt > 0 && System.currentTimeMillis() - modifAt > 300) {
            modifAt = -1;
            String q = recherche.getValue().trim();
            if (q.length() >= 2) {
                JsonObject o = new JsonObject();
                o.addProperty("a", "cherche");
                o.addProperty("q", q);
                o.addProperty("req", --req);   // négatif : jamais confondu avec la recherche de l'onglet Joueurs
                StaffClient.send(o);
            }
        }
        JsonObject j = StaffClient.jetons(), d = j == null || !j.has("dernier") ? null : j.getAsJsonObject("dernier");
        if (enAttente != null && d != null && enAttente.equals(StaffScreen.str(d, "req"))) {
            enAttente = null;
            if (StaffScreen.bool(d, "ok")) { n = 1; motif.setValue(""); RebornSounds.confirm(); }
            else RebornSounds.deny();
        }
        if (enAttente != null && System.currentTimeMillis() - envoyeAt > SILENCE_MS) {
            enAttente = null;
            StaffClient.toast("Pas de réponse du serveur. Vérifie le solde avant de recommencer.");
            if (uuid != null) demander();
        }
    }

    private boolean occupe() { return enAttente != null || System.currentTimeMillis() - envoyeAt < REPOS_MS; }

    /** Réponse {@code jetons} du compte choisi, ou null tant qu'elle n'est pas arrivée. */
    private JsonObject etat() {
        JsonObject j = StaffClient.jetons();
        return j != null && uuid != null && uuid.equals(StaffScreen.str(j, "uuid")) ? j : null;
    }

    /* ================================================================ dessin */

    int corps(JsonObject snap, int y) {
        GardeArt.Pinceau pz = s.pz;
        int ix = s.ix(), iw = s.iw();
        int min = gradeMin(snap);
        if (StaffScreen.grade(snap) < min) return s.vide(y, "Réservé au grade " + StaffScreen.gradeName(min) + " et plus.", null);
        if (uuid == null) return joueurs(snap, y);

        JsonObject e = etat();
        pz.texte("Joueur", ix, y + 4, 12, GRIS, false);
        float w = pz.largeur("Changer", 12, false);
        s.motCouleur("Changer", ix + iw - w, y + 4, 12, GRIS_2, () -> { uuid = null; s.setFocused(recherche); RebornSounds.uiClick(); });
        if (e == null) {
            if (System.currentTimeMillis() - demandeAt < SILENCE_MS) pz.texte("Lecture du compte…", ix + 48, y + 4, 13, GRIS_2, false);
            else s.motCouleur("Pas de réponse : réessayer", ix + 48, y + 4, 13, ROUGE, this::demander);
            return y + 20;
        }
        s.txt(StaffScreen.str(e, "pseudo") + (StaffScreen.bool(e, "online") ? "" : " · hors ligne"), ix + 48, y + 4, iw - 54 - w, 14, CREME, true);
        y += 17;

        JsonObject vise = personnage(e);
        String soldeT = vise == null ? "–" : String.valueOf(StaffScreen.num(vise, "technique"));
        y = choix("Type", y, List.of(
                new Mot("Technique · " + soldeT, "technique".equals(type), () -> type = "technique"),
                new Mot("Réinitialisation des stats · " + StaffScreen.num(e, "stats"), "stats".equals(type), () -> type = "stats")));
        boolean tech = "technique".equals(type);
        y = aide(tech ? "Change une technique déjà posée. Appartient au personnage." : "Rend tous les points de stats. Commun à tout le compte.", y);
        if (tech) {
            List<Mot> l = new ArrayList<>();
            List<String> noms = new ArrayList<>();
            for (JsonElement x : StaffScreen.arr(e, "persos")) noms.add(StaffScreen.str(x.getAsJsonObject(), "nom"));
            for (JsonElement x : StaffScreen.arr(e, "persos")) {
                JsonObject p = x.getAsJsonObject();
                String id = StaffScreen.str(p, "id"), nom = StaffScreen.str(p, "nom");
                boolean homonyme = noms.indexOf(nom) != noms.lastIndexOf(nom);   // même nom deux fois : le numéro tranche
                l.add(new Mot((homonyme ? "#" + StaffScreen.str(p, "pid") + " " : "") + nom + (StaffScreen.bool(p, "mort") ? " (mort)" : StaffScreen.bool(p, "actif") ? " (joué)" : ""),
                        p == vise, () -> perso = id));
            }
            if (l.isEmpty()) y = aide("Ce joueur n'a aucun personnage.", y);
            else y = choix("Personnage", y, l);
            if (!StaffScreen.bool(e, "systeme")) y = aide("Emplacements éteints sur ce serveur : il ne pourra pas encore s'en servir.", y);
        } else if (!"TOKEN".equals(StaffScreen.str(e, "respec"))) {
            y = aide("La réinitialisation ne passe pas par les jetons en ce moment.", y);
        }
        List<Mot> q = new ArrayList<>();
        for (int v : QUANTITES) if (v <= max(snap)) q.add(new Mot(String.valueOf(v), n == v, () -> n = v));
        y = choix("Quantité", y, q);
        pz.texte("Motif", ix, y + 8.5f, 12, GRIS, false);
        s.champ(motif, ix + 48, y, iw - 48, null);
        y += 25;

        boolean occupe = occupe();
        String lab = enAttente != null ? "Envoi…" : "Donner " + n + (n > 1 ? " jetons" : " jeton");
        int bw = s.largeurBouton(lab);
        s.refusVerrou = occupe ? "Réponse du serveur attendue." : "Choisis d'abord le personnage.";
        s.bouton(ix + iw - bw, y, bw, lab, true, () -> donner(tech ? vise : null), occupe || tech && vise == null);
        s.refusVerrou = null;
        y += 23;
        if (e.has("dernier")) {
            JsonObject d = e.getAsJsonObject("dernier");
            for (String li : s.wrap(StaffScreen.str(d, "m"), iw, 13)) {
                pz.texte(li, ix, y + 4, 13, StaffScreen.bool(d, "ok") ? OK : ROUGE, false);
                y += 10;
            }
        }
        return y + 4;
    }

    /** Le personnage visé : choisi à la main, sinon trouvé par la recherche, sinon joué, sinon le seul s'il est vivant. */
    private JsonObject personnage(JsonObject e) {
        JsonObject joue = null, trouve = null;
        var l = StaffScreen.arr(e, "persos");
        for (JsonElement x : l) {
            JsonObject p = x.getAsJsonObject();
            if (StaffScreen.str(p, "id").equals(perso)) return p;
            if (!pidVoulu.isEmpty() && StaffClient.normPid(StaffScreen.str(p, "pid")).equals(pidVoulu)) trouve = p;
            if (StaffScreen.bool(p, "actif")) joue = p;
        }
        if (trouve != null || joue != null) return trouve != null ? trouve : joue;
        JsonObject seul = l.size() == 1 ? l.get(0).getAsJsonObject() : null;
        return seul == null || StaffScreen.bool(seul, "mort") ? null : seul;   // un mort se choisit à la main
    }

    private void donner(JsonObject vise) {
        if (occupe()) return;
        enAttente = UUID.randomUUID().toString();
        envoyeAt = System.currentTimeMillis();
        JsonObject o = new JsonObject();
        o.addProperty("a", "jetons_donner");
        o.addProperty("t", uuid);
        o.addProperty("type", type);
        if (vise != null) o.addProperty("c", StaffScreen.str(vise, "id"));
        o.addProperty("n", n);
        o.addProperty("motif", motif.getValue().trim());
        o.addProperty("req", enAttente);
        StaffClient.send(o);
    }

    /* ---------------------------------------------------------------- choix du joueur */

    private int joueurs(JsonObject snap, int y) {
        GardeArt.Pinceau pz = s.pz;
        int ix = s.ix(), iw = s.iw();
        s.champ(recherche, ix, y, iw, "chercher");
        y += 23;
        List<JsonObject> l = trouves(snap);
        if (l.isEmpty()) return s.vide(y, recherche.getValue().isBlank() ? "Aucun joueur en ligne." : "Aucun joueur trouvé.",
                "Un joueur hors ligne se trouve par son nom, son pseudo ou son #N°.");
        for (JsonObject p : l.subList(0, Math.min(LIGNES_MAX, l.size()))) {
            int h = 17;
            boolean hov = s.hover(s.px0() + 1, y, s.pw() - 2, h) && s.cliquable(y, h), enLigne = StaffScreen.bool(p, "online");
            if (hov) pz.fond(s.px0() + 1, y, s.px1() - 1, y + h, NUIT_2);
            String pseudo = StaffScreen.str(p, "name") + (enLigne ? "" : " · hors ligne"), nom = StaffScreen.str(p, "perso");
            float pw = pz.largeur(pseudo, 12, false);
            String pid = StaffScreen.str(p, "pid");
            float x = ix;
            if (!pid.isEmpty()) x += pz.texte("#" + pid, x, y + 8.5f, 12, OR, false) + 5;
            s.txt(nom.isEmpty() ? "Pas encore de personnage" : nom, x, y + 8.5f, ix + iw - pw - 8 - x, 14, enLigne ? CREME : GRIS, false);
            pz.texteD(pseudo, ix + iw, y + 8.5f, 12, GRIS_2, false);
            if (s.cliquable(y, h)) s.hits.add(new StaffScreen.Hit(s.px0() + 1, y, s.pw() - 2, h, () -> { choisir(p); RebornSounds.uiClick(); }, null, null));
            y += h;
            pz.filetH(ix, ix + iw, y - 0.5f, SEP);
        }
        if (l.size() > LIGNES_MAX) {
            pz.texte((l.size() - LIGNES_MAX) + " de plus : précise ta recherche.", ix, y + 7, 12, GRIS_2, false);
            y += 14;
        }
        return y + 2;
    }

    /** En ligne d'abord (instantané), puis les personnages hors ligne trouvés par le serveur. */
    private List<JsonObject> trouves(JsonObject snap) {
        String q = recherche.getValue().trim();
        List<JsonObject> out = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (JsonElement x : StaffScreen.arr(snap, "players")) ajouter(out, vus, x.getAsJsonObject(), q);
        JsonObject r = StaffClient.chercheJetons();
        if (q.length() >= 2 && r != null) for (JsonElement x : StaffScreen.arr(r, "joueurs")) ajouter(out, vus, x.getAsJsonObject(), q);
        return out;
    }

    private static void ajouter(List<JsonObject> out, Set<String> vus, JsonObject p, String q) {
        for (String mot : q.split("\\s+")) if (!GardeRecherche.correspond(p, mot)) return;
        if (vus.add(StaffScreen.str(p, "uuid") + "|" + StaffClient.normPid(StaffScreen.str(p, "pid")))) out.add(p);
    }

    boolean entree() {
        if (!"outils".equals(s.tab) || !"jetons".equals(s.outil) || uuid != null || !recherche.isFocused()) return false;
        List<JsonObject> l = trouves(StaffClient.snapshot());
        if (l.size() == 1) choisir(l.getFirst());
        return true;
    }

    /** Échap : du don vers le choix du joueur ; faux si on y est déjà (l'outil se ferme). */
    boolean echap() {
        if (!"jetons".equals(s.outil) || uuid == null) return false;
        uuid = null;
        s.scroll = 0;
        s.setFocused(recherche);
        return true;
    }

    /* ---------------------------------------------------------------- lignes communes */

    private record Mot(String label, boolean actif, Runnable clic) { }

    private int choix(String label, int y, List<Mot> mots) {
        GardeArt.Pinceau pz = s.pz;
        int ix = s.ix(), iw = s.iw();
        pz.texte(label, ix, y + 3, 12, GRIS, false);
        float x = ix + 48;
        for (Mot m : mots) {
            float w = pz.largeur(m.label(), 13, true);
            if (x > ix + 48 && x + w > ix + iw) { x = ix + 48; y += 13; }
            x += s.mot(m.label(), x, y + 3, 13, m.actif(), m.clic()) + 9;
        }
        return y + 15;
    }

    private int aide(String t, int y) {
        for (String l : s.wrap(t, s.iw() - 48, 11)) {
            s.pz.texte(l, s.ix() + 48, y + 1, 11, GRIS_2, false);
            y += 8;
        }
        return y + 5;
    }

    void debug(JsonObject p, String type, int n, String motif) {
        choisir(p);
        this.type = type;
        this.n = n;
        this.motif.setValue(motif);
    }

    void debugChercher(String q) { recherche.setValue(q); }

    void debugDonner() { envoyeAt = 0; donner("technique".equals(type) ? personnage(etat()) : null); }
}
