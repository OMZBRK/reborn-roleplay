package com.reborn.shinobicreatures.regles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Tout ce que le panel règle (docs/technique/CREATURES.md §3.3). Immuable : un changement fait une nouvelle copie. */
public record Regles(int version, long modifieA, String modifiePar, boolean pause, int plafondJoueur, int plafondServeur,
                     List<String> mondes, List<ZoneInterdite> zones, Map<GroupeBiomes, List<Apparition>> groupes) {

    public Regles {
        mondes = List.copyOf(mondes);
        zones = List.copyOf(zones);
        Map<GroupeBiomes, List<Apparition>> copie = new EnumMap<>(GroupeBiomes.class);
        groupes.forEach((g, l) -> { if (!l.isEmpty()) copie.put(g, List.copyOf(l)); });
        groupes = Collections.unmodifiableMap(copie);
    }

    /** Contenu d'origine : en pause, aucun monde. Rien n'apparaît sans une décision du staff. */
    public static Regles origine() {
        Map<GroupeBiomes, List<Apparition>> g = new EnumMap<>(GroupeBiomes.class);
        Apparition loups = new Apparition("loup_blanc", 0.2, Apparition.Habitat.SURFACE, 2, 4, 20);
        g.put(GroupeBiomes.FORETS, List.of(new Apparition("sanglier", 1, Apparition.Habitat.SURFACE, 1, 3, 10)));
        g.put(GroupeBiomes.TAIGAS, List.of(loups));
        g.put(GroupeBiomes.NEIGE, List.of(loups));
        return new Regles(1, 0, "", true, 6, 60, List.of(), List.of(), g);
    }

    public List<Apparition> de(GroupeBiomes groupe) {
        return groupes.getOrDefault(groupe, List.of());
    }

    /** L'apparition de cette espèce dans ce groupe, ou null. */
    public Apparition de(GroupeBiomes groupe, String espece) {
        for (Apparition a : de(groupe)) if (a.espece().equals(espece)) return a;
        return null;
    }

    public boolean interdit(String monde, double x, double z) {
        for (ZoneInterdite zone : zones) if (zone.contient(monde, x, z)) return true;
        return false;
    }

    /**
     * Le premier point permis en allant tout droit, du côté le plus court ; ce point lui-même s'il est déjà permis. Passe
     * par-dessus les zones qui se touchent.
     */
    public double[] sortie(String monde, double x, double z) {
        double[] mieux = null;
        for (int cote = 0; cote < 4; cote++) {
            double[] p = {x, z};
            for (ZoneInterdite zone = autour(monde, p); zone != null; zone = autour(monde, p)) zone.franchir(p, cote);
            if (mieux == null || Math.hypot(p[0] - x, p[1] - z) < Math.hypot(mieux[0] - x, mieux[1] - z)) mieux = p;
        }
        return mieux;
    }

    private ZoneInterdite autour(String monde, double[] p) {
        for (ZoneInterdite zone : zones) if (zone.contient(monde, p[0], p[1])) return zone;
        return null;
    }

    /** Noms d'espèces cités, même ceux dont le fichier a disparu. */
    public List<String> especes() {
        List<String> noms = new ArrayList<>();
        groupes.values().forEach(l -> l.forEach(a -> { if (!noms.contains(a.espece())) noms.add(a.espece()); }));
        return noms;
    }

    /** La pause ne change ni la version ni l'auteur du dernier réglage. */
    public Regles avecPause(boolean p) {
        return new Regles(version, modifieA, modifiePar, p, plafondJoueur, plafondServeur, mondes, zones, groupes);
    }

    public Regles avecPlafonds(int joueur, int serveur) {
        return new Regles(version, modifieA, modifiePar, pause, joueur, serveur, mondes, zones, groupes);
    }

    public Regles avecMondes(List<String> m, List<ZoneInterdite> z) {
        return new Regles(version, modifieA, modifiePar, pause, plafondJoueur, plafondServeur, m, z, groupes);
    }

    public Regles avecGroupes(Map<GroupeBiomes, List<Apparition>> g) {
        return new Regles(version, modifieA, modifiePar, pause, plafondJoueur, plafondServeur, mondes, zones, g);
    }

    /** Version suivante, signée et datée. */
    public Regles signee(String acteur, long maintenant) {
        String a = acteur == null ? "" : acteur.length() > 40 ? acteur.substring(0, 40) : acteur;
        return new Regles(version + 1, maintenant, a, pause, plafondJoueur, plafondServeur, mondes, zones, groupes);
    }
}
