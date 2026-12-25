package fr.reborn.console;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Les dernières lignes de la console, bornées en mémoire.
 *
 * <p>{@link #deposer} est appelé par le fil qui écrit au journal, souvent le fil principal : il range une référence et
 * rien d'autre. Le découpage, le nettoyage, le masquage et la numérotation se font dans {@link #depuis}, appelé par le
 * seul fil d'échange, quand quelqu'un regarde.
 */
final class Tampon {

    static final int LIGNES_GARDEES = 500;
    static final int LONGUEUR_MAX = 2000;
    /** Une pile d'appels de mille lignes ne doit pas chasser tout le reste. */
    static final int LIGNES_PAR_EVENEMENT = 60;

    /** Couleurs du terminal (ANSI) et de Minecraft (§a, §x…). */
    private static final Pattern COULEURS = Pattern.compile(
            "\\u001B\\[[0-9;?]*[ -/]*[@-~]|§[0-9a-fk-orx]", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTROLES = Pattern.compile("\\p{Cntrl}");

    private final Masquage masquage;

    private final Object verrou = new Object();
    private Deque<Evenement> captes = new ArrayDeque<>();
    private long perdus;

    // Fil d'échange seulement.
    private final Deque<Ligne> lignes = new ArrayDeque<>();
    private long numero;

    Tampon(Masquage masquage) {
        this.masquage = masquage;
    }

    void deposer(Evenement evenement) {
        synchronized (verrou) {
            if (captes.size() == LIGNES_GARDEES) {
                captes.removeFirst();
                perdus++;
            }
            captes.addLast(evenement);
        }
    }

    /** Lignes gardées dont le numéro dépasse {@code dernier}, de la plus ancienne à la plus récente. */
    List<Ligne> depuis(long dernier, int max) {
        numeroter();
        return lignes.stream().filter(l -> l.n() > dernier).limit(max).toList();
    }

    private void numeroter() {
        Deque<Evenement> nouveaux;
        synchronized (verrou) {
            nouveaux = captes;
            captes = new ArrayDeque<>();
            // Un message perdu garde son numéro : le trou se voit côté panel.
            numero += perdus;
            perdus = 0;
        }
        for (Evenement e : nouveaux) {
            for (String texte : decouper(e)) {
                if (lignes.size() == LIGNES_GARDEES) lignes.removeFirst();
                lignes.addLast(new Ligne(++numero, e.t(), e.niveau(), e.source(), texte));
            }
        }
    }

    private List<String> decouper(Evenement e) {
        String complet = e.erreur() == null ? e.message() : e.message() + "\n" + pile(e.erreur());
        List<String> toutes = complet.lines().map(this::nettoyer).filter(l -> !l.isBlank()).toList();
        if (toutes.size() <= LIGNES_PAR_EVENEMENT) return toutes;
        List<String> debut = new ArrayList<>(toutes.subList(0, LIGNES_PAR_EVENEMENT));
        debut.add("… " + (toutes.size() - LIGNES_PAR_EVENEMENT) + " lignes de plus au journal du serveur");
        return debut;
    }

    /** Couleurs retirées avant le masquage : elles pourraient couper une adresse en deux. */
    private String nettoyer(String ligne) {
        String sansCouleurs = COULEURS.matcher(couper(ligne, 4 * LONGUEUR_MAX)).replaceAll("");
        return couper(masquage.appliquer(CONTROLES.matcher(sansCouleurs).replaceAll(" ")), LONGUEUR_MAX);
    }

    static String couper(String texte, int max) {
        return texte.length() <= max ? texte : texte.substring(0, max - 1) + "…";
    }

    private static String pile(Throwable erreur) {
        try {
            StringWriter sortie = new StringWriter();
            erreur.printStackTrace(new PrintWriter(sortie));
            return sortie.toString();
        } catch (RuntimeException e) {
            return erreur.getClass().getName();
        }
    }
}
