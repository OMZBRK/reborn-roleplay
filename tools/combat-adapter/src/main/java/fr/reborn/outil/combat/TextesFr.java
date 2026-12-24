package fr.reborn.outil.combat;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Textes affichés en français correct. {@code accents.txt} corrige des mots, {@code phrases.txt} des tournures (touches
 * citées, participes) ; les identifiants, arguments de commande et données ne sont pas touchés.
 */
final class TextesFr implements Etape {

    private static final Map<String, String> MOTS = new HashMap<>();
    /** Mots affichés seuls et sans majuscule : rien ne les distingue d'un identifiant, ils sont donc nommés un par un. */
    private static final Map<String, String> SEULS = Map.of("debloquee", "débloquée");
    private static final List<String[]> PHRASES = new ArrayList<>();
    /** Un code couleur, ou un mot qui n'est pas un argument de commande ({@code <a|b>}, {@code [x|y]}). */
    private static final Pattern MOT = Pattern.compile("(?<=§.)\\p{L}+|§.|(?<![|<\\[/{\"\\p{L}])\\p{L}+(?![|>\\]}\"\\p{L}])");
    /** « a » préposition ; pas le verbe (« il y a », « on a »). */
    private static final Pattern A_SEUL = Pattern.compile("(?<=^|[ (])(?<!\\b(?:y|il|elle|on|qui|en|tout|joueur) )a(?= )");

    static {
        for (String l : lignes("accents.txt")) {
            for (String m : l.trim().split("\\s+")) MOTS.put(sansAccent(m), m);
        }
        for (String l : lignes("phrases.txt")) {
            String[] p = l.split(" => ", -1);
            if (p.length != 2) throw new IllegalStateException("phrases.txt : " + l);
            PHRASES.add(p);
        }
    }

    private static List<String> lignes(String nom) {
        try (var in = TextesFr.class.getResourceAsStream("/" + nom);
             var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return r.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String sansAccent(String s) {
        return java.text.Normalizer.normalize(s.replace("œ", "oe").replace("Œ", "Oe"), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    /** Texte lu par quelqu'un : une phrase, un code couleur, ou un mot isolé qui commence par une majuscule. */
    static boolean humain(String s) {
        if (s.startsWith("{\"") || s.contains("://")) return false;
        return s.indexOf('§') >= 0 || s.strip().indexOf(' ') > 0 || s.matches("\\p{Lu}[\\p{L}-]+") || s.contains("touche ");
    }

    static String corriger(String s) {
        if (!humain(s)) return SEULS.getOrDefault(s, s);
        for (String[] p : PHRASES) s = s.replace(p[0], p[1]);
        s = MOT.matcher(s).replaceAll(m -> Matcher.quoteReplacement(mot(m.group())));
        return A_SEUL.matcher(s).replaceAll("à");
    }

    private static String mot(String m) {
        String r = MOTS.get(m.toLowerCase(Locale.ROOT));
        if (r == null || m.charAt(0) == '§') return m;
        if (m.length() > 1 && m.equals(m.toUpperCase(Locale.ROOT))) return r.toUpperCase(Locale.FRENCH);
        return Character.isUpperCase(m.charAt(0)) ? r.substring(0, 1).toUpperCase(Locale.FRENCH) + r.substring(1) : r;
    }

    @Override
    public String nom() { return "Textes en français"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        int[] n = {0};
        for (String nom : jar.classes()) {
            ClassWriter w = new ClassWriter(0);
            int avant = n[0];
            new ClassReader(jar.entrees.get(nom + ".class")).accept(new Chaines(w, (classe, methode, s) -> {
                String r = kanji(corriger(s));
                if (!r.equals(s)) n[0]++;
                return r;
            }), 0);
            if (n[0] != avant) jar.entrees.put(nom + ".class", w.toByteArray());
        }
        j.fait(n[0] + " textes corrigés");
    }

    /** Pas d'écriture japonaise à l'écran (règle du projet) : le nom du signe est déjà affiché dessous. */
    static String kanji(String s) {
        if (s.equals("チャクラ")) return "Chakra";
        return s.length() == 1 && Character.UnicodeScript.of(s.charAt(0)) == Character.UnicodeScript.HAN ? "●" : s;
    }
}
