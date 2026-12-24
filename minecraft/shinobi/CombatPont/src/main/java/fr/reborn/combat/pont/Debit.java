package fr.reborn.combat.pont;

/**
 * Limite d'envoi par joueur. Un vrai joueur n'approche jamais ces valeurs ; un client modifié ne peut ni remplir le
 * journal, ni faire diffuser des centaines de sons et de couleurs aux joueurs proches.
 */
public final class Debit {

    /** Messages par seconde, tous types confondus. */
    static final int PAR_SECONDE = 60;
    /** Un message de jeu tient en quelques octets ; seul le rapport de diagnostic est long. */
    static final int TAILLE_JEU = 256, TAILLE_RAPPORT = 32 * 1024;

    private long seconde;
    private int recus;
    private final long[] dernier = new long[32];

    /** Vrai si ce message peut être lu. */
    public boolean passe(int op, int taille, long maintenant) {
        if (op < 0 || op >= dernier.length) return false;
        if (taille > (op == Regles.RAPPORT ? TAILLE_RAPPORT : TAILLE_JEU)) return false;
        if (maintenant - seconde >= 1000L || maintenant < seconde) {
            seconde = maintenant;
            recus = 0;
        }
        if (++recus > PAR_SECONDE) return false;
        long attente = switch (op) {
            case Regles.BONJOUR -> 2000L;          // renvoie tout le catalogue
            case Regles.COULEUR -> 250L;           // diffusé et enregistré
            case Regles.STYLE -> 300L;             // son et modèle vus de tous
            case Regles.ARBRE -> 150L;
            default -> 0L;
        };
        if (attente > 0 && dernier[op] != 0 && maintenant - dernier[op] < attente && maintenant >= dernier[op]) return false;
        dernier[op] = maintenant;
        return true;
    }
}
