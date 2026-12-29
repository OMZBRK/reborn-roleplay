package fr.reborn.outil.combat;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Touches par défaut et libellés (décisions des 23 et 24/12 : C garde, G esquive, V recharge, R coup lourd ; X est la course
 * de chakra de reborn-hud). Les codes sont des positions physiques (SDL3, Minecraft 26.3 : 25 = V, 65 = F8, 66 = F9) ;
 * 0 = aucune touche.
 */
enum Touches {
    GARDE("guard", 6, "Garde et parade (aussi clic droit)"),
    ESQUIVE("dodge", 10, "Esquive"),
    RECHARGE("charge", 25, "Recharger le chakra (maintenir)"),
    LOURD("heavy", 21, "Coup lourd (maintenir : charge)"),
    COMBAT("combat", 15, "Mode combat (maintenir : choisir le style)"),
    TECHNIQUES("techniques", 65, "Placer les techniques sur la barre"),
    ARBRE("arbre", 66, "Arbre de compétences"),
    VUE("vue", 0, "Réglages de la vue et du viseur"),
    EPAULE("epaule", 0, "Changer d'épaule (caméra)"),
    FOURREAU("sheath_roar", 0, "Ranger ou sortir le sabre, rugissement (griffes)"),
    GESTE("gesture", 0, "Coupe libre à la souris (maintenir)");

    final String cle, nom;
    final int code;

    Touches(String cle, int code, String nom) {
        this.cle = cle;
        this.code = code;
        this.nom = nom;
    }

    static final String PREFIXE = "key." + Noms.ESPACE + ".";

    /** Fichier de langue complet : nos libellés, plus ceux du mod que l'outil ne connaît pas encore. Tout Reborn est en français, quelle que soit la langue du jeu. */
    static Map<String, String> langue(Map<String, String> duMod) {
        Map<String, String> l = new LinkedHashMap<>();
        for (String k : duMod.keySet()) {
            if (k.startsWith("key.category.")) l.put(k, "Reborn : combat");
        }
        for (Touches t : values()) l.put(PREFIXE + t.cle, t.nom);
        duMod.forEach((k, v) -> l.putIfAbsent(k, TextesFr.corriger(v)));
        return l;
    }
}
