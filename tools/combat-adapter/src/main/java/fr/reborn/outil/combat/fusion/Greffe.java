package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Etape;
import fr.reborn.outil.combat.Jar;
import fr.reborn.outil.combat.Journal;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.AnalyzerAdapter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Deux développeurs travaillent sur le même moteur : celui du moteur, et celui des clans, dont la livraison est restée sur un
 * moteur plus ancien. Une greffe prend les classes et les ressources du second et les pose dans le jar du premier, puis
 * remet dans le moteur les appels que l'ancien leur faisait. Elle passe avant toutes les autres étapes, sur les noms d'origine :
 * la suite de la chaîne ne voit qu'un seul moteur.
 *
 * <p>La règle : le nouveau moteur garde tout ce qu'il a, la greffe ajoute. Une accroche introuvable est une erreur, jamais un oubli.
 */
abstract class Greffe implements Etape, Opcodes {

    /** Paquet d'origine des deux livraisons. */
    static final String P = "fr/shinoda/murasama/";

    /** La dernière livraison qui contient les clans. */
    final Jar clans;
    Jar jar;
    Journal j;
    /** Classes du moteur en cours de retouche, rangées une seule fois à la fin. */
    private final Map<String, ClassNode> ouvertes = new LinkedHashMap<>();

    Greffe(Jar clans) { this.clans = clans; }

    /** Classes de tête du second développeur, sans le paquet ; leurs classes internes suivent. */
    abstract List<String> racines();

    /** Les accroches et les ressources, une fois les classes copiées. */
    abstract void greffer();

    @Override
    public final void appliquer(Jar jar, Journal j) {
        this.jar = jar;
        this.j = j;
        ouvertes.clear();
        int avant = j.erreurs.size();
        copierClasses();
        if (j.erreurs.size() == avant) greffer();
        ouvertes.values().forEach(jar::ranger);
    }

    // ------------------------------------------------------------------ classes et ressources

    private void copierClasses() {
        int n = 0;
        for (String r : racines()) {
            String tete = P + r;
            if (!clans.a(tete + ".class")) {
                j.erreur(r + " : absente du jar des clans, ce n'est pas la bonne livraison");
                continue;
            }
            if (jar.a(tete + ".class")) {
                j.erreur(r + " : déjà dans la nouvelle livraison, son développeur l'a reprise ; retirer --clans-* ou cette classe de la greffe");
                continue;
            }
            for (String c : clans.classes()) if (c.equals(tete) || c.startsWith(tete + "$")) {
                jar.entrees.put(c + ".class", clans.entrees.get(c + ".class"));
                n++;
            }
        }
        j.fait(n + " classes du second développeur ajoutées : " + String.join(", ", racines()));
        TreeSet<String> reste = new TreeSet<>();
        for (String c : clans.classes()) if (!jar.a(c + ".class")) reste.add(c.substring(c.lastIndexOf('/') + 1));
        reste.removeIf(c -> c.contains("$") && jar.a(P + c.substring(0, c.indexOf('$')) + ".class"));   // interne d'une classe du moteur
        if (!reste.isEmpty()) j.alerte("classes du jar des clans que la nouvelle livraison n'a pas, non reprises : " + reste);
    }

    /** Ajoute ce qui manque, sans toucher à ce qui existe. Rend les ressources présentes des deux côtés mais différentes. */
    List<String> copierRessources(Predicate<String> lesquelles) {
        List<String> differentes = new ArrayList<>();
        int n = 0;
        for (var e : clans.entrees.entrySet()) {
            String nom = e.getKey();
            if (nom.endsWith(".class") || !lesquelles.test(nom)) continue;
            byte[] la = jar.entrees.get(nom);
            if (la == null) {
                jar.entrees.put(nom, e.getValue());
                n++;
            } else if (!Arrays.equals(la, e.getValue())) differentes.add(nom);
        }
        if (n > 0) j.fait(n + " ressources du second développeur ajoutées");
        return differentes;
    }

    /** Classe du moteur, à modifier sur place : elle est rangée à la fin. Images dépliées, voir {@link #image}. */
    ClassNode ouvrir(String nom) {
        return ouvertes.computeIfAbsent(P + nom, n -> {
            byte[] b = jar.entrees.get(n + ".class");
            if (b == null) {
                j.erreur(nom + " : classe absente de la livraison");
                return new ClassNode();
            }
            ClassNode c = new ClassNode();
            new ClassReader(b).accept(c, ClassReader.EXPAND_FRAMES);
            return c;
        });
    }

    /** Une classe du moteur dans son état du moment, à lire seulement. */
    ClassNode lue(String nom) {
        ClassNode c = ouvertes.get(P + nom);
        return c != null ? c : jar.classe(P + nom);
    }

