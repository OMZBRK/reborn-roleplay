package fr.reborn.hud.audit;

import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meteo.MeteoClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lecture des cases du banc de mesure et calculs, sans rien du jeu (testés à part, {@code PerfCalculTest}). */
final class PerfCalcul {

    /** Écart accepté entre la case « rien » du début et celle de la fin, en pour cent. */
    static final double ECART_MAX = 5.0;
    /** Force de la météo quand la case ne la dit pas. */
    private static final int METEO_DEFAUT = 75;

    private PerfCalcul() {}

    /**
     * Une case : ce qui est allumé pendant la mesure.
     *
     * @param nom       tel qu'écrit (« lumiere:tempete »)
     * @param niveau    lumière, de {@link LumiereLien#NORMALE} à {@link LumiereLien#CINEMA}
     * @param cochons   cochons immobiles posés devant la caméra
     * @param creatures créatures demandées à {@code fr.reborn.hud.creature.CreaturesDebug}
     * @param meteo     constante de {@link MeteoClient}
     */
    record Cas(String nom, int niveau, int cochons, int creatures, byte meteo, float intensite) {
        /** Reborn Light travaille pendant la mesure. */
        boolean lumiere() { return niveau != LumiereLien.NORMALE; }

        /** Rien du tout : la case qui sert de repère. */
        boolean repere() { return !lumiere() && cochons == 0 && creatures == 0 && meteo == MeteoClient.CLAIR; }

        /** Nom de fichier : lettres, chiffres et tirets. */
        String fichier() { return nom.replaceAll("[^a-z0-9]+", "-"); }
    }

    private static final Pattern MOT = Pattern.compile("([a-z]+)([0-9]*)");

    /**
     * Lit {@code REBORN_PERF_CASES} : cases séparées par des virgules, chacune {@code choses[:météo]}, les choses jointes
     * par « + » ({@code rien}, {@code lumiere} pour Améliorée, {@code complete}, {@code cinema}, {@code cochons30},
     * {@code creatures30}), la météo suivie de sa force en
     * pour cent si besoin ({@code tempete}, {@code pluie40}). Une case « rien » ouvre et ferme toujours la liste : c'est
     * elle qui dit si la machine a tenu le même rythme du début à la fin.
     *
     * @throws IllegalArgumentException mot inconnu
     */
    static List<Cas> lire(String spec) {
        List<Cas> cas = new ArrayList<>();
        for (String brut : spec.split(",")) {
            String nom = brut.trim().toLowerCase(Locale.ROOT);
            if (!nom.isEmpty()) cas.add(cas(nom));
        }
        Cas rien = cas("rien");
        if (cas.isEmpty() || !cas.getFirst().repere()) cas.addFirst(rien);
        if (cas.size() == 1 || !cas.getLast().repere()) cas.addLast(rien);
        return cas;
    }

    private static Cas cas(String nom) {
        String[] p = nom.split(":", 2);
        int niveau = LumiereLien.NORMALE;
        int cochons = 0, creatures = 0;
        for (String chose : p[0].split("\\+")) {
            Matcher m = MOT.matcher(chose.trim());
            if (!m.matches()) throw new IllegalArgumentException("case illisible : " + nom);
            int n = m.group(2).isEmpty() ? 30 : Integer.parseInt(m.group(2));
            switch (m.group(1)) {
                case "rien" -> { }
                case "lumiere" -> niveau = LumiereLien.AMELIOREE;
                case "complete" -> niveau = LumiereLien.COMPLETE;
                case "cinema" -> niveau = LumiereLien.CINEMA;
                case "cochons" -> cochons = n;
                case "creatures" -> creatures = n;
                default -> throw new IllegalArgumentException("chose inconnue « " + chose + " » dans la case " + nom);
            }
        }
        byte meteo = MeteoClient.CLAIR;
        float force = 0f;
        if (p.length == 2) {
            Matcher m = MOT.matcher(p[1].trim());
            if (!m.matches()) throw new IllegalArgumentException("météo illisible : " + nom);
            meteo = switch (m.group(1)) {
                case "clair" -> MeteoClient.CLAIR;
                case "pluie" -> MeteoClient.PLUIE;
                case "sable" -> MeteoClient.SABLE;
                case "brume" -> MeteoClient.BRUME;
                case "blizzard" -> MeteoClient.BLIZZARD;
                case "tempete" -> MeteoClient.TEMPETE;
                default -> throw new IllegalArgumentException("météo inconnue « " + p[1] + " » dans la case " + nom);
            };
            int pc = m.group(2).isEmpty() ? METEO_DEFAUT : Math.min(100, Integer.parseInt(m.group(2)));
            force = meteo == MeteoClient.CLAIR ? 0f : pc / 100f;
        }
        return new Cas(nom, niveau, cochons, creatures, meteo, force);
    }

    /** Fondu de sortie de la météo d'avant puis d'entrée de la nouvelle, 3 s chacun au plus ({@code MeteoClient}). */
    static final int FONDUS = 120;

    /**
     * Ticks à attendre avant de mesurer {@code c} après {@code avant} (null : rien d'autre n'a été joué) : les fondus, puis
     * la vie entière des plus longues volutes. Mesurée plus tôt, une brume n'est pas encore pleine, et la case d'après paie
     * encore celles d'avant.
     */
    static int chauffe(Cas avant, Cas c) { return FONDUS + Math.max(avant == null ? 0 : vie(avant.meteo()), vie(c.meteo())); }

    /** Vie la plus longue d'une particule de cette météo, en ticks, arrondie au-dessus ({@code MeteoClient}, {@code setLifetime}). */
    private static int vie(byte meteo) {
        return switch (meteo) {
            case MeteoClient.BRUME, MeteoClient.BLIZZARD -> 320;
            case MeteoClient.SABLE, MeteoClient.TEMPETE -> 150;
            case MeteoClient.PLUIE -> 60;
            default -> 0;
        };
    }

    /**
     * @param images    nombre d'images
     * @param moyenneMs durée moyenne d'une image
     * @param lentesMs  durée moyenne des 1 % d'images les plus lentes (« 1 % bas » une fois en images par seconde)
     * @param pireMs    l'image la plus longue
     */
    record Bilan(int images, double moyenneMs, double lentesMs, double pireMs) {
        static final Bilan VIDE = new Bilan(0, 0, 0, 0);
        double moyenneIps() { return ips(moyenneMs); }
        double lentesIps() { return ips(lentesMs); }
    }

    static double ips(double ms) { return ms > 0 ? 1000.0 / ms : 0; }

    /** Bilan des {@code n} premières durées (nanosecondes) ; le tableau n'est pas modifié. */
    static Bilan bilan(long[] durees, int n) {
        if (n <= 0) return Bilan.VIDE;
        long[] tri = Arrays.copyOf(durees, n);
        Arrays.sort(tri);
        long total = 0, lent = 0;
        for (long d : tri) total += d;
        int k = Math.max(1, n / 100);
        for (int i = n - k; i < n; i++) lent += tri[i];
        return new Bilan(n, total / 1e6 / n, lent / 1e6 / k, tri[n - 1] / 1e6);
    }

    /** Écart entre deux durées, en pour cent de la plus courte. */
    static double ecart(double a, double b) {
        double min = Math.min(a, b);
        return min <= 0 ? 100.0 : Math.abs(a - b) / min * 100.0;
    }
}
