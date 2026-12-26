package fr.reborn.console.pont;

/** Issue d'un ordre. {@code detail} : phrase en français montrée au staff, coupée à 200 caractères. */
public record ResultatOrdre(Etat etat, String detail) {

    public enum Etat { FAITE, REFUSEE, INCONNUE, MAL_ECRITE, ERREUR }

    public static ResultatOrdre faite(String detail) { return new ResultatOrdre(Etat.FAITE, detail); }

    public static ResultatOrdre refusee(String raison) { return new ResultatOrdre(Etat.REFUSEE, raison); }

    public static ResultatOrdre inconnue(String action) {
        return new ResultatOrdre(Etat.INCONNUE, "Ordre inconnu de ce serveur : " + action + ".");
    }

    public static ResultatOrdre malEcrite(String detail) { return new ResultatOrdre(Etat.MAL_ECRITE, detail); }

    public static ResultatOrdre erreur(String detail) { return new ResultatOrdre(Etat.ERREUR, detail); }
}