    /** Une classe de l'ancien moteur, pour en reprendre un membre. */
    ClassNode ancienne(String nom) {
        ClassNode c = new ClassNode();
        new ClassReader(clans.entrees.get(P + nom + ".class")).accept(c, ClassReader.EXPAND_FRAMES);
        return c;
    }

    // ------------------------------------------------------------------ accroches

    /** La méthode visée ; absente, elle est signalée et une méthode vide tient sa place. */
    MethodNode methode(ClassNode c, String nom, String desc) {
        for (MethodNode m : c.methods) if (m.name.equals(nom) && m.desc.equals(desc)) return m;
        j.erreur(court(c) + "." + nom + desc + " : méthode introuvable, l'accroche n'a plus où se poser");
        return new MethodNode(ACC_STATIC, nom, desc, null, null);
    }

    /** Vrai si le compte y est ; sinon l'accroche est signalée et rien ne doit être posé. */
    boolean compte(String quoi, int trouve, int attendu) {
        if (trouve != attendu) j.erreur(quoi + " : " + trouve + " endroit(s) au lieu de " + attendu);
        return trouve == attendu;
    }

    /** Remplace ou entoure des appels : {@code par} rend l'instruction de remplacement, ou null pour ne rien changer. */
    static int remplacer(MethodNode m, Function<MethodInsnNode, AbstractInsnNode> par) {
        int n = 0;
        for (AbstractInsnNode i : m.instructions.toArray()) {
            if (!(i instanceof MethodInsnNode a)) continue;
            AbstractInsnNode r = par.apply(a);
            if (r == null) continue;
            m.instructions.set(a, r);
            n++;
        }
        return n;
    }

    /** En tête de méthode : {@code test} empile un booléen ; vrai, on joue {@code sortie} (qui doit finir par un retour). */
    static void tete(ClassNode c, MethodNode m, InsnList test, InsnList sortie) { tete(c, m, IFEQ, test, sortie); }

    /** En tête de méthode, avec le saut {@code siNon} qui évite {@code sortie} (IF_ICMPNE : {@code test} empile deux entiers). */
    static void tete(ClassNode c, MethodNode m, int siNon, InsnList test, InsnList sortie) {
        AbstractInsnNode premiere = m.instructions.getFirst();
        if (premiere == null) return;   // méthode absente, déjà signalée
        m.instructions.insertBefore(premiere, saut(c, m, premiere, siNon, test, sortie));
    }

    /** Juste avant {@code ou} : même chose. */
    static void avant(ClassNode c, MethodNode m, AbstractInsnNode ou, InsnList test, InsnList sortie) {
        m.instructions.insertBefore(ou, saut(c, m, ou, IFEQ, test, sortie));
    }

    private static InsnList saut(ClassNode c, MethodNode m, AbstractInsnNode ou, int siNon, InsnList test, InsnList sortie) {
        FrameNode image = image(c, m, ou);
        LabelNode suite = new LabelNode();
        InsnList l = new InsnList();
        l.add(test);
        l.add(new JumpInsnNode(siNon, suite));
        l.add(sortie);
        l.add(suite);
        // Deux images au même endroit sont interdites : celle qui y est déjà suffit.
        AbstractInsnNode i = ou;
        while (i != null && i.getOpcode() < 0 && !(i instanceof FrameNode)) i = i.getNext();
        if (!(i instanceof FrameNode)) l.add(image);
        return l;
    }

    /**
     * Variables et pile juste avant une instruction, telles que la machine virtuelle les attend à l'arrivée d'un saut. Suppose
     * une méthode lue par {@link #ouvrir} : toutes ses images sont dépliées, on ne mélange pas les deux écritures.
     */
    static FrameNode image(ClassNode c, MethodNode m, AbstractInsnNode ou) {
        AnalyzerAdapter a = new AnalyzerAdapter(ASM9, c.name, m.access, m.name, m.desc, null) { };
        for (AbstractInsnNode i = m.instructions.getFirst(); i != ou; i = i.getNext()) i.accept(a);
        if (a.locals == null) throw new IllegalStateException(c.name + "." + m.name + " : accroche posée dans du code mort");
        List<Object> v = compacte(a.locals), p = compacte(a.stack);
        while (!v.isEmpty() && v.getLast() == TOP) v.removeLast();
        return new FrameNode(F_NEW, v.size(), v.toArray(), p.size(), p.toArray());
    }

    /** L'analyse compte deux cases pour un long ou un double, une image une seule. */
    private static List<Object> compacte(List<Object> cases) {
        List<Object> l = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            Object o = cases.get(i);
            if (o instanceof Label) throw new IllegalStateException("accroche posée au milieu d'une construction");
            l.add(o);
            if (o == LONG || o == DOUBLE) i++;
        }
        return l;
    }

    static String court(ClassNode c) { return c.name == null ? "?" : c.name.substring(c.name.lastIndexOf('/') + 1); }
}
