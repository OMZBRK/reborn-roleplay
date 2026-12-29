package fr.reborn.outil.combat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Textes affichés en français correct. {@code accents.txt} corrige des mots, {@code phrases.txt} des tournures (touches
 * citées, participes) ; les identifiants, arguments de commande et données ne sont pas touchés.
 */
final class TextesFr implements Etape {

    private static final Map<String, String> MOTS = new HashMap<>();
    /** Textes entiers nommés un par un : rien ne les distingue d'un identifiant ou du nom d'autre chose. */
    private static final Map<String, String> SEULS = Map.of("debloquee", "débloquée", "HF-Murasama", "Katana",
            " (DESACTIVE)", " (DÉSACTIVÉ)", "Murasama", "Éclats");
    private static final List<String[]> PHRASES = new ArrayList<>();
    /**
     * Un code couleur, ou un mot qui n'est ni un argument de commande ({@code <a|b>}, {@code [x|y]}) ni un morceau d'identifiant :
     * la greffe des clans range des techniques dans une seule chaîne ({@code " ken_ciel tai_meteore "}), qui a l'air d'une phrase.
     */
    private static final Pattern MOT = Pattern.compile("(?<=§.)\\p{L}+(?![_\\p{L}])|§.|(?<![|<\\[/{\"_\\p{L}])\\p{L}+(?![|>\\]}\"_\\p{L}])");
    /** {@code uniform sampler2D Ecran;} ou {@code uniform Arret { … }}. */
    private static final Pattern VARIABLE = Pattern.compile("\\buniform\\s+(?:\\w+\\s+)?(\\w+)");
    /** « a » préposition ; pas le verbe (« il y a », « on a »). */
    private static final Pattern A_SEUL = Pattern.compile("(?<=^|[ (])(?<!\\b(?:y|il|elle|on|qui|en|tout|joueur) )a(?= )");

    static {
        for (String l : lignes("accents.txt")) {
            for (String m : l.trim().split("\\s+")) MOTS.put(sansAccent(m), m);
        }
        for (String l : lignes("phrases.txt")) {
            String[] p = l.split(" => ", -1);
            if (p.length != 2) throw new IllegalStateException("phrases.txt : " + l);
            for (int i = 0; i < 2; i++) p[i] = p[i].replace("{}", "\u0001");   // valeur insérée dans un texte concaténé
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
        if (s.startsWith("{\"") || s.contains("://") || s.startsWith("RebornCombat-")) return false;   // ce dernier : un fil d'exécution
        return s.indexOf('§') >= 0 || s.strip().indexOf(' ') > 0 || s.matches("\\p{Lu}[\\p{L}-]+") || s.contains("touche ");
    }

    static String corriger(String s) {
        if (SEULS.containsKey(s)) return SEULS.get(s);
        if (s.startsWith("{\"pack\"")) return s.replace("HF-Murasama (genere depuis EpicFight Nightfall)", "Reborn Combat (modèles)");
        if (!humain(s)) return s;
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
        Set<String> variables = variables(jar);
        for (String nom : jar.classes()) {
            ClassWriter w = new ClassWriter(0);
            int avant = n[0];
            new ClassReader(jar.entrees.get(nom + ".class")).accept(new Chaines(w, (classe, methode, s) -> {
                if (variables.contains(s)) return s;
                // Le même nom coiffe l'écran des réglages (mod) et la fiche du sabre (plugin).
                String r = classe.equals(Noms.P + "Weapon") && s.equals("HF-MURASAMA") ? "KATANA" : kanji(corriger(s));
                if (!r.equals(s)) n[0]++;
                return r;
            }), 0);
            if (n[0] != avant) jar.entrees.put(nom + ".class", w.toByteArray());
        }
        j.fait(n[0] + " textes corrigés");
        String sons = "assets/" + Noms.ESPACE + "/sounds.json";
        if (jar.a(sons)) {
            int avant = n[0];
            jar.texte(sons, sousTitres(jar.texte(sons), n));
            j.fait(n[0] - avant + " sous-titres de sons corrigés");
        }
    }

    /**
     * Variables des shaders du jar. Le code les pose par leur nom : « Écran » pour {@code Ecran}, et le jeu refuse le shader,
     * qui est obligatoire, donc s'arrête au chargement.
     */
    static Set<String> variables(Jar jar) {
        Set<String> r = new TreeSet<>();
        for (String f : jar.entrees.keySet()) {
            if (f.contains("/shaders/")) VARIABLE.matcher(jar.texte(f)).results().forEach(m -> r.add(m.group(1)));
        }
        return r;
    }

    /** Les sous-titres de {@code sounds.json} sont écrits en clair, hors des fichiers de langue. */
    static String sousTitres(String json, int[] n) {
        Gson g = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        JsonObject o = g.fromJson(json, JsonObject.class);
        for (var e : o.entrySet()) {
            JsonObject son = e.getValue().getAsJsonObject();
            if (!son.has("subtitle")) continue;
            String avant = son.get("subtitle").getAsString(), apres = corriger(avant);
            if (!apres.equals(avant)) n[0]++;
            son.add("subtitle", new JsonPrimitive(apres));
        }
        return g.toJson(o);
    }

    /** Pas d'écriture japonaise à l'écran (règle du projet) : le nom du signe est déjà affiché dessous. */
    static String kanji(String s) {
        if (s.equals("チャクラ")) return "Chakra";
        return s.length() == 1 && Character.UnicodeScript.of(s.charAt(0)) == Character.UnicodeScript.HAN ? "●" : s;
    }
}
