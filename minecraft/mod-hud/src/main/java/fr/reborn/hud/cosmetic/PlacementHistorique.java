package fr.reborn.hud.cosmetic;

import java.util.ArrayDeque;
import java.util.Deque;

/** Annuler / Rétablir de l'outil de placement, tous objets confondus. Pur, testé avec {@link PlacementCalcul}. */
public final class PlacementHistorique {

    private static final int MAX = 100;
    /** Deux petits réglages du même bouton à moins de tant de ms : un seul pas. */
    private static final long SUITE_MS = 700;

    /** Un pas : l'objet, comment il était, comment il est. */
    public record Pas(String id, CosmeticTransform avant, CosmeticTransform apres, String geste, long quand) {}

    private final Deque<Pas> faits = new ArrayDeque<>(), defaits = new ArrayDeque<>();

    /** Note un changement ; {@code geste} regroupe les crans d'un même bouton (null : jamais regroupé). */
    public void noter(String id, CosmeticTransform avant, CosmeticTransform apres, String geste, long quand) {
        if (avant.serialize().equals(apres.serialize())) return;
        defaits.clear();
        Pas p = faits.peek();
        if (geste != null && p != null && geste.equals(p.geste) && id.equals(p.id) && quand - p.quand < SUITE_MS) {
            faits.pop();
            avant = p.avant;
        }
        faits.push(new Pas(id, avant.copy(), apres.copy(), geste, quand));
        if (faits.size() > MAX) faits.removeLast();
    }

    public boolean peutAnnuler() { return !faits.isEmpty(); }

    public boolean peutRetablir() { return !defaits.isEmpty(); }

    /** Le pas défait (reprendre {@code avant}), ou null. */
    public Pas annuler() {
        Pas p = faits.poll();
        if (p != null) defaits.push(p);
        return p;
    }

    /** Le pas refait (reprendre {@code apres}), ou null. */
    public Pas retablir() {
        Pas p = defaits.poll();
        if (p != null) faits.push(p);
        return p;
    }
}
