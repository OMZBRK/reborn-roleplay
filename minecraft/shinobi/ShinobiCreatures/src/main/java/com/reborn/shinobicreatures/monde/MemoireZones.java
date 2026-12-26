package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.regles.Apparition;

import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * Quand chaque zone de 64 × 64 a le droit de se (re)peupler, espèce par espèce. Temps en ticks du serveur.
 *
 * <ul>
 *   <li>Une zone jamais vue a une échéance au hasard, comptée depuis le démarrage, la fin de la dernière pause,
 *       l'autorisation de son monde ou l'ajout de l'espèce : rien n'apparaît d'un coup.</li>
 *   <li>Une zone qui perd un groupe attend le délai de repeuplement, quelle que soit la raison.</li>
 *   <li>À chaque échéance, un tirage neuf dit combien de groupes la zone doit avoir. S'il en faut moins, les groupes en
 *       trop s'en vont. Sinon une zone occupée garderait tout ce qu'elle a tiré, et « rare » finirait en « un groupe
 *       partout » au bout de quelques heures.</li>
 *   <li>Changer un réglage ne réveille personne : il s'applique à la prochaine échéance.</li>
 * </ul>
 */
public final class MemoireZones {

    static final int TICKS_PAR_MINUTE = 1200;
    /** Une zone sans espèce possible est revue de temps en temps : les réglages ont pu changer. */
    private static final int REVOIR = 5 * TICKS_PAR_MINUTE;
    private static final int ZONES_MAX = 20_000;

    /** Une espèce dans une zone. */
    static final class Suivi {
        private long pretA;
        private int repeuplement;
        /** Groupes que la zone doit avoir, d'après le tirage de cette échéance ; -1 : à tirer. */
        private int voulus = -1;
        /** Ticks passés à réessayer ce tirage sans succès. */
        private int attendu;
        /** Groupe → animaux encore en vie. */
        private final Map<Integer, Integer> groupes = new HashMap<>(4);

        long pretA() { return pretA; }

        private void oublierLeTirage() {
            voulus = -1;
            attendu = 0;
        }
    }

    private static final class Zone {
        private long prochain;
        private final Map<String, Suivi> especes = new HashMap<>(4);

        boolean vide() {
            for (Suivi s : especes.values()) if (!s.groupes.isEmpty()) return false;
            return true;
        }
    }

    private final DoubleSupplier hasard;
    private final Map<Case, Zone> zones = new HashMap<>();
    private final Map<String, Long> mondes = new HashMap<>();
    private final Map<String, Long> ajouts = new HashMap<>();
    private long depart;
    private long allegeA = Long.MIN_VALUE / 2;

    /** @param hasard nombre au hasard entre 0 (compris) et 1 */
    public MemoireZones(DoubleSupplier hasard, long maintenant) {
        this.hasard = hasard;
        this.depart = maintenant;
    }

    /** Fin d'une pause : chaque zone tire une nouvelle échéance. */
    public void relancer(long maintenant) {
        depart = maintenant;
        for (Zone z : zones.values()) {
            z.prochain = 0;
            for (Suivi s : z.especes.values()) {
                s.oublierLeTirage();
                s.pretA = maintenant + tirer(s.repeuplement);
            }
        }
    }

    /** Un monde vient d'être autorisé : ses zones comptent leur délai à partir de maintenant. */
    public void mondeAjoute(String monde, long maintenant) {
        mondes.put(monde, maintenant);
        zones.entrySet().removeIf(e -> e.getKey().monde().equals(monde) && e.getValue().vide());
    }

    /** Une espèce vient d'être ajoutée à un groupe de biomes. */
    public void especeAjoutee(String espece, long maintenant) {
        ajouts.put(espece, maintenant);
    }

    public void mondeParti(String monde) {
        zones.keySet().removeIf(c -> c.monde().equals(monde));
    }

    /** La zone a-t-elle quelque chose à faire ? Une zone jamais vue : oui. */
    public boolean aVoir(Case zone, long maintenant) {
        Zone z = zones.get(zone);
        return z == null || z.prochain <= maintenant;
    }

