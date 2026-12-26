package fr.reborn.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.ResultatOrdre;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * L'objet {@code pont} de l'échange (docs/technique/CREATURES.md §4) : ce que les modules montrent au panel, les ordres
 * qu'ils reçoivent, leurs issues.
 *
 * <p>Deux fils s'y croisent. Le fil principal appelle les modules : {@link #relever} une fois par seconde, et chaque
 * ordre. Le fil d'échange n'en appelle jamais aucun : il envoie le dernier relevé, avec son âge. Si le fil principal se
 * fige, les échanges continuent, mais le panel voit que les nombres vieillissent.
 */
final class Pont {

    static final int VERSION = 1;
    static final int ETAT_MAX = 16 * 1024;
    static final int DETAIL_MAX = 48 * 1024;
    /** Huit états pleins et un détail ; un détail qui n'y tient pas part à l'échange suivant. */
    static final int MODULES_OCTETS_MAX = 8 * ETAT_MAX + DETAIL_MAX + 1024;
    static final int DETAIL_ISSUE_MAX = 200;
    static final long DELAI_ORDRE_MS = 10_000;

    static final String TROP_TARD = "Ordre arrivé trop tard.";
    static final String COUPES = "Les ordres du panel sont coupés sur ce serveur.";

    /** Ce que l'API demande. {@code suivis} : module regardé → empreinte du détail qu'elle possède, ou null. */
    record Demande(Map<String, String> suivis, List<Ordre> ordres) {}

    /** Un module vu du fil principal. {@code etat} et {@code detail} : null s'ils ne sont pas demandés. */
    private record Releve(String module, String version, String empreinte, JsonObject etat, JsonObject detail) {}

    /** Tous les modules, vus au même instant. {@code prisNs} : heure de {@link #horloge}. */
    private record Passage(long prisNs, List<Releve> modules) {}

    /** Ce qui part dans un échange, et les issues à retirer de la file une fois la réponse reçue. */
    record Envoi(JsonObject json, List<Resultat> issues) {}

    private final Modules modules;
    private final boolean ordresActifs;
    private final Masquage masquage;
    private final Executor principal;
    private final Logger journal;
    private final long delaiOrdreMs;
    private final LongSupplier horloge;

    private final Queue<Resultat> issues = new ConcurrentLinkedQueue<>();
    /** Empreinte du dernier détail trop gros de chaque module : inutile de le redemander tant qu'elle ne change pas. */
    private final Map<String, String> detailsTropGros = new ConcurrentHashMap<>();
    /** Reproches déjà écrits au journal. */
    private final Set<String> signales = ConcurrentHashMap.newKeySet();

    /** Null : la dernière réponse n'avait pas de pont, ou l'échange a échoué. L'API ne reçoit alors rien d'inconnu. */
    private volatile Demande demande;
    /** Null : aucun relevé depuis que l'API parle le pont. Au démarrage, cela dure jusqu'au premier tic du serveur. */
    private volatile Passage passage;

    /** @param principal exécute sur le fil principal du serveur, au prochain tic */
    Pont(Modules modules, boolean ordresActifs, Masquage masquage, Executor principal, Logger journal) {
        this(modules, ordresActifs, masquage, principal, journal, DELAI_ORDRE_MS, System::nanoTime);
    }

    /** @param horloge heure qui ne recule jamais, en nanosecondes */
    Pont(Modules modules, boolean ordresActifs, Masquage masquage, Executor principal, Logger journal,
            long delaiOrdreMs, LongSupplier horloge) {
        this.modules = modules;
        this.ordresActifs = ordresActifs;
        this.masquage = masquage;
        this.principal = principal;
        this.journal = journal;
        this.delaiOrdreMs = delaiOrdreMs;
        this.horloge = horloge;
    }

    boolean relie() {
        return demande != null;
    }

    // ──────────────────────────── Fil principal ────────────────────────────

    /** Une fois par seconde. Un module que personne ne regarde ne donne que son empreinte. */
    void relever() {
        Demande d = demande;
        passage = d == null ? null
                : new Passage(horloge.getAsLong(), modules.tous().stream().map(b -> relever(b, d)).toList());
    }

