package com.reborn.shinobicore.corde;

import java.util.Locale;
import java.util.Map;

/**
 * Canal {@code reborn:corde} (S2C, JSON UTF-8 brut sans préfixe), version 1 :
 * {@code {"v":1,"t":"liens","l":[{"e":<entityId>,"m":"haut"|"complet"}]}}. Chaque paquet est la <b>liste complète</b>
 * des ligotés que ce joueur doit voir (lui compris) : le mod remplace ce que le serveur lui avait donné. Une liste vide
 * libère tout. Calculs purs, testés sans serveur.
 */
public final class CordeProtocole {

    public static final String CANAL = "reborn:corde";
    public static final int VERSION = 1;

    /** Les deux variantes dessinées par le mod (CordeLigotes.HAUT, COMPLET). */
    public enum Mode {
        /** Bras et torse liés, jambes libres. */
        HAUT("haut"),
        /** Bras, torse, genoux et chevilles liés. */
        COMPLET("complet");

        public final String id;

        Mode(String id) { this.id = id; }
    }

    private CordeProtocole() {}

    /**
     * L'argument de {@code /ligoter} : {@code haut}, {@code complet} (ou {@code tout}), {@code off} (ou {@code aucun},
     * {@code libre}) donne {@code null} ; {@code IllegalArgumentException} sinon.
     */
    public static Mode lireMode(String arg) {
        String a = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        return switch (a) {
            case "haut", "buste" -> Mode.HAUT;
            case "complet", "tout" -> Mode.COMPLET;
            case "off", "aucun", "libre", "retirer" -> null;
            default -> throw new IllegalArgumentException(arg);
        };
    }

    /** Le paquet pour une liste {@code entityId → mode} (l'ordre de la carte est gardé : une TreeMap le rend stable). */
    public static String json(Map<Integer, Mode> liens) {
        StringBuilder b = new StringBuilder(32 + liens.size() * 24);
        b.append("{\"v\":").append(VERSION).append(",\"t\":\"liens\",\"l\":[");
        boolean premier = true;
        for (Map.Entry<Integer, Mode> e : liens.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            if (!premier) b.append(',');
            premier = false;
            b.append("{\"e\":").append(e.getKey().intValue()).append(",\"m\":\"").append(e.getValue().id).append("\"}");
        }
        return b.append("]}").toString();
    }

    /** Même monde déjà vérifié : la distance au carré entre deux points reste-t-elle sous {@code portee} ? */
    public static boolean aPortee(double dx, double dy, double dz, double portee) {
        return dx * dx + dy * dy + dz * dz <= portee * portee;
    }
}
