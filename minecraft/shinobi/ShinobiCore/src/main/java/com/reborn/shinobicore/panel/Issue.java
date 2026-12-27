package com.reborn.shinobicore.panel;

/** Issue d'un geste du staff, dans nos mots à nous : {@code PontStaff} la traduit pour RebornConsole. */
public record Issue(Genre genre, String detail) {

    public enum Genre { FAITE, REFUSEE, INCONNUE, MAL_ECRITE, ERREUR }

    public static Issue faite(String detail) { return new Issue(Genre.FAITE, detail); }

    public static Issue refusee(String raison) { return new Issue(Genre.REFUSEE, raison); }

    public static Issue inconnue(String action) { return new Issue(Genre.INCONNUE, action); }

    public static Issue malEcrite(String detail) { return new Issue(Genre.MAL_ECRITE, detail); }

    public static Issue erreur(String detail) { return new Issue(Genre.ERREUR, detail); }

    /** Le geste est fait en jeu ; s'il n'a pas pu être écrit sur le disque, le staff doit le savoir. */
    public static Issue enregistree(boolean ecrite, String phrase) {
        return ecrite ? faite(phrase)
                : erreur("Fait, mais perdu au redémarrage : le fichier n'a pas pu être écrit. " + phrase);
    }
}
