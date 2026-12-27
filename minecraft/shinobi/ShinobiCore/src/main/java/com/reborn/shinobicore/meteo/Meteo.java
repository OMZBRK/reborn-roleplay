package com.reborn.shinobicore.meteo;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.panel.Champs;

import java.util.List;

/**
 * Une météo posée : type, intensité 0..1, échéance (ms Unix, 0 = sans fin).
 *
 * @param panel posée depuis le panel : gardée sur le disque
 */
record Meteo(byte type, float intensite, long fin, boolean panel) {

    static final byte CLAIR = 0, PLUIE = 1, SABLE = 2, BRUME = 3, BLIZZARD = 4, TEMPETE_SABLE = 5;
    static final List<String> TYPES = List.of("clair", "pluie", "sable", "brume", "blizzard", "tempetesable");
    static final List<String> NOMS = List.of("clair", "pluie", "vent de sable", "brume", "blizzard", "tempête de sable");
    static final Meteo CLAIRE = new Meteo(CLAIR, 0f, 0L);

    /** Posée en jeu. */
    Meteo(byte type, float intensite, long fin) { this(type, intensite, fin, false); }

    boolean expiree(long now) { return fin > 0 && now >= fin; }

    /** Temps restant en ms, 0 si elle est sans fin. */
    long reste(long now) { return fin > 0 ? Math.max(0, fin - now) : 0; }

    int pourcent() { return Math.round(intensite * 100); }

    /** Tempêtes dont l'intensité se règle aussi en blocs de visibilité. */
    static boolean visibilite(int type) { return type == BLIZZARD || type == TEMPETE_SABLE; }

    /** @param dureeMs 0 = sans fin */
    String description(long dureeMs) {
        String s = NOMS.get(type);
        if (type != CLAIR) {
            s += " " + pourcent() + " %";
            if (visibilite(type)) s += " (visibilité ~" + Math.round(MeteoCommand.visibilite(intensite)) + " blocs)";
        }
        if (dureeMs > 0) s += " pendant " + texteDuree(dureeMs);
        return s;
    }

    /** Les champs d'une météo, les mêmes dans le fichier et dans le détail envoyé au panel. */
    JsonObject dans(JsonObject o) {
        o.addProperty("type", TYPES.get(type));
        o.addProperty("intensite", pourcent());
        o.addProperty("finA", fin > 0 ? fin : null);
        return o;
    }

    /** L'échéance gardée dans le fichier. */
    static long fin(JsonObject o) { return Champs.absent(o, "finA") ? 0L : Champs.instant(o, "finA"); }

    /** Météo globale ou de monde, venue du panel. « clair » y est permis, et son intensité n'est pas lue. */
    static Meteo large(JsonObject o, long fin) {
        byte type = type(o, CLAIR);
        return new Meteo(type, type == CLAIR ? 0f : intensite(o), fin, true);
    }

    static float intensite(JsonObject o) { return Champs.entier(o, "intensite", 1, 100) / 100f; }

    /** @param premier premier type permis : {@link #CLAIR}, ou {@link #PLUIE} pour une zone */
    static byte type(JsonObject o, byte premier) {
        int t = TYPES.indexOf(Champs.texte(o, "type", 1, 20));
        if (t < premier) throw new Champs.Invalide("type : " + String.join(", ", TYPES.subList(premier, TYPES.size())) + ".");
        return (byte) t;
    }

    private static String texteDuree(long ms) {
        long s = Math.max(1, Math.round(ms / 1000.0));
        if (s % 3600 == 0) return (s / 3600) + " h";
        if (s >= 60 && s % 60 == 0) return (s / 60) + " min";
        if (s > 90) return (s / 60) + " min " + (s % 60) + " s";
        return s + " s";
    }
}
