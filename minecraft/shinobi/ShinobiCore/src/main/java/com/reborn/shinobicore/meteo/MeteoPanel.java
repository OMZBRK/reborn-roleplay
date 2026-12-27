package com.reborn.shinobicore.meteo;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.Issue;
import com.reborn.shinobicore.panel.ModuleStaff;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Module « meteo » du panel : la météo globale, celle des mondes et les zones de la carte (docs/technique/LUMIERES_POSEES.md §2). */
final class MeteoPanel implements ModuleStaff {

    static final int ZONES_MAX = 64;
    /** Une semaine ; au-delà, c'est « sans fin ». */
    static final int DUREE_MAX_MIN = 10_080;
    private static final String MONDE_INCONNU = "Ce monde n'existe pas sur ce serveur.";

    private final Meteos meteos;
    private final Supplier<List<String>> mondes;
    private final Supplier<? extends CompletionStage<Boolean>> appliquer;
    private final LongSupplier horloge;
    private final String demarrage;

    /**
     * @param mondes    les noms des mondes chargés
     * @param appliquer montre le changement aux joueurs et l'écrit ; vrai une fois sur le disque
     */
    MeteoPanel(Meteos meteos, Supplier<List<String>> mondes, Supplier<? extends CompletionStage<Boolean>> appliquer,
               LongSupplier horloge) {
        this.meteos = meteos;
        this.mondes = mondes;
        this.appliquer = appliquer;
        this.horloge = horloge;
        this.demarrage = Long.toString(horloge.getAsLong(), 36);
    }

    @Override
    public String nom() { return "meteo"; }

    @Override
    public JsonObject etat() {
        Meteo m = meteos.globale();
        JsonObject globale = new JsonObject();
        globale.addProperty("type", Meteo.TYPES.get(m.type()));
        globale.addProperty("intensite", m.pourcent());
        globale.addProperty("resteS", m.fin() > 0 ? m.reste(horloge.getAsLong()) / 1000 : null);
        JsonObject o = new JsonObject();
        o.addProperty("total", meteos.zones().size());
        o.add("globale", globale);
        return o;
    }

    @Override
    public String empreinte() {
        return meteos.revision() + "-" + demarrage + "-" + Integer.toHexString(mondes.get().hashCode());
    }

    @Override
    public JsonObject detail() {
        JsonObject limites = new JsonObject();
        limites.addProperty("zones", ZONES_MAX);
        limites.addProperty("rayonMin", Zone.RAYON_MIN);
        limites.addProperty("rayonMax", Zone.RAYON_MAX);
        JsonArray types = new JsonArray();
        for (int t = 1; t < Meteo.TYPES.size(); t++) {
            JsonObject j = new JsonObject();
            j.addProperty("id", Meteo.TYPES.get(t));
            j.addProperty("nom", Meteo.NOMS.get(t).substring(0, 1).toUpperCase() + Meteo.NOMS.get(t).substring(1));
            j.addProperty("visibilite", Meteo.visibilite(t));
            types.add(j);
        }
        // La commande n'a pas de limite, le détail si : au-delà, les plus anciennes zones du jeu ne sont pas montrées.
        long enTrop = meteos.zones().stream().filter(z -> !z.panel()).count() - ZONES_MAX;
        JsonArray zones = new JsonArray();
        for (Zone z : meteos.zones()) if (z.panel() || enTrop-- <= 0) zones.add(z.json());
        JsonObject o = new JsonObject();
        o.add("limites", limites);
        o.add("types", types);
        o.add("zones", zones);
        o.add("globale", meteos.globale().dans(new JsonObject()));
        JsonArray lesMondes = new JsonArray();
        for (String nom : mondes.get()) {
            Meteo m = meteos.mondes().get(nom);
            JsonObject j = new JsonObject();
            j.addProperty("nom", nom);
            j.add("meteo", m == null ? JsonNull.INSTANCE : m.dans(new JsonObject()));
            lesMondes.add(j);
        }
        o.add("mondes", lesMondes);
        return o;
    }

    @Override
    public CompletionStage<Issue> executer(String action, JsonObject d, String acteur) {
        return switch (action) {
            case "poser" -> poser(d, acteur);
            case "modifier" -> modifier(d);
            case "retirer" -> retirer(d);
            case "globale" -> globale(d);
            case "monde" -> monde(d);
            default -> CompletableFuture.completedFuture(Issue.inconnue(action));
        };
    }

