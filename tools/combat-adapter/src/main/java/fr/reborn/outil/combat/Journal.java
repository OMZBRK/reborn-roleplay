package fr.reborn.outil.combat;

import java.util.ArrayList;
import java.util.List;

/** Ce que l'outil a fait, ce qu'il n'a pas trouvé, et ce qui empêche de livrer. */
public final class Journal {

    public final List<String> alertes = new ArrayList<>(), erreurs = new ArrayList<>();
    /** Correctifs appliqués, écrits dans le jar de sortie. */
    public final List<String> faits = new ArrayList<>();

    void titre(String t) { System.out.println("\n== " + t); }

    public void fait(String s) {
        faits.add(s);
        System.out.println("   ok  " + s);
    }

    public void info(String s) { System.out.println("       " + s); }

    /** Point d'accroche facultatif introuvable : déjà corrigé par le développeur, ou code changé. */
    public void alerte(String s) {
        alertes.add(s);
        System.out.println("   !!  " + s);
    }

    public void erreur(String s) {
        erreurs.add(s);
        System.out.println("   XX  " + s);
    }
}
