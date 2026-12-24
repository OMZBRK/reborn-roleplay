package fr.reborn.combat;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
public final class Proto {
    private Proto() { }
    static void send(Player p, byte[] message) { }
    static void broadcast(Location l, byte[] message) { }
    static byte[] couleur(int entite, int couleur) { return null; }
    static byte[] stop(int entite) { return null; }
    static byte[] aura(int entite, int ticks, int niveau, int couleur) { return null; }
}
