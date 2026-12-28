package com.reborn.shinobicore.util;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;

/**
 * Mode de jeu rendu à un joueur qu'on sort du créatif ou du spectateur (mise à terre, fin de {@code /staff build},
 * connexion après un crash). Rendre SURVIVAL en dur laissait casser la map sur un serveur en ADVENTURE.
 */
public final class ModeDeJeu {

    private ModeDeJeu() { }

    /**
     * Le mode à rendre maintenant.
     *
     * @param avant le mode d'avant s'il est connu, sinon {@code null}
     */
    public static GameMode rendu(GameMode avant) {
        return choisir(avant, duServeur());
    }

    /**
     * Le mode donné aux nouveaux joueurs. {@code Bukkit.getDefaultGameMode()} lit celui du monde principal, que Paper
     * n'aligne sur {@code server.properties} qu'au démarrage d'après : une carte importée ou un {@code gamemode} qui
     * vient de changer rendait encore l'ancien. L'API ne donne pas l'autre ; elle reste le repli.
     */
    private static GameMode duServeur() {
        try {
            Object serveur = Bukkit.getServer().getClass().getMethod("getServer").invoke(Bukkit.getServer());
            Object mode = serveur.getClass().getMethod("getDefaultGameType").invoke(serveur);
            return GameMode.valueOf(((Enum<?>) mode).name());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Bukkit.getDefaultGameMode();
        }
    }

    /** Règle pure : le mode d'avant, sinon celui du serveur, sinon SURVIVAL — jamais CREATIVE ni SPECTATOR. */
    static GameMode choisir(GameMode avant, GameMode parDefaut) {
        if (normal(avant)) return avant;
        return normal(parDefaut) ? parDefaut : GameMode.SURVIVAL;
    }

    private static boolean normal(GameMode m) {
        return m == GameMode.SURVIVAL || m == GameMode.ADVENTURE;
    }
}
