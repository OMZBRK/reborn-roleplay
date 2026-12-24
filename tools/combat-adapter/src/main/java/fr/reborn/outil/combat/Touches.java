package fr.reborn.outil.combat;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Touches par défaut et libellés (décision du 23/12 : en combat C garde, G esquive, X recharge, R coup lourd). Les codes
 * sont des positions physiques (SDL3, Minecraft 26.3 : 65 = F8, 66 = F9) ; 0 = aucune touche.
 */
enum Touches {
    GARDE("guard", 6, "Garde et parade (aussi clic droit)", "Guard and parry (also right click)"),
    ESQUIVE("dodge", 10, "Esquive", "Dodge"),
    RECHARGE("charge", 27, "Recharger le chakra (maintenir)", "Recharge chakra (hold)"),
    LOURD("heavy", 21, "Coup lourd (maintenir : charge)", "Heavy attack (hold to charge)"),
    COMBAT("combat", 15, "Mode combat (maintenir : choisir le style)", "Combat mode (hold to pick a style)"),
    TECHNIQUES("techniques", 65, "Placer les techniques sur la barre", "Arrange techniques on the bar"),
    ARBRE("arbre", 66, "Arbre de compétences", "Skill tree"),
    VUE("vue", 0, "Réglages de la vue et du viseur", "Camera and crosshair settings"),
    EPAULE("epaule", 0, "Changer d'épaule (caméra)", "Swap camera shoulder"),
    FOURREAU("sheath_roar", 0, "Fourreau (katana), rugissement (griffes)", "Sheathe (katana), roar (claws)"),
    GESTE("gesture", 0, "Coupe libre à la souris (maintenir)", "Free cut with the mouse (hold)");

    final String cle, fr, en;
    final int code;

    Touches(String cle, int code, String fr, String en) {
        this.cle = cle;
        this.code = code;
        this.fr = fr;
        this.en = en;
    }

    static final String PREFIXE = "key." + Noms.ESPACE + ".";

    /** Fichier de langue complet : nos libellés, plus ceux du mod que l'outil ne connaît pas encore. */
    static Map<String, String> langue(Map<String, String> duMod, boolean francais) {
        Map<String, String> l = new LinkedHashMap<>();
        for (String k : duMod.keySet()) {
            if (k.startsWith("key.category.")) l.put(k, francais ? "Reborn : combat" : "Reborn: combat");
        }
        for (Touches t : values()) l.put(PREFIXE + t.cle, francais ? t.fr : t.en);
        duMod.forEach((k, v) -> l.putIfAbsent(k, TextesFr.corriger(v)));
        return l;
    }
}
