package fr.reborn.outil.combat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.charset.StandardCharsets;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Les styles que l'outil connaît, dans l'ordre de leurs numéros (Katana = 1). Lesquels sont ouverts sans contenu tiers se
 * règle dans {@code styles.txt}. Un style livré sans ligne ici est signalé et reste fermé : personne n'a encore regardé
 * d'où viennent ses animations et ses sons.
 */
enum Style implements Opcodes {

    KATANA(true, null), GRIFFES(true, null), POINGS(false, null), JAMBES(false, null), TANTO(true, null), CHAINES(true, null),
    SHIKOTSUMYAKU(false, "anims/os_.*|sounds/os/.*|(items|models/item)/os\\.json|textures/item/os\\.png"),
    /** Son sabre et son fourreau sont ceux de Nightfall, fabriqués au premier lancement. */
    KENJUTSU(true, "anims/poing_ken_(?!h).*|sounds/ken/.*|(items|models/item)/kenjutsu.*|textures/gui/technique/ken_(?!h).*"),
    /** L'épée à deux mains, nommée « Kenjutsu lourd ». Sa lame est au développeur ; ses mouvements partagent les sons du Kenjutsu. */
    KENJUTSU_LOURD(true, "anims/poing_ken_h.*|(items|models/item|textures/item)/brise_ecume.*|textures/gui/technique/ken_h.*"),
    /** Les clips « jk_u_ » sont ceux des techniques Uchiha, ouvertes dans tous les styles : ils ne partent pas avec lui. */
    JUKEN(false, "anims/jk_(?!u_).*|sounds/juken/.*|textures/item/(oeil_)?juken\\.png|textures/entity/oeil_juken/.*|textures/gui/byakugan/.*"
            + "|textures/gui/technique/juken_.*");

    /** Écrit à la racine des jars de sortie, relu par {@code Disponibles} (mod) et {@code Tiers} (plugin). */
    static final String FICHIER = "reborn-combat-styles.txt";
    private static final String LIGNE = "sans-tiers";

    /** Repose sur Epic Fight ou Nightfall : ne peut pas s'ouvrir sans leurs archives. */
    final boolean tiers;
    /** Ses fichiers, sous le dossier assets du mod : retirés du jar sans tiers s'il est fermé. Null : rien qui parte seul. */
    final Pattern fichiers;

    Style(boolean tiers, String fichiers) {
        this.tiers = tiers;
        this.fichiers = fichiers == null ? null : Pattern.compile(fichiers);
    }

    int numero() { return ordinal() + 1; }

    static SortedSet<Integer> tous(Jar jar, Journal j) {
        SortedSet<Integer> l = new TreeSet<>();
        for (int s = 1; s < nombre(jar, j); s++) l.add(s);
        return l;
    }

    static SortedSet<Integer> ouverts(Jar jar, Journal j) throws java.io.IOException {
        try (var in = Style.class.getResourceAsStream("/styles.txt")) {
            return ouverts(new String(in.readAllBytes(), StandardCharsets.UTF_8), jar, j);
        }
    }

    /** Les styles de la ligne {@code sans-tiers} présents dans ce jar. Tout style inconnu de l'outil est signalé. */
    static SortedSet<Integer> ouverts(String reglage, Jar jar, Journal j) {
        SortedSet<Integer> l = new TreeSet<>();
        int nb = nombre(jar, j);
        String ligne = reglage.lines().filter(x -> x.startsWith(LIGNE)).findFirst().orElse(null);
        if (ligne == null || !ligne.contains("=")) {
            j.erreur("styles.txt : ligne « " + LIGNE + " = … » absente");
            return l;
        }
        for (String nom : ligne.substring(ligne.indexOf('=') + 1).trim().split("\\s+")) {
            if (nom.isEmpty()) continue;
            Style s = null;
            for (Style x : values()) if (x.name().equalsIgnoreCase(nom)) s = x;
            if (s == null) j.erreur("styles.txt : style « " + nom + " » inconnu");
            else if (s.tiers) j.erreur("styles.txt : « " + nom + " » repose sur les archives tierces, il ne peut pas s'ouvrir sans elles");
            else if (s.numero() < nb) l.add(s.numero());
        }
        for (int s = values().length + 1; s < nb; s++) {
            j.alerte("style n° " + s + " « " + nom(jar, s) + " » inconnu de l'outil : fermé tant que l'origine de ses animations et de "
                    + "ses sons n'est pas vérifiée (puis Style.java et styles.txt)");
        }
        return l;
    }

    static String lister(SortedSet<Integer> styles) {
        return styles.stream().map(s -> s <= values().length ? values()[s - 1].name().toLowerCase(java.util.Locale.ROOT) : "n° " + s)
                .collect(Collectors.joining(", "));
    }

    static void ecrire(Jar jar, SortedSet<Integer> styles) {
        jar.texte(FICHIER, styles.stream().map(String::valueOf).collect(Collectors.joining(" ")) + "\n");
    }

    /** Constante NB du mod (Styles) ou du plugin (Weapon) : le nombre de styles, « hors combat » compris. */
    static int nombre(Jar jar, Journal j) {
        ClassNode c = classe(jar);
        if (c != null) for (FieldNode f : c.fields) if (f.name.equals("NB") && f.value instanceof Integer n) return n;
        j.erreur("nombre de styles introuvable (constante NB)");
        return 0;
    }

    private static ClassNode classe(Jar jar) {
        ClassNode c = jar.classe(Noms.C + "Styles");
        return c != null ? c : jar.classe(Noms.P + "Weapon");
    }

    /** Nom écrit par le développeur : {@code NOMS[s] = "…"} dans l'initialisation de la classe. */
    private static String nom(Jar jar, int s) {
        ClassNode c = classe(jar);
        MethodNode m = Code.methode(c, "<clinit>");
        for (AbstractInsnNode i : Code.chercher(m, x -> Code.champ(x, PUTSTATIC, c.name, "NOMS"))) {
            AbstractInsnNode range = Code.precedente(i), nom = Code.precedente(range), rang = Code.precedente(nom);
            if (range.getOpcode() == AASTORE && nom instanceof LdcInsnNode l && rang instanceof IntInsnNode n && n.operand == s) return String.valueOf(l.cst);
        }
        return "?";
    }
}
