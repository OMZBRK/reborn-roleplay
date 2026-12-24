package com.reborn.shinobicore.combat;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.character.ChakraAffinity;
import com.reborn.shinobicore.ko.injury.DamageOrigin;

/** Règles pures du service de combat : aucun appel au serveur, tout est testé. */
public final class CombatRegles {

    /** Réserve à zéro = KO d'épuisement : payer une technique laisse toujours au moins ce reste. */
    public static final double RESTE_MINIMAL = 1.0;

    private CombatRegles() { }

    /** La question à poser à la matrice des états ({@code etats.yml}) pour cette action. */
    public static Capacite capacite(Action a) {
        return switch (a) {
            case STYLE -> Capacite.DEGAINER;
            case COUP_MAINS -> Capacite.FRAPPER_MAINS;
            case COUP_ARME -> Capacite.FRAPPER_ARME;
            case GARDE -> Capacite.GARDER;
            case ESQUIVE -> Capacite.MOBILITE;
            case SAUT -> Capacite.SAUTER;
            case TECHNIQUE -> Capacite.TECHNIQUE;
            case RECHARGE -> Capacite.CANALISER;
        };
    }

    /**
     * Le moteur de combat laisse lever la garde pendant son propre étourdi (« garde toujours ») : la ligne
     * {@code controle.ETOURDI} ne bloque donc pas la garde quand c'est lui qui a étourdi.
     */
    public static boolean toleree(Action a, String ligne, boolean etourdiParLeMoteur) {
        return a == Action.GARDE && etourdiParLeMoteur && ligne != null && ligne.startsWith("controle.ETOURDI");
    }

    /** Coût après la réduction de Contrôle ({@code reduction} de 0 à 1) ; jamais négatif. */
    public static double cout(double base, double reduction) {
        if (!(base > 0)) return 0;
        return base * (1.0 - Math.max(0.0, Math.min(1.0, reduction)));
    }

    public static boolean peutPayer(double courant, double cout) {
        return cout <= 0 || courant - cout >= RESTE_MINIMAL;
    }

    /**
     * Points rendus par {@code secondes} de recharge maintenue : une part de la réserve par seconde, multipliée par la
     * nourriture. Une dette d'épuisement compte dans ce qui manque (elle est remboursée d'abord) ; jamais plus que le plein.
     */
    public static double recharge(double max, double courant, double dette, double parSeconde, double secondes, double facteur) {
        double manque = Math.max(0, max - courant) + Math.max(0, dette);
        double rendu = max * parSeconde * secondes * facteur;
        return rendu > 0 ? Math.min(manque, rendu) : 0;
    }

    /** Un corps à terre ne perd connaissance sous un nouveau coup qu'après la grâce (le combo en cours ne l'achève pas). */
    public static boolean achevable(long tombeDepuis, long maintenant, long graceMs) {
        return maintenant - tombeDepuis >= Math.max(0L, graceMs);
    }

    /** Origine de la blessure d'un coup porté par le moteur de combat. */
    public static DamageOrigin origine(boolean arme, ChakraAffinity nature) {
        if (nature != null) {
            switch (nature) {
                case KATON: return DamageOrigin.KATON;
                case SUITON: return DamageOrigin.SUITON;
                case FUTON: return DamageOrigin.FUUTON;
                case DOTON: return DamageOrigin.DOTON;
                case RAITON: return DamageOrigin.RAITON;
                default: break;
            }
        }
        return arme ? DamageOrigin.KENJUTSU : DamageOrigin.TAIJUTSU;
    }
}
