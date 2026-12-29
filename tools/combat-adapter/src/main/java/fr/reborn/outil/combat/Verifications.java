package fr.reborn.outil.combat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.ClassReader;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Preuves sur le jar fini : plus d'ancien nom, ressources présentes, références entières. */
final class Verifications implements Etape {

    private static final String[] ANCIENS = {"shinoda", "test reborn", "testreborn"};
    /** « espace:chemin » écrit dans un JSON de modèle, d'objet ou de sons. */
    private static final Pattern RESSOURCE = Pattern.compile("\"" + Noms.ESPACE + ":([a-z0-9_./-]+)\"");
    /** Modèles que le mod fabrique au premier lancement (EfnAssets) à partir de l'archive de Nightfall : absents du jar, c'est normal. */
    private static final Pattern FABRIQUES = Pattern.compile("item/(blade|sheath|sheathed|icon|claw_\\d+|claw_icon|poings_icon)");
    private static final String ARCHIVE = "nightfall-data.jar";

    private final List<Jar> monde;

    Verifications(List<Jar> monde) { this.monde = monde; }

    @Override
    public String nom() { return "Vérifications"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws Exception {
        List<String> restes = new ArrayList<>();
        anciens("", jar, restes);
        if (restes.isEmpty()) j.info("aucun ancien nom, jars embarqués compris");
        else restes.forEach(r -> j.erreur("ancien nom : " + r));
        ressources(jar, j);
        shaders(jar, j);
        Liens.verifier(jar, monde, j);
    }

    private void anciens(String ou, Jar jar, List<String> restes) throws Exception {
        for (var e : jar.entrees.entrySet()) {
            String nom = e.getKey().toLowerCase(Locale.ROOT);
            String contenu = new String(e.getValue(), StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            for (String a : ANCIENS) if (nom.contains(a) || contenu.contains(a)) restes.add(ou + e.getKey() + " (" + a + ")");
            if (nom.endsWith(".jar")) anciens(ou + e.getKey() + "!", Jar.lire(new ByteArrayInputStream(e.getValue())), restes);
        }
    }

    /** Une variable de shader que le code ne nomme pas à l'identique : le jeu s'arrête au chargement des ressources. */
    private void shaders(Jar jar, Journal j) {
        Set<String> variables = TextesFr.variables(jar), textes = new HashSet<>();
        variables.removeIf(v -> v.matches("Sampler\\d"));   // celles-là sont posées par Minecraft
        if (variables.isEmpty()) return;
        for (String nom : jar.classes()) {
            new ClassReader(jar.entrees.get(nom + ".class")).accept(new Chaines(null, (c, m, s) -> { textes.add(s); return s; }), ClassReader.SKIP_DEBUG);
        }
        List<String> absentes = variables.stream().filter(v -> !textes.contains(v)).toList();
        if (absentes.isEmpty()) j.info("variables des shaders nommées à l'identique dans le code : " + String.join(", ", variables));
        else absentes.forEach(v -> j.erreur("variable de shader que le code ne nomme pas : " + v));
    }

    private void ressources(Jar jar, Journal j) {
        String racine = "assets/" + Noms.ESPACE + "/";
        if (jar.entrees.keySet().stream().noneMatch(n -> n.startsWith(racine))) return;
        Set<String> absentes = new TreeSet<>(), fabriques = new TreeSet<>();
        boolean archive = jar.entrees.keySet().stream().anyMatch(x -> x.endsWith("/" + ARCHIVE));
        int n = 0;
        String sons = jar.texte(racine + "sounds.json");
        if (sons != null) {
            JsonObject o = JsonParser.parseString(sons).getAsJsonObject();
            for (var e : o.entrySet()) for (var s : e.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
                String id = s.isJsonObject() ? s.getAsJsonObject().get("name").getAsString() : s.getAsString();
                if (!id.startsWith(Noms.ESPACE + ":")) continue;
                n++;
                String f = racine + "sounds/" + id.substring(Noms.ESPACE.length() + 1) + ".ogg";
                if (!jar.a(f)) absentes.add(f);
            }
        }
        for (String f : List.copyOf(jar.entrees.keySet())) {
            if (!f.startsWith(racine) || !f.endsWith(".json") || !(f.contains("/items/") || f.contains("/models/"))) continue;
            var m = RESSOURCE.matcher(jar.texte(f));
            while (m.find()) {
                n++;
                String id = m.group(1);
                if (jar.a(racine + "models/" + id + ".json") || jar.a(racine + "textures/" + id + ".png")) continue;
                if (archive && FABRIQUES.matcher(id).matches()) fabriques.add(id);
                else absentes.add(f + " → " + id);
            }
        }
        if (!fabriques.isEmpty()) j.info("modèles fabriqués au premier lancement : " + String.join(", ", fabriques));
        if (absentes.isEmpty()) j.info(n + " ressources citées, toutes présentes sous " + Noms.ESPACE);
        else absentes.forEach(a -> j.erreur("ressource absente : " + a));
    }
}