    private Releve relever(Modules.Branche b, Demande d) {
        String version = null;
        String empreinte = null;
        JsonObject etat = null;
        JsonObject detail = null;
        try {
            version = couper(b.module().version(), 32);
            empreinte = couper(b.module().empreinte(), 64);
            if (d.suivis().containsKey(b.nom())) {
                etat = copie(b.module().etat());
                if (empreinte != null && !empreinte.equals(d.suivis().get(b.nom()))
                        && !empreinte.equals(detailsTropGros.get(b.nom()))) {
                    detail = copie(b.module().detail());
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // Un module en panne n'arrête ni la console ni les autres modules.
            if (signales.add(b.nom() + " panne")) {
                journal.log(Level.WARNING, "Le module « " + b.nom() + " » n'a pas pu donner son état au panel.", e);
            }
        }
        return new Releve(b.nom(), version, empreinte, etat, detail);
    }

    /** Copie : le module peut réutiliser son objet pendant que le fil d'échange l'écrit. */
    private static JsonObject copie(JsonObject json) {
        return json == null ? null : json.deepCopy();
    }

    private void executer(Ordre o) {
        // Relue ici, juste avant d'agir : le serveur a pu rester figé plus longtemps que la vie de l'ordre.
        if (o.expire(System.nanoTime())) {
            rendre(o, ResultatOrdre.refusee(TROP_TARD));
            return;
        }
        ModulePanel module = o.module() == null ? null : modules.trouver(o.module());
        if (module == null || o.action() == null) {
            rendre(o, ResultatOrdre.inconnue(Commande.nomCourt(o.module()) + " " + Commande.nomCourt(o.action())));
            return;
        }
        String acteur = Commande.nomCourt(o.acteur());
        journal.info(masquage.appliquer("[panel] " + acteur + " : " + o.module() + " " + Commande.nomCourt(o.action())));

        CompletableFuture<ResultatOrdre> issue = new CompletableFuture<>();
        issue.orTimeout(delaiOrdreMs, TimeUnit.MILLISECONDS).whenComplete((r, e) -> rendre(o, r, e));
        try {
            CompletionStage<ResultatOrdre> promesse = module.executer(
                    new OrdrePanel(o.id(), o.action(), o.donnees(), acteur));
            promesse.whenComplete((r, e) -> {
                if (e == null) issue.complete(r);
                else issue.completeExceptionally(e);
            });
        } catch (RuntimeException | LinkageError e) {
            issue.completeExceptionally(e);
        }
    }

    // ──────────────────────────── Fil d'échange ────────────────────────────

    /** Ce qui part dans le prochain échange, ou null si l'API n'a pas proposé de pont. */
    Envoi preparer() {
        Passage vu = passage;
        if (demande == null) return null;
        List<Resultat> rendues = issues.stream().limit(Protocole.RESULTATS_MAX).toList();
        JsonObject pont = new JsonObject();
        pont.addProperty("version", VERSION);
        if (vu == null) {
            // RebornConsole démarre avant les mondes, et les modules bien après. Se taire ferait croire à une version trop
            // ancienne ; une liste vide, à un plugin pas installé.
            pont.addProperty("pret", false);
        } else {
            pont.addProperty("ageMs", Math.max(0, TimeUnit.NANOSECONDS.toMillis(horloge.getAsLong() - vu.prisNs())));
            pont.add("modules", lister(vu.modules()));
        }
        pont.add("resultats", Protocole.json(rendues));
        return new Envoi(pont, rendues);
    }

    private JsonArray lister(List<Releve> vus) {
        JsonArray liste = new JsonArray();
        int place = MODULES_OCTETS_MAX;
        for (Releve r : vus) {
            JsonObject m = new JsonObject();
            m.addProperty("module", r.module());
            m.addProperty("version", r.version());
            m.addProperty("empreinte", r.empreinte());
            place -= joindre(m, "etat", r.etat(), ETAT_MAX, place, r);
            place -= joindre(m, "detail", r.detail(), DETAIL_MAX, place, r);
            liste.add(m);
        }
        return liste;
    }

    /** Joint un objet s'il tient ; rend la place prise. */
    private int joindre(JsonObject m, String champ, JsonObject json, int max, int place, Releve r) {
        if (json == null) return 0;
        int taille = Protocole.octets(json).length;
        if (taille > max) {
            if (champ.equals("detail")) detailsTropGros.put(r.module(), r.empreinte());
            if (signales.add(r.module() + " " + champ)) {
                journal.warning("Module « " + r.module() + " » : " + champ + " trop gros pour le panel (" + taille
                        + " octets, " + max + " au plus), non envoyé.");
            }
            return 0;
        }
        if (taille > place) return 0;
        m.add(champ, json);
        return taille;
    }

    /** La réponse de l'API est valable : les issues envoyées sont reçues, la demande suivante est connue. */
    void recu(Envoi envoi, Demande suivante) {
        if (envoi != null) envoi.issues().forEach(issues::remove);
        demande = suivante;
    }

    /** Échange raté : l'API a pu revenir à une version sans pont, le prochain envoi n'en a pas. */
    void oublier() {
        demande = null;
    }

    /** Un ordre jamais vu. Il s'exécute au prochain tic du fil principal, ou finit refusé. */
    void recevoir(Ordre o) {
        if (!ordresActifs) {
            rendre(o, ResultatOrdre.refusee(COUPES));
        } else {
            principal.execute(() -> executer(o));
        }
    }

    // ──────────────────────────── Tout fil ────────────────────────────

    private void rendre(Ordre o, ResultatOrdre r, Throwable panne) {
        if (panne == null && r != null) {
            rendre(o, r);
        } else if (panne instanceof TimeoutException) {
            rendre(o, ResultatOrdre.erreur("Le serveur n'a pas fini en " + delaiOrdreMs / 1000 + " s : vérifie en jeu."));
        } else {
            Throwable cause = panne != null && panne.getCause() != null ? panne.getCause() : panne;
            journal.log(Level.WARNING, "L'ordre du panel a échoué : " + o.module() + " " + o.action() + ".", cause);
            rendre(o, ResultatOrdre.erreur("Panne sur le serveur : "
                    + (cause == null ? "aucun résultat" : cause.getClass().getSimpleName()) + "."));
        }
    }

    private void rendre(Ordre o, ResultatOrdre r) {
        String etat = (r.etat() == null ? ResultatOrdre.Etat.ERREUR : r.etat()).name().toLowerCase(Locale.ROOT);
        String detail = r.detail() == null ? "" : r.detail().replaceAll("\\p{Cntrl}|§.", " ").strip();
        issues.add(new Resultat(o.id(), etat, Tampon.couper(masquage.appliquer(detail), DETAIL_ISSUE_MAX)));
    }

    private static String couper(String texte, int max) {
        return texte == null ? null : Tampon.couper(texte, max);
    }
}
