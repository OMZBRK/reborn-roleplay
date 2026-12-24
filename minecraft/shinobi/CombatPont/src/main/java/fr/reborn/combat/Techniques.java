package fr.reborn.combat;

import java.util.List;
import java.util.Map;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Techniques {
    static final Map<Integer, List<Tech>> PAR_STYLE = Map.of();
    private Techniques() { }
    static Tech get(String id) { return null; }
    static byte[] catalogue() { return null; }
    static byte[] recharge(String id, int ticks) { return null; }
    enum Ou { SOL, AIR, LIBRE }
    record Tech(String id, String nom, int recharge, Ou ou, int cout, int col, int ligne, List<String> requis, String desc) { }
}
