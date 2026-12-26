package com.reborn.shinobicreatures.regles;

import com.reborn.shinobicreatures.Issue;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;

/**
 * Les règles en vigueur et leurs changements. Tout se passe sur le fil principal, sauf l'écriture du fichier.
 *
 * <p>Un changement est pris en mémoire, écrit sur le disque, puis seulement annoncé « fait ». Si le disque refuse, l'ancien
 * réglage revient. Les changements passent un par un : le suivant attend la fin de l'écriture en cours, et voit donc la
 * bonne version. La pause, elle, prend effet tout de suite.
 */
public final class GestionRegles {

    private static final String PAUSE_PERDUE = "La pause n'a pas pu être écrite : elle sera perdue au redémarrage.";
    private static final String ECHEC = "Réglages non enregistrés : le fichier n'a pas pu être écrit.";

    private final SauvegardeRegles disque;
    private final Executor filDisque;
    private final Executor filPrincipal;
    private final LongSupplier horloge;
    private final Consumer<String> avis;
    private final Deque<Runnable> attente = new ArrayDeque<>();
    private BiConsumer<Regles, Regles> ecoute = (avant, apres) -> {};
    private Regles regles;
    private String alerte;
    private boolean occupe;
    private volatile Regles ecrites;

    public GestionRegles(SauvegardeRegles disque, Executor filDisque, Executor filPrincipal, LongSupplier horloge,
                         Consumer<String> avis) {
        this.disque = disque;
        this.filDisque = filDisque;
        this.filPrincipal = filPrincipal;
        this.horloge = horloge;
        this.avis = avis;
        SauvegardeRegles.Chargement c = disque.charger();
        this.regles = c.regles();
        this.alerte = c.alerte();
        this.ecrites = c.regles();
        if (alerte != null) avis.accept(alerte);
    }

    public Regles regles() { return regles; }

    /** Phrase à montrer au panel, ou null. */
    public String alerte() { return alerte; }

    /** Appelé à chaque changement en mémoire, retour en arrière compris : (avant, après). */
    public void ecouter(BiConsumer<Regles, Regles> ecoute) { this.ecoute = ecoute; }

    public CompletionStage<Issue> pause(boolean pause) {
        CompletableFuture<Issue> issue = new CompletableFuture<>();
        poser(regles.avecPause(pause));
        enfiler(() -> ecrire(regles, ok -> {
            if (!ok) alerte = PAUSE_PERDUE;
            else if (PAUSE_PERDUE.equals(alerte)) alerte = null;
            String fait = pause ? "Apparitions en pause." : "Apparitions relancées.";
            issue.complete(ok ? Issue.faite(fait)
                    : Issue.erreur(fait + " Mais le fichier n'a pas pu être écrit : au redémarrage, ce sera perdu."));
        }));
        return issue;
    }

    /**
     * @param versionBase version que la page affichait ; si elle a changé depuis, rien ne bouge
     * @param phrase      réponse à partir des règles enregistrées
     */
    public CompletionStage<Issue> changer(int versionBase, String acteur, UnaryOperator<Regles> changement,
                                          Function<Regles, String> phrase) {
        CompletableFuture<Issue> issue = new CompletableFuture<>();
        enfiler(() -> {
            Regles avant = regles;
            if (versionBase != avant.version()) {
                issue.complete(Issue.refusee("Quelqu'un a changé les réglages entre-temps. Recharge la page."));
                suivant();
                return;
            }
            Regles apres = changement.apply(avant).signee(acteur, horloge.getAsLong());
            poser(apres);
            ecrire(apres, ok -> {
                if (ok) {
                    alerte = null;
                    issue.complete(Issue.faite(phrase.apply(apres)));
                } else {
                    poser(avant.avecPause(regles.pause()));   // une pause demandée entre-temps reste
                    issue.complete(Issue.erreur(ECHEC));
                }
            });
        });
        return issue;
    }

    /** Fin du serveur, une fois le fil du disque terminé : ce qui n'est pas encore écrit l'est maintenant. */
    public void arreter() {
        if (regles.equals(ecrites)) return;
        try {
            disque.ecrire(regles);
            ecrites = regles;
        } catch (IOException e) {
            avis.accept(ECHEC + " " + e.getMessage());
        }
    }

    private void poser(Regles r) {
        Regles avant = regles;
        regles = r;
        if (!avant.equals(r)) ecoute.accept(avant, r);
    }

    private void enfiler(Runnable travail) {
        attente.add(travail);
        if (!occupe) suivant();
    }

    private void suivant() {
        Runnable r = attente.poll();
        occupe = r != null;
        if (r == null) return;
        try {
            r.run();
        } catch (RuntimeException e) {   // un changement raté ne doit pas bloquer les suivants
            avis.accept("Changement de réglage raté : " + e);
            suivant();
        }
    }

    private void ecrire(Regles r, Consumer<Boolean> suite) {
        filDisque.execute(() -> {
            boolean ok = false;
            try {
                disque.ecrire(r);
                ecrites = r;
                ok = true;
            } catch (IOException | RuntimeException e) {
                avis.accept(ECHEC + " " + e.getMessage());
            }
            boolean fini = ok;
            filPrincipal.execute(() -> {
                try {
                    suite.accept(fini);
                } finally {
                    suivant();
                }
            });
        });
    }
}
