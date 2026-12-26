package com.reborn.shinobicreatures.monde;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Les créatures vivantes, rangées par case de 64 × 64. Compter autour d'un joueur ne regarde donc que les cases voisines,
 * jamais toutes les créatures.
 */
public final class Registre {

    private final Map<UUID, Creature> toutes = new LinkedHashMap<>();
    private final Map<Case, List<Creature>> parCase = new HashMap<>();
    private int auto;
    private int staff;

    public void ajouter(Creature c, Case place) {
        if (toutes.putIfAbsent(c.id(), c) != null) return;
        c.place(place);
        parCase.computeIfAbsent(place, k -> new ArrayList<>(4)).add(c);
        compter(c, 1);
    }

    /** Oublie une créature. Rend null si elle n'était pas à nous. */
    public Creature retirer(UUID id) {
        Creature c = toutes.remove(id);
        if (c == null) return null;
        sortir(c);
        if (!c.morte()) compter(c, -1);
        return c;
    }

    /** Morte mais encore visible : elle ne compte plus dans les plafonds. */
    void tuer(Creature c) {
        if (c.morte() || !toutes.containsKey(c.id())) return;
        c.mourir();
        compter(c, -1);
    }

    void deplacer(Creature c, Case place) {
        if (place.equals(c.place())) return;
        sortir(c);
        c.place(place);
        parCase.computeIfAbsent(place, k -> new ArrayList<>(4)).add(c);
    }

    private void sortir(Creature c) {
        List<Creature> l = parCase.get(c.place());
        if (l == null) return;
        l.remove(c);
        if (l.isEmpty()) parCase.remove(c.place());
    }

    private void compter(Creature c, int n) {
        if (c.origine() == Origine.AUTO) auto += n;
        else staff += n;
    }

    public Creature trouver(UUID id) { return toutes.get(id); }

    public Collection<Creature> toutes() { return Collections.unmodifiableCollection(toutes.values()); }

    public int auto() { return auto; }

    public int staff() { return staff; }

    /** Passe chaque créature vivante à moins de {@code rayon} blocs, à plat, des seules cases touchées par le rayon. */
    public void autour(String monde, double x, double z, double rayon, Consumer<Creature> suite) {
        for (int cx = Case.coord(x - rayon); cx <= Case.coord(x + rayon); cx++) {
            for (int cz = Case.coord(z - rayon); cz <= Case.coord(z + rayon); cz++) {
                List<Creature> l = parCase.get(new Case(monde, cx, cz));
                if (l == null) continue;
                for (Creature c : l) {
                    if (!c.morte() && c.distanceCarree(x, z) <= rayon * rayon) suite.accept(c);
                }
            }
        }
    }

    /** @param origine null pour toutes */
    public int compter(String monde, double x, double z, double rayon, Origine origine) {
        int[] n = {0};
        autour(monde, x, z, rayon, c -> { if (origine == null || c.origine() == origine) n[0]++; });
        return n[0];
    }
}
