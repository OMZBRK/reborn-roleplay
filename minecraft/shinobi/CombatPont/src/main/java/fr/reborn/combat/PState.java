package fr.reborn.combat;

import fr.reborn.combat.pont.Suivi;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
final class PState {
    /** Champ ajouté par l'adaptateur. */
    Suivi reborn;
    boolean mod;
    Move move;
    int moveTick;
    String bufferedInput, pendingY;
    boolean yHeld, guarding, guardHeld, blade, charging;
    long dodgeUntil, chargePause;
    int chargeTicks;
    float energie, endurance;
    boolean aura, aBout, tient, ancre;
    long enduranceDes;
    int saisie;
    Object prison;
    Location harpon;
    Vector kamiElan;
    LivingEntity lotusCible, proie, portee;
    final List<LivingEntity> emportes = List.of();
    final Map<String, Long> techReady = Map.of();
    boolean busy() { return false; }
}
