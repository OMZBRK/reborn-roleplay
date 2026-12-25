package fr.reborn.outil.combat;

import org.yaml.snakeyaml.Yaml;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * plugin.yml et config.yml de sortie. Le premier est écrit ici ; le second reprend les réglages du plugin fourni, avec
 * les valeurs et les explications Reborn de {@code reglages.txt}. Un réglage inconnu est gardé tel quel et signalé.
 */
final class DescripteursPlugin implements Etape {

    private record Reglage(String valeur, String pourquoi) { }

    @Override
    public String nom() { return "plugin.yml et config.yml"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws Exception {
        Map<String, Object> fiche = new Yaml().load(jar.texte("plugin.yml"));
        String version = Noms.versionPlugin(String.valueOf(fiche.get("version"))), api = String.valueOf(fiche.get("api-version"));
        String principal = String.valueOf(fiche.get("main"));
        jar.texte("plugin.yml", """
                name: %s
                version: '%s'
                main: %s
                api-version: '%s'
                author: %s
                description: "Combat de Reborn : styles d'armes, gardes, parades et techniques. Demande le mod client Reborn Combat."
                # Chakra, stats, KO et droit d'agir viennent de ShinobiCore : sans lui, pas de combat.
                depend: [ShinobiCore]

                commands:
                  combat:
                    description: "Combat : styles, arbre, réglages (staff)"
                    aliases: [murasama]
                    usage: "/combat <style|points|arbre|couleur|tomoe|cauchemar|pnj|cooldown|debug|reload|info>"
                    permission: %s.admin

                permissions:
                  %s.admin:
                    description: "Commande /combat et remise à zéro de l'arbre"
                    default: op
                """.formatted(Noms.PLUGIN, version, principal, api, Noms.AUTEUR, Noms.CLE, Noms.CLE));
        j.fait("plugin " + Noms.PLUGIN + " " + version + ", commande /combat (alias /murasama)");
        config(jar, j);
        new Yaml().load(jar.texte("plugin.yml"));
        new Yaml().load(jar.texte("config.yml"));
        j.fait("les deux fichiers YAML se relisent");
    }

    private void config(Jar jar, Journal j) throws Exception {
        Map<String, Object> plat = new LinkedHashMap<>();
        aplatir("", new Yaml().load(jar.texte("config.yml")), plat);
        Map<String, Reglage> connus = reglages();
        // Les réglages que le plugin lit mais ne donne pas dans sa config sont ajoutés s'ils nous importent.
        connus.forEach((k, r) -> {
            if (!plat.containsKey(k) && !r.valeur.equals("=") && !r.valeur.equals("retirer") && !r.valeur.equals("titre")) plat.put(k, r.valeur);
        });
        StringBuilder s = new StringBuilder("# Combat de Reborn (plugin " + Noms.PLUGIN + "). Fichier écrit par tools/combat-adapter.\n"
                + "# Après une modification : /combat reload. « tick » = un vingtième de seconde.\n");
        String[] parents = new String[0];
        int changes = 0;
        for (var e : plat.entrySet().stream().sorted((a, b) -> Integer.compare(rang(connus, a.getKey()), rang(connus, b.getKey()))).toList()) {
            String cle = e.getKey();
            Reglage r = connus.get(cle);
            if (r != null && r.valeur.equals("retirer")) {
                j.info("retiré : " + cle + " (" + r.pourquoi + ")");
                continue;
            }
            String[] p = cle.split("\\.");
            int commun = 0;
            while (commun < p.length - 1 && commun < parents.length && parents[commun].equals(p[commun])) commun++;
            for (int i = commun; i < p.length - 1; i++) {
                String section = String.join(".", List.of(p).subList(0, i + 1));
                Reglage titre = connus.get(section);
                if (i == 0) s.append('\n');
                if (titre != null) commenter(s, i, titre.pourquoi);
                s.append("  ".repeat(i)).append(p[i]).append(":\n");
            }
            if (p.length == 1) s.append('\n');
            parents = List.of(p).subList(0, p.length - 1).toArray(String[]::new);
            String valeur = r == null || r.valeur.equals("=") ? ecrire(e.getValue()) : r.valeur;
            if (r != null && !r.valeur.equals("=") && !valeur.equals(ecrire(e.getValue()))) changes++;
            commenter(s, p.length - 1, r == null ? "Réglage du moteur, pas encore décrit ici." : r.pourquoi);
            if (r == null) j.alerte("réglage inconnu de reglages.txt : " + cle);
            s.append("  ".repeat(p.length - 1)).append(p[p.length - 1]).append(": ").append(valeur).append('\n');
        }
        jar.texte("config.yml", s.toString());
        j.fait(plat.size() + " réglages, " + changes + " adaptés à Reborn");
    }

    private static int rang(Map<String, Reglage> connus, String cle) {
        int i = 0;
        for (String k : connus.keySet()) {
            if (k.equals(cle)) return i;
            i++;
        }
        return i;
    }

    private static void commenter(StringBuilder s, int retrait, String texte) {
        if (!texte.isEmpty()) s.append("  ".repeat(retrait)).append("# ").append(texte).append('\n');
    }

    private static String ecrire(Object v) { return v instanceof String t ? "\"" + t.replace("\"", "\\\"") + "\"" : String.valueOf(v); }

    @SuppressWarnings("unchecked")
    private static void aplatir(String prefixe, Object o, Map<String, Object> plat) {
        if (o instanceof Map<?, ?> m) ((Map<String, Object>) m).forEach((k, v) -> aplatir(prefixe.isEmpty() ? k : prefixe + "." + k, v, plat));
        else plat.put(prefixe, o);
    }

    /** {@code clé | valeur | explication} ; valeur « = » pour garder celle du plugin, « retirer », ou « titre ». */
    private static Map<String, Reglage> reglages() throws Exception {
        Map<String, Reglage> l = new LinkedHashMap<>();
        try (var r = new BufferedReader(new InputStreamReader(DescripteursPlugin.class.getResourceAsStream("/reglages.txt"), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (s.isBlank() || s.startsWith("#")) continue;
                String[] p = s.split("\\s*\\|\\s*", 3);
                if (p.length != 3) throw new IllegalStateException("reglages.txt : " + s);
                l.put(p[0].trim(), new Reglage(p[1].trim(), p[2].trim()));
            }
        }
        return l;
    }
}