    /** L'échéance de cette espèce ici, créée au besoin. */
    Suivi suivi(Case zone, Apparition a, long maintenant) {
        if (zones.size() >= ZONES_MAX && !zones.containsKey(zone)) alleger(maintenant);
        Zone z = zones.computeIfAbsent(zone, k -> new Zone());
        int delai = a.repeuplementMin() * TICKS_PAR_MINUTE;
        Suivi s = z.especes.get(a.espece());
        if (s == null) {
            s = new Suivi();
            long base = Math.max(depart, Math.max(mondes.getOrDefault(zone.monde(), Long.MIN_VALUE),
                    ajouts.getOrDefault(a.espece(), Long.MIN_VALUE)));
            s.pretA = base + tirer(delai);
            z.especes.put(a.espece(), s);
        }
        s.repeuplement = delai;
        return s;
    }

    /** Combien de groupes poser maintenant. Ceux qui sont déjà là sont déduits. */
    int aPoser(Suivi s, double quantite) { return Math.max(0, voulus(s, quantite) - s.groupes.size()); }

    /** Combien de groupes doivent s'en aller. */
    int enTrop(Suivi s, double quantite) { return Math.max(0, s.groupes.size() - voulus(s, quantite)); }

    /**
     * 2,3 : deux groupes, et trois chances sur dix d'un troisième. Un tirage qui n'a pas pu être suivi n'est pas refait à
     * chaque essai : « rare » finirait toujours par arriver.
     */
    private int voulus(Suivi s, double quantite) {
        if (s.voulus < 0) {
            s.voulus = (int) quantite + (hasard.getAsDouble() < quantite - Math.floor(quantite) ? 1 : 0);
        }
        return s.voulus;
    }

    void pose(Suivi s, int groupe, int animaux) {
        s.groupes.put(groupe, animaux);
    }

    /** Fin du passage pour cette espèce : prochain rendez-vous au délai normal. */
    void servie(Suivi s, long maintenant) {
        s.oublierLeTirage();
        s.pretA = maintenant + s.repeuplement;
    }

    /**
     * Rien n'a pu être posé ni retiré : on réessaie bientôt, avec le même tirage. Au bout d'un délai de repeuplement
     * entier, c'est une nouvelle échéance : sinon, serveur plein, un réglage baissé ne s'appliquerait jamais.
     */
    void remise(Suivi s, long maintenant, int attente) {
        s.pretA = maintenant + attente;
        s.attendu += attente;
        if (s.attendu >= s.repeuplement) s.oublierLeTirage();
    }

    /** Range la prochaine visite de la zone : la plus proche échéance des espèces qui peuvent y vivre. */
    void ranger(Case zone, long prochain, long maintenant) {
        zones.computeIfAbsent(zone, k -> new Zone()).prochain = prochain == Long.MAX_VALUE ? maintenant + REVOIR : prochain;
    }

    /** Un animal de cette zone n'est plus là : chassé, retiré, ou trop loin. */
    public void partie(Case zone, String espece, int groupe, long maintenant) {
        Zone z = zones.get(zone);
        Suivi s = z == null ? null : z.especes.get(espece);
        Integer n = s == null ? null : s.groupes.get(groupe);
        if (n == null) return;
        if (n > 1) {
            s.groupes.put(groupe, n - 1);
            return;
        }
        s.groupes.remove(groupe);
        s.oublierLeTirage();
        s.pretA = Math.max(s.pretA, maintenant + s.repeuplement);
    }

    private long tirer(int delai) { return (long) (hasard.getAsDouble() * delai); }

    /** Trop de zones en mémoire : oublie celles qui sont vides et déjà prêtes, leur mémoire ne sert plus à rien. */
    private void alleger(long maintenant) {
        if (maintenant - allegeA < TICKS_PAR_MINUTE) return;
        allegeA = maintenant;
        zones.values().removeIf(z -> z.prochain <= maintenant && z.vide());
    }

    int zones() { return zones.size(); }
}
