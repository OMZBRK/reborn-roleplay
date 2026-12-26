package com.reborn.shinobicreatures.monde;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Les joueurs rangés par case, refaits une fois par seconde. Savoir qui est près d'une créature ne regarde ainsi que ses
 * voisins. Les positions, elles, sont lues au moment de la question.
 */
public final class Joueurs {

    private Map<Case, List<Player>> parCase = Map.of();

    public void noter(Collection<? extends Player> enLigne) {
        if (enLigne.isEmpty()) {
            parCase = Map.of();
            return;
        }
        Map<Case, List<Player>> m = new HashMap<>();
        for (Player p : enLigne) {
            m.computeIfAbsent(Case.de(p.getWorld().getName(), p.getX(), p.getZ()), k -> new ArrayList<>(4)).add(p);
        }
        parCase = m;
    }

    /** Passe chaque joueur à moins de {@code rayon} blocs, à plat. */
    public void autour(String monde, double x, double z, double rayon, Consumer<Player> suite) {
        if (parCase.isEmpty()) return;
        for (int cx = Case.coord(x - rayon); cx <= Case.coord(x + rayon); cx++) {
            for (int cz = Case.coord(z - rayon); cz <= Case.coord(z + rayon); cz++) {
                List<Player> l = parCase.get(new Case(monde, cx, cz));
                if (l == null) continue;
                for (Player p : l) if (proche(p, monde, x, z, rayon)) suite.accept(p);
            }
        }
    }

    public boolean unSeul(String monde, double x, double z, double rayon) {
        if (parCase.isEmpty()) return false;
        for (int cx = Case.coord(x - rayon); cx <= Case.coord(x + rayon); cx++) {
            for (int cz = Case.coord(z - rayon); cz <= Case.coord(z + rayon); cz++) {
                List<Player> l = parCase.get(new Case(monde, cx, cz));
                if (l == null) continue;
                for (Player p : l) if (proche(p, monde, x, z, rayon)) return true;
            }
        }
        return false;
    }

    /** Un joueur parti ou passé ailleurs depuis la dernière seconde ne compte pas. */
    private static boolean proche(Player p, String monde, double x, double z, double rayon) {
        double dx = p.getX() - x, dz = p.getZ() - z;
        return dx * dx + dz * dz <= rayon * rayon && p.isOnline() && p.getWorld().getName().equals(monde);
    }
}
