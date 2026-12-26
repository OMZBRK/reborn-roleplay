package com.reborn.shinobicreatures;

/** Issue d'un ordre du panel, dans nos mots à nous : {@code PontCreatures} la traduit pour RebornConsole. */
public record Issue(Genre genre, String detail) {

    public enum Genre { FAITE, REFUSEE, INCONNUE, MAL_ECRITE, ERREUR }

    public static Issue faite(String detail) { return new Issue(Genre.FAITE, detail); }

    public static Issue refusee(String raison) { return new Issue(Genre.REFUSEE, raison); }

    public static Issue inconnue(String action) { return new Issue(Genre.INCONNUE, action); }

    public static Issue malEcrite(String detail) { return new Issue(Genre.MAL_ECRITE, detail); }

    public static Issue erreur(String detail) { return new Issue(Genre.ERREUR, detail); }
}
