package com.reborn.shinobicore.lumieres;

import com.reborn.shinobicore.panel.Champs;
import com.reborn.shinobicore.panel.FichierJson;
import com.reborn.shinobicore.panel.Issue;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Les lumières posées par le staff (docs/technique/LUMIERES_POSEES.md) : de vrais blocs {@code light}, invisibles, dont ce
 * registre garde la liste. On ne pose que dans l'air, et on n'enlève que notre bloc. Fil principal.
 */
final class Lumieres {

    static final int MAX = 200;
    /** Terrains chargés à la fois : rallumer toute une ville ne doit pas en demander deux cents d'un coup. */
    private static final int DE_FRONT = 4;
    private static final String LISTE = "lumieres";
    private static final String MONDE_INCONNU = "Ce monde n'existe pas sur ce serveur.";
    private static final String TERRAIN_ABSENT = "Personne n'est jamais allé à cet endroit : le terrain n'existe pas encore.";
    private static final String DEJA = "Il y a déjà une lumière à cet endroit.";
    private static final String PARTIE = "Cette lumière n'existe plus.";

    private final Map<Integer, Lumiere> toutes = new LinkedHashMap<>();
    private final Blocs blocs;
    private final FichierJson fichier;
    private final Executor principal;
    private final LongSupplier horloge;
    private int prochain;
    private int revision;

    /** @param principal exécute sur le fil principal du serveur */
    Lumieres(Blocs blocs, FichierJson fichier, Executor principal, LongSupplier horloge) {
        this.blocs = blocs;
        this.fichier = fichier;
        this.principal = principal;
        this.horloge = horloge;
        FichierJson.Lu<Lumiere> lu = fichier.lire(LISTE, Lumiere::lire);
        lu.elements().forEach(l -> toutes.put(l.id(), l));
        prochain = Math.max(lu.prochain(), toutes.keySet().stream().mapToInt(i -> i).max().orElse(0) + 1);
        sauver();
    }

    Collection<Lumiere> toutes() { return toutes.values(); }

    /** Augmente à chaque changement de la liste. */
    int revision() { return revision; }

    int allumees() { return (int) toutes.values().stream().filter(Lumiere::allumee).count(); }

    /** Celles à moins de {@code rayon} blocs, la plus proche d'abord. */
    Stream<Lumiere> autour(String monde, double x, double y, double z, double rayon) {
        return toutes.values().stream().filter(l -> l.ou().monde().equals(monde) && l.distance(x, y, z) < rayon)
                .sorted(Comparator.comparingDouble(l -> l.distance(x, y, z)));
    }

    /* ================================================================ gestes */

    /** @param y hauteur exacte, ou null : {@code hauteur} blocs au-dessus du sol le plus haut */
    CompletionStage<Issue> poser(String demande, int x, Integer y, int z, int hauteur, int niveau, String nom, String auteur) {
        String monde = blocs.monde(demande);
        if (monde == null) return refus(MONDE_INCONNU);
        return blocs.charger(monde, x, z).thenCompose(charge -> {
            if (!charge) return refus(TERRAIN_ABSENT);
            if (toutes.size() >= MAX) return refus("Limite atteinte : " + MAX + " lumières.");
            Integer sol = y == null ? blocs.sol(monde, x, z) : null;
            if (y == null && sol == null) return refus("Il n'y a pas de sol à cet endroit.");
            Endroit ou = new Endroit(monde, x, y == null ? sol + hauteur : y, z);
            if (!blocs.dansLeMonde(ou)) return refus("Cette hauteur sort du monde.");
            // Une lumière éteinte garde sa place : deux lumières se partageraient un seul bloc.
            if (toutes.values().stream().anyMatch(l -> l.ou().equals(ou))) return refus(DEJA);
            switch (blocs.lire(ou)) {
                case LUMIERE -> { return refus(DEJA); }
                case LIQUIDE -> { return refus("Cet endroit est dans l'eau ou la lave."); }
                case BLOC -> { return refus("Il y a un bloc à cet endroit."); }
                case AIR -> { }
            }
            Lumiere l = new Lumiere(prochain++, nom, ou, niveau, true, Champs.auteur(auteur), horloge.getAsLong());
            blocs.poser(ou, niveau);
            garder(l);
            return sauver().thenApply(ecrit -> {
                if (ecrit) return Issue.faite(l.titre() + " posée en " + ou + ", niveau " + niveau + ".");
                // Un bloc invisible absent du fichier serait introuvable après un redémarrage.
                enlever(l);
                oublier(l);
                return Issue.erreur("Lumière non posée : le fichier n'a pas pu être écrit.");
            });
        });
    }

    /** @param change nouveau nom ou nouveau niveau */
    CompletionStage<Issue> modifier(int id, UnaryOperator<Lumiere> change) {
        Lumiere l = toutes.get(id);
        if (l == null) return refus(PARTIE);
        boolean regler = l.allumee() && change.apply(l).niveau() != l.niveau();
        return (regler ? blocs.charger(l.ou().monde(), l.ou().x(), l.ou().z()) : CompletableFuture.completedFuture(true))
                .thenCompose(charge -> {
            if (!charge) return refus("Le monde ou le terrain de cette lumière n'est pas là.");
            Lumiere avant = toutes.get(id);   // le terrain a pu mettre du temps à venir
            if (avant == null) return refus(PARTIE);
            Lumiere apres = change.apply(avant);
            if (regler && apres.allumee()) placer(apres);
            garder(apres);
            return enregistrer(apres.titre() + " modifiée : niveau " + apres.niveau() + (apres.allumee() ? "." : ", éteinte."));
        });
    }

