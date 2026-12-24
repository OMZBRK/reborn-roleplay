package fr.reborn.outil.combat;

import com.google.gson.JsonParser;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.ClassNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Verrou de l'option {@code --sans-tiers} : le jar n'est pas écrit s'il y reste une archive, un fichier d'Epic Fight ou de
 * Nightfall, une adresse de téléchargement, ou une référence vers une classe ou une animation partie.
 */
final class ControleTiers implements Etape {

    /** « efn: » et « epicfight: » : identifiants de ressource. Les noms de coups et de classes, eux, sont au développeur. */
    private static final List<String> INTERDITS = List.of("nightfall", "epicfight:", "epicfight/", "epic-fight", "efn:", "assets/efn",
            "forgecdn", "modrinth", "curseforge", ".dawn");

    private final Map<String, String> empreintes;

    /** @param empreintes empreinte → nom de chaque fichier des archives, voir {@link SansTiers#empreintes} */
    ControleTiers(Map<String, String> empreintes) { this.empreintes = empreintes; }

    @Override
    public String nom() { return "Contrôle du contenu tiers"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        int avant = j.erreurs.size();
        if (empreintes.isEmpty()) j.erreur("aucune empreinte à comparer");
        jar.entrees.forEach((n, b) -> {
            String tiers = empreintes.get(empreinte(b));
            if (tiers != null) j.erreur("fichier tiers : " + n + " = " + tiers);
            if (n.endsWith(".jar") || b.length > 1 && b[0] == 'P' && b[1] == 'K') j.erreur("archive embarquée : " + n);
            String contenu = new String(b, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            for (String x : INTERDITS) if (contenu.contains(x) || n.toLowerCase(Locale.ROOT).contains(x)) j.erreur("« " + x + " » dans " + n);
        });
        classes(jar, j);
        animations(jar, j);
        if (j.erreurs.size() == avant) {
            j.fait(jar.entrees.size() + " fichiers comparés à " + empreintes.size() + " empreintes tierces : aucun en commun");
        }
    }

    /** Toute classe du mod citée, où que ce soit (type, signature, annotation), doit être dans le jar. */
    private void classes(Jar jar, Journal j) {
        Set<String> absentes = new TreeSet<>();
        for (String n : jar.classes()) {
            new ClassReader(jar.entrees.get(n + ".class")).accept(new ClassRemapper(new ClassNode(), new Remapper(org.objectweb.asm.Opcodes.ASM9) {
                @Override
                public String map(String nom) {
                    if (nom.startsWith(Noms.P) && !jar.a(nom + ".class")) absentes.add(nom + " (depuis " + n + ")");
                    return nom;
                }
            }), 0);
        }
        absentes.forEach(a -> j.erreur("classe absente : " + a));
        var mixins = JsonParser.parseString(jar.texte(Noms.ESPACE + ".mixins.json")).getAsJsonObject();
        for (var m : mixins.getAsJsonArray("client")) {
            String c = mixins.get("package").getAsString().replace('.', '/') + "/" + m.getAsString() + ".class";
            if (!jar.a(c)) j.erreur("mixin absent : " + c);
        }
    }

    private void animations(Jar jar, Journal j) {
        String liste = jar.texte(SansTiers.ANIMS + "liste.txt");
        for (String l : (liste == null ? "" : liste).split("\n")) {
            String[] p = l.split(" ");
            if (p.length != 2 || !jar.a(SansTiers.ANIMS + p[1])) j.erreur("animation absente : " + l);
        }
    }

    static String empreinte(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
