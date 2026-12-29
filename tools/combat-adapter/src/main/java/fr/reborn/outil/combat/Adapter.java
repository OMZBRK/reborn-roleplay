package fr.reborn.outil.combat;

import com.google.gson.JsonParser;
import fr.reborn.outil.combat.fusion.GreffeClient;
import fr.reborn.outil.combat.fusion.GreffePlugin;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/** Point d'entrée : voir README.md. */
public final class Adapter {

    private static final String AIDE = """
            java -jar combat-adapter.jar --sortie <dossier> [--client <jar>] [--plugin <jar> --pont <CombatPont.jar>]
                 [--monde-client <jar;jar>] [--monde-plugin <jar;jar>] [--sans-tiers]
                 [--clans-client <ancien mod.jar>] [--clans-plugin <ancien plugin.jar>]
            """;
    /** Écrit un second mod client, sans les fichiers d'Epic Fight ni de Nightfall. */
    private static final String SANS_TIERS = "--sans-tiers";

    private Adapter() { }

    public static void main(String[] tous) throws Exception {
        Map<String, String> o = new HashMap<>();
        boolean sansTiers = List.of(tous).contains(SANS_TIERS);
        String[] args = Stream.of(tous).filter(a -> !a.equals(SANS_TIERS)).toArray(String[]::new);
        for (int i = 0; i + 1 < args.length; i += 2) o.put(args[i], args[i + 1]);
        if (args.length % 2 != 0 || !o.containsKey("--sortie") || !o.containsKey("--client") && !o.containsKey("--plugin")
                || o.containsKey("--plugin") && !o.containsKey("--pont") || sansTiers && !o.containsKey("--client")) {
            System.err.print(AIDE);
            System.exit(2);
        }
        Path sortie = Path.of(o.get("--sortie"));
        boolean ok = true;
        if (o.containsKey("--client")) {
            Path client = Path.of(o.get("--client"));
            List<Jar> monde = monde(o.get("--monde-client"));
            // Une option s'ajoute ici : une étape de plus, avant les vérifications.
            String clans = o.get("--clans-client");
            ok &= adapter(client, sortie, false, "", avec(clans, GreffeClient::new, List.of(
                    new Renommage(), new TextesFr(), new DescripteursClient(), new CorrectifsClient(), new RoueDesStyles(false))), monde);
            if (sansTiers) {
                SansTiers retrait = new SansTiers();
                ok &= adapter(client, sortie, false, SANS_TIERS.substring(1), avec(clans, GreffeClient::new, List.of(
                        new Renommage(), new TextesFr(), new DescripteursClient(), new CorrectifsClient(),
                        new RoueDesStyles(true), retrait, new ControleTiers(retrait.empreintes))), monde);
            }
        }
        if (o.containsKey("--plugin")) {
            Jar pont = Jar.lire(Path.of(o.get("--pont")));
            ok &= adapter(Path.of(o.get("--plugin")), sortie, true, "", avec(o.get("--clans-plugin"), GreffePlugin::new, List.of(
                    new Renommage(), new TextesFr(), new CorrectifsPlugin(), new TissagePont(pont), new RefusTiers(pont),
                    new DescripteursPlugin())),
                    monde(o.get("--monde-plugin")));
        }
        System.out.println(ok ? "\nTerminé." : "\nÉCHEC : jar(s) fautif(s) non écrit(s).");
        if (!ok) System.exit(1);
    }

    /** Le travail du second développeur se pose avant tout le reste : les étapes suivantes voient un seul moteur. */
    private static List<Etape> avec(String clans, Function<Jar, Etape> greffe, List<Etape> etapes) throws Exception {
        if (clans == null) return etapes;
        List<Etape> l = new ArrayList<>(etapes);
        l.addFirst(greffe.apply(Jar.lire(Path.of(clans))));
        return l;
    }

    private static List<Jar> monde(String liste) throws Exception {
        List<Jar> l = new ArrayList<>();
        if (liste != null) for (String p : liste.split(";")) if (!p.isBlank()) l.add(Jar.lire(Path.of(p)));
        return l;
    }

    private static boolean adapter(Path entree, Path sortie, boolean plugin, String suffixe, List<Etape> etapes, List<Jar> monde) throws Exception {
        Journal j = new Journal();
        System.out.println("\n######## " + (plugin ? "Plugin" : "Mod client" + suffixe.replace('-', ' ')) + " : " + entree.getFileName());
        Jar jar = Jar.lire(entree);
        if (jar.a(Noms.MARQUE)) {
            j.info("déjà adapté par cet outil : seulement vérifié");
            if (!suffixe.isEmpty()) j.erreur("option " + suffixe + " : partir du jar livré par le développeur");
        } else {
            for (Etape e : etapes) {
                j.titre(e.nom());
                e.appliquer(jar, j);
            }
            jar.texte(Noms.MARQUE, "Adapté par tools/combat-adapter :\n- " + String.join("\n- ", j.faits) + "\n");
        }
        Etape v = new Verifications(monde);
        j.titre(v.nom());
        v.appliquer(jar, j);
        if (!j.erreurs.isEmpty()) return false;
        Path fichier = sortie.resolve(Noms.fichier(plugin ? "reborn-combat-plugin" : Noms.ESPACE, version(jar, plugin), suffixe));
        jar.ecrire(fichier);
        System.out.println("\n-> " + fichier + (j.alertes.isEmpty() ? "" : "  (" + j.alertes.size() + " alerte(s) à lire)"));
        return true;
    }

    private static String version(Jar jar, boolean plugin) {
        if (plugin) return String.valueOf(new Yaml().<Map<String, Object>>load(jar.texte("plugin.yml")).get("version"));
        return JsonParser.parseString(jar.texte("fabric.mod.json")).getAsJsonObject().get("version").getAsString();
    }
}
