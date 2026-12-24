package com.reborn.shinobicore.emplacement;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Un message du mod sur {@code reborn:techniques}, lu sans jamais lever : tout ce qui n'est pas un message complet de la
 * bonne version donne null.
 *
 * @param action {@code ouvrir}, {@code poser} ou {@code echanger}
 * @param c      case visée, -1 si absente
 * @param d      seconde case d'un échange, -1 si absente
 * @param jeton  le joueur a confirmé la dépense
 */
record Demande(String action, int c, int d, String id, boolean jeton) {

    static final int VERSION = 1;

    static Demande lire(String json) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.get("v").getAsDouble() != VERSION) return null;
            String a = o.get("a").getAsString();
            return switch (a) {
                case "ouvrir" -> new Demande(a, -1, -1, null, false);
                case "poser" -> new Demande(a, entier(o, "c"), -1, o.get("id").getAsString(),
                        o.has("jeton") && o.get("jeton").getAsBoolean());
                case "echanger" -> new Demande(a, entier(o, "c"), entier(o, "d"), null, false);
                default -> null;
            };
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /** Une case de 0 à 7, sinon -1. Lu en double : un entier démesuré ne coûte rien. */
    private static int entier(JsonObject o, String cle) {
        double v = o.get(cle).getAsDouble();
        return v == Math.rint(v) && v >= 0 && v < EmplacementsRegles.MAX ? (int) v : -1;
    }
}
