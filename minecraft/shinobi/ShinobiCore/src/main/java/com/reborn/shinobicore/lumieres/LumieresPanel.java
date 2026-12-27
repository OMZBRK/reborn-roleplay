package com.reborn.shinobicore.lumieres;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.Issue;
import com.reborn.shinobicore.panel.ModuleStaff;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

/** Module « lumieres » du panel (docs/technique/LUMIERES_POSEES.md §3). */
final class LumieresPanel implements ModuleStaff {

    static final int HAUTEUR_MAX = 32;
    private static final int HAUTEUR_DEFAUT = 3;

    private final Lumieres lumieres;
    private final Function<UUID, Endroit> tete;
    private final String demarrage;

    /** @param tete le bloc où se trouve la tête d'un joueur, ou null s'il n'est pas en ligne */
    LumieresPanel(Lumieres lumieres, Function<UUID, Endroit> tete, long demarrage) {
        this.lumieres = lumieres;
        this.tete = tete;
        this.demarrage = Long.toString(demarrage, 36);
    }

    @Override
    public String nom() { return "lumieres"; }

    @Override
    public JsonObject etat() {
        JsonObject o = new JsonObject();
        o.addProperty("total", lumieres.toutes().size());
        o.addProperty("allumees", lumieres.allumees());
        return o;
    }

    @Override
    public String empreinte() { return lumieres.revision() + "-" + demarrage; }

    @Override
    public JsonObject detail() {
        JsonObject limites = new JsonObject();
        limites.addProperty("total", Lumieres.MAX);
        limites.addProperty("niveauMax", Lumiere.NIVEAU_MAX);
        limites.addProperty("hauteurMax", HAUTEUR_MAX);
        JsonArray liste = new JsonArray();
        lumieres.toutes().forEach(l -> liste.add(l.json()));
        JsonObject o = new JsonObject();
        o.add("limites", limites);
        o.add("lumieres", liste);
        return o;
    }

    @Override
    public CompletionStage<Issue> executer(String action, JsonObject d, String acteur) {
        return switch (action) {
            case "poser" -> poser(d, acteur);
            case "modifier" -> modifier(d);
            case "allumer" -> lumieres.allumer(Champs.ids(d, "ids", Lumieres.MAX), Champs.booleen(d, "allumee"));
            case "retirer" -> lumieres.retirer(Champs.ids(d, "ids", Lumieres.MAX));
            case "verifier" -> lumieres.verifier();
            default -> CompletableFuture.completedFuture(Issue.inconnue(action));
        };
    }

    private CompletionStage<Issue> poser(JsonObject d, String acteur) {
        int niveau = Lumiere.niveau(d);
        String nom = Champs.nom(d);
        JsonObject lieu = Champs.objet(d.get("lieu"), "lieu");
        return switch (Champs.texte(lieu, "type", 1, 20)) {
            case "joueur" -> {
                Endroit t = tete.apply(Champs.uuid(lieu, "uuid"));
                yield t == null ? CompletableFuture.completedFuture(Issue.refusee("Ce joueur n'est plus en ligne."))
                        : lumieres.poser(t.monde(), t.x(), t.y(), t.z(), 0, niveau, nom, acteur);
            }
            case "endroit" -> lumieres.poser(Champs.monde(lieu), Champs.coordonnee(lieu, "x"),
                    Champs.absent(lieu, "y") ? null : Lumiere.hauteur(lieu), Champs.coordonnee(lieu, "z"),
                    Champs.absent(lieu, "hauteur") ? HAUTEUR_DEFAUT : Champs.entier(lieu, "hauteur", 1, HAUTEUR_MAX),
                    niveau, nom, acteur);
            default -> throw new Champs.Invalide("lieu : endroit ou joueur.");
        };
    }

    /** Un champ absent ne change pas ; un nom null l'enlève. */
    private CompletionStage<Issue> modifier(JsonObject d) {
        boolean renommer = d.has("nom"), regler = d.has("niveau");
        String nom = Champs.nom(d);
        int niveau = regler ? Lumiere.niveau(d) : 0;
        return lumieres.modifier(Champs.entier(d, "id", 1, Integer.MAX_VALUE),
                l -> l.avec(renommer ? nom : l.nom(), regler ? niveau : l.niveau(), l.allumee()));
    }
}
