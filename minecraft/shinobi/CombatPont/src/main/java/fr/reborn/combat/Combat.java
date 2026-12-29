package fr.reborn.combat;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class Combat {
    Bete bete;
    PState state(LivingEntity e) { return null; }
    PState peek(LivingEntity e) { return null; }
    long now() { return 0; }
    boolean stunned(LivingEntity e) { return false; }
    void setStyle(Player p, int style, boolean son) { }
    void lowerGuard(LivingEntity e, PState s) { }
    void unfreeze(LivingEntity e) { }
    boolean inebranlable(LivingEntity e) { return false; }
    void cloue(LivingEntity e, boolean oui) { }
    void eteintAura(LivingEntity e, PState s) { }
    /** Le corps d'origine de {@code tickFighter}, renommé par l'adaptateur. */
    void tickMoteur(LivingEntity e, PState s) { }
    void closeBlade(Player p, PState s, boolean fin) { }
    void anim(LivingEntity e, String clip, float vitesse, float libreA, float lacet, boolean deplacement) { }
    /* Privés dans le moteur, ouverts par l'adaptateur. */
    NamespacedKey kChargeSpeed, kChargeJump;
    static void addMod(LivingEntity e, Attribute a, NamespacedKey cle, double montant) { }
    static void vfxEnergie(String modele, Location l, float lacet, float tangage, float roulis, float taille, LivingEntity e) { }
    void montreAura(LivingEntity e) { }
    void stopCharge(LivingEntity e, PState s, boolean couperAnim) { }
    void sendState(Player p, PState s, boolean style) { }
    /** Le corps d'origine de {@code damage}, renommé par l'adaptateur. */
    boolean degatsMoteur(LivingEntity p, LivingEntity t, float montant) { return false; }
    /** De même pour {@code visable}. */
    static boolean visableMoteur(LivingEntity p, LivingEntity e) { return false; }
}