    private CompletionStage<Issue> poser(JsonObject d, String acteur) {
        Zone v = lire(d, null);
        if (v.monde() == null) return refus(MONDE_INCONNU);
        if (meteos.zones().stream().filter(Zone::panel).count() >= ZONES_MAX) {
            return refus("Limite atteinte : " + ZONES_MAX + " zones posées depuis le panel.");
        }
        return enregistrer(meteos.ajouter(v.nom(), v.monde(), v.x(), v.z(), v.rayon(), v.meteo(),
                Champs.auteur(acteur)), "posée");
    }

    private CompletionStage<Issue> modifier(JsonObject d) {
        Zone avant = meteos.zone(id(d));
        if (avant == null) return refus("Cette zone n'existe plus.");
        Zone apres = lire(d, avant);
        if (apres.monde() == null) return refus(MONDE_INCONNU);
        meteos.remplacer(apres);
        return enregistrer(apres, "modifiée");
    }

    private CompletionStage<Issue> retirer(JsonObject d) {
        Zone z = meteos.zone(id(d));
        if (z == null) return refus("Cette zone n'existe plus.");
        meteos.retirer(z.id());
        return enregistrer(z.titre() + " retirée.");
    }

    /** Comme {@code /meteo … tous} : efface celles des mondes, des joueurs et les zones posées en jeu. */
    private CompletionStage<Issue> globale(JsonObject d) {
        Meteo m = Meteo.large(d, fin(d));
        meteos.tous(m);
        return enregistrer("Météo globale : " + description(m) + ".");
    }

    /** Comme {@code /meteo … monde} : « clair » sans durée retire la météo du monde, qui reprend la globale. */
    private CompletionStage<Issue> monde(JsonObject d) {
        Meteo m = Meteo.large(d, fin(d));
        String monde = nomExact(Champs.monde(d));
        if (monde == null) return refus(MONDE_INCONNU);
        boolean retirer = m.type() == Meteo.CLAIR && m.fin() == 0;
        meteos.monde(monde, retirer ? null : m);
        return enregistrer(retirer ? "Météo du monde " + monde + " retirée." : "Météo du monde " + monde + " : " + description(m) + ".");
    }

    /** Le serveur trouve un monde sans tenir compte des majuscules, nos listes non. Null s'il n'est pas chargé. */
    private String nomExact(String monde) {
        return mondes.get().stream().filter(monde::equalsIgnoreCase).findFirst().orElse(null);
    }

    private long fin(JsonObject d) {
        return Champs.absent(d, "dureeMin") ? 0L : horloge.getAsLong() + Champs.entier(d, "dureeMin", 1, DUREE_MAX_MIN) * 60_000L;
    }

    private String description(Meteo m) { return m.description(m.reste(horloge.getAsLong())); }

    private static int id(JsonObject d) { return Champs.entier(d, "id", 1, Integer.MAX_VALUE); }

    /**
     * @param avant la zone à modifier, qui garde tout champ absent ; null pour une pose, où seuls le nom et la durée peuvent manquer
     * @return le monde est null s'il n'est pas chargé, sauf celui que la zone attendait déjà
     */
    private Zone lire(JsonObject d, Zone avant) {
        Meteo m = avant == null ? null : avant.meteo();
        String monde = garde(avant, d, "monde") ? avant.monde() : Champs.monde(d);
        return new Zone(avant == null ? 0 : avant.id(),
                garde(avant, d, "nom") ? avant.nom() : Champs.nom(d),
                avant != null && avant.monde().equals(monde) ? monde : nomExact(monde),
                garde(avant, d, "x") ? avant.x() : Champs.coordonnee(d, "x"),
                garde(avant, d, "z") ? avant.z() : Champs.coordonnee(d, "z"),
                garde(avant, d, "rayon") ? avant.rayon() : Zone.rayon(d),
                new Meteo(garde(avant, d, "type") ? m.type() : Zone.type(d),
                        garde(avant, d, "intensite") ? m.intensite() : Meteo.intensite(d),
                        garde(avant, d, "dureeMin") ? m.fin() : fin(d), avant == null || avant.panel()),
                avant == null ? "" : avant.auteur());
    }

    private static boolean garde(Zone avant, JsonObject d, String champ) { return avant != null && !d.has(champ); }

    private CompletionStage<Issue> enregistrer(Zone z, String fait) {
        return enregistrer(z.titre() + " " + fait + " : " + description(z.meteo()) + ", " + Math.round(z.rayon()) + " blocs autour de "
                + Math.round(z.x()) + ", " + Math.round(z.z()) + " (" + z.monde() + ").");
    }

    private CompletionStage<Issue> enregistrer(String phrase) {
        return appliquer.get().thenApply(ecrit -> Issue.enregistree(ecrit, phrase));
    }

    private static CompletionStage<Issue> refus(String raison) {
        return CompletableFuture.completedFuture(Issue.refusee(raison));
    }
}