    CompletionStage<Issue> allumer(Collection<Integer> ids, boolean allumee) {
        return chacune(ids, (l, charge) -> {
            boolean fait = allumee ? charge && placer(l) : eteindre(l, charge);
            if (fait) garder(l.avec(l.nom(), l.niveau(), allumee));
            return fait;
        }, allumee ? "allumée" : "éteinte", allumee ? "place prise, ou terrain absent" : "monde pas chargé");
    }

    CompletionStage<Issue> retirer(Collection<Integer> ids) {
        return chacune(ids, (l, charge) -> {
            boolean fait = eteindre(l, charge);
            if (fait) oublier(l);
            return fait;
        }, "retirée", "monde pas chargé");
    }

    /** Repose les lumières allumées dont le bloc a disparu, là où la place est libre. */
    CompletionStage<Issue> verifier() {
        List<Integer> ids = toutes.values().stream().filter(Lumiere::allumee).map(Lumiere::id).toList();
        int[] reposees = {0};
        return parcourir(ids, (l, charge) -> {
            if (!charge) return false;
            boolean absente = blocs.lire(l.ou()) == Blocs.Genre.AIR;
            if (!placer(l)) return false;
            if (absente) reposees[0]++;
            return true;
        }).thenApply(manquent -> Issue.faite((reposees[0] == 0 ? "Aucune lumière à reposer" : compter(reposees[0], "reposée"))
                + (manquent == 0 ? " : " + compter(ids.size(), "allumée") + ", tout est en place."
                : ", " + manquent + (manquent == 1 ? " manque" : " manquent") + " encore (place prise, ou terrain absent).")));
    }

    /* ================================================================ outils */

    private CompletionStage<Issue> chacune(Collection<Integer> ids, BiPredicate<Lumiere, Boolean> geste, String fait,
                                           String empeche) {
        List<Integer> connues = ids.stream().filter(toutes::containsKey).toList();
        if (connues.isEmpty()) return refus(ids.size() == 1 ? PARTIE : "Ces lumières n'existent plus.");
        return parcourir(connues, geste).thenCompose(ratees -> {
            String reste = compter(ratees, "pas " + fait) + " : " + empeche + ".";
            if (ratees == connues.size()) return refus(reste);
            return enregistrer(compter(connues.size() - ratees, fait) + "." + (ratees == 0 ? "" : " " + reste));
        });
    }

    /**
     * Le geste sur chaque lumière, son terrain chargé.
     *
     * @param geste vrai si c'est fait ; reçoit faux si le terrain n'a pas pu venir
     * @return combien n'ont pas pu être faites
     */
    private CompletionStage<Integer> parcourir(List<Integer> ids, BiPredicate<Lumiere, Boolean> geste) {
        int[] ratees = {0};
        CompletableFuture<?>[] files = new CompletableFuture<?>[DE_FRONT];
        for (int f = 0; f < DE_FRONT; f++) {
            CompletionStage<Void> suite = CompletableFuture.completedFuture(null);
            for (int i = f; i < ids.size(); i += DE_FRONT) {
                Endroit ou = toutes.get(ids.get(i)).ou();
                int id = ids.get(i);
                suite = suite.thenCompose(v -> blocs.charger(ou.monde(), ou.x(), ou.z())).thenAccept(charge -> {
                    Lumiere l = toutes.get(id);   // retirée entre-temps : plus rien à faire
                    if (l != null && !geste.test(l, charge)) ratees[0]++;
                });
            }
            files[f] = suite.toCompletableFuture();
        }
        return CompletableFuture.allOf(files).thenApply(v -> ratees[0]);
    }

    /** Pose le bloc si la place est libre, ou règle le nôtre. Éteinte, elle n'en a pas : une lumière à sa place n'est pas à nous. */
    private boolean placer(Lumiere l) {
        Blocs.Genre g = blocs.lire(l.ou());
        if (g != Blocs.Genre.AIR && !(l.allumee() && g == Blocs.Genre.LUMIERE)) return false;
        blocs.poser(l.ou(), l.niveau());
        return true;
    }

    /** Faux si son monde n'est pas chargé : le bloc y resterait, invisible et hors de la liste. */
    private boolean eteindre(Lumiere l, boolean charge) {
        if (!l.allumee()) return true;   // pas de bloc à nous dans le monde
        if (charge) enlever(l);
        return charge || blocs.monde(l.ou().monde()) != null;
    }

    /** Un autre bloc a pu prendre sa place : on n'y touche pas. */
    private void enlever(Lumiere l) {
        if (blocs.lire(l.ou()) == Blocs.Genre.LUMIERE) blocs.enlever(l.ou());
    }

    private void garder(Lumiere l) {
        toutes.put(l.id(), l);
        revision++;
    }

    private void oublier(Lumiere l) {
        toutes.remove(l.id());
        revision++;
    }

    private CompletionStage<Boolean> sauver() {
        return fichier.ecrire(LISTE, prochain, toutes.values().stream().map(Lumiere::json))
                .thenApplyAsync(Function.identity(), principal);
    }

    private CompletionStage<Issue> enregistrer(String phrase) {
        return sauver().thenApply(ecrit -> Issue.enregistree(ecrit, phrase));
    }

    private static String compter(int n, String fait) {
        return n + " lumière" + (n < 2 ? " " + fait : "s " + fait + "s");
    }

    private static CompletionStage<Issue> refus(String raison) {
        return CompletableFuture.completedFuture(Issue.refusee(raison));
    }
}
