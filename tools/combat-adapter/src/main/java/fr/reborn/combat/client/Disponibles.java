package fr.reborn.combat.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les styles que la roue et l'arbre proposent, quel que soit leur nombre. Greffé dans le mod client par
 * {@code RoueDesStyles}, qui écrit aussi la liste des styles livrés avec ce jar.
 */
public final class Disponibles {

    /** Numéros des styles dont ce jar a les fichiers, séparés par des espaces. */
    static final String FICHIER = "/reborn-combat-styles.txt";
    /** Message du serveur Reborn : nombre, puis numéros des styles fermés à ce joueur (clan, contenu tiers). */
    static final int FERMES = 60;
    /** Au-delà de tout numéro de style : fin des boucles du mod. */
    private static final int FIN = 127;
    private static final double CENTRE = 22, TOUR = 2 * Math.PI;

    /** La touche de combat citée dans une phrase, avec la lettre d'usine. */
    private static final Pattern TOUCHE = Pattern.compile("\\((touche )?[CL]\\)");

    private static int[] livres = lire(), ouverts = livres;

    private Disponibles() { }

    private static int[] lire() {
        try (InputStream in = Disponibles.class.getResourceAsStream(FICHIER)) {
            return in == null ? new int[0] : numeros(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new int[0];
        }
    }

    private static int[] numeros(String s) {
        return Arrays.stream(s.trim().split("\\s+")).filter(n -> !n.isEmpty()).mapToInt(Integer::parseInt).sorted().toArray();
    }

    static void livrer(String s) { livres = ouverts = numeros(s); }

    public static boolean citeTouche(String phrase) { return TOUCHE.matcher(phrase).find(); }

    /** La phrase avec la touche réglée par le joueur ; sans lettre si elle n'est pas liée ({@code nom} vide). */
    public static String touche(String phrase, String nom) {
        Matcher m = TOUCHE.matcher(phrase);
        if (!m.find()) return phrase;
        String cle = nom.isBlank() ? "" : "(" + (m.group(1) == null ? "" : m.group(1)) + nom + ")";
        return (phrase.substring(0, m.start()) + cle + phrase.substring(m.end())).replace("  ", " ").trim();
    }

    /** Un effet lourd de plus à l'écran ; au-delà de {@code max}, le plus ancien s'arrête. */
    public static boolean ajouter(List<Object> effets, Object effet, int max) {
        while (effets.size() >= max) effets.removeFirst();
        return effets.add(effet);
    }

    /**
     * Les techniques de {@code recues} qui n'étaient pas dans {@code connues}, où elles entrent toutes avant que la première
     * ne se range dans une barre : une barre ne garde que ce qu'on possède, et perdait les autres arrivées en même temps.
     */
    public static Set<String> nouvelles(Set<String> recues, Set<String> connues) {
        Set<String> l = new TreeSet<>(recues);
        l.removeAll(connues);
        connues.addAll(l);
        return l;
    }

    /** Faux pour le message des styles fermés, qui s'arrête ici ; vrai pour ceux du moteur. */
    public static boolean message(byte[] m) {
        if (m.length < 2 || (m[0] & 255) != FERMES) return true;
        byte[] fermes = Arrays.copyOfRange(m, 2, Math.min(m.length, 2 + (m[1] & 255)));
        ouverts = Arrays.stream(livres).filter(s -> {
            for (byte f : fermes) if (f == s) return false;
            return true;
        }).toArray();
        return false;
    }

    /** Le style annoncé par le serveur, ou 0 (hors combat) si ce jar n'a pas ses fichiers. */
    public static int style(int style) { return Arrays.binarySearch(livres, style) >= 0 ? style : 0; }

    /** Dernier style choisi, repris par la touche de combat ; 0 s'il est fermé : la roue s'ouvre. */
    public static int dernier(int style) { return Arrays.binarySearch(ouverts, style) >= 0 ? style : 0; }

    /** {@code for (s = premier(); s < NB; s = suivant(s))} */
    public static int premier() { return suivant(0); }

    public static int suivant(int style) {
        for (int s : ouverts) if (s > style) return s;
        return FIN;
    }

    /** Deux styles se font face, à gauche et à droite ; sinon le premier est en haut. */
    private static double depart() { return ouverts.length == 2 ? -TOUR / 4 : 0; }

    /** Angle de la carte d'un style, en radians, depuis le haut et dans le sens horaire. */
    public static double angle(int style) {
        return depart() + TOUR * Math.max(0, Arrays.binarySearch(ouverts, style)) / Math.max(1, ouverts.length);
    }

    /** Style dont la part d'anneau passe par cet angle, en radians ; 0 si tout est fermé. */
    public static int secteur(double angle) {
        int n = ouverts.length;
        return n == 0 ? 0 : ouverts[Math.floorMod((int) Math.floor((angle - depart()) / TOUR * n + 0.5), n)];
    }

    /** Style visé par la souris, écart au centre de la roue ; 0 au centre : hors combat. */
    public static int cible(double dx, double dy) {
        return dx * dx + dy * dy < CENTRE * CENTRE ? 0 : secteur(Math.atan2(dx, -dy));
    }
}
