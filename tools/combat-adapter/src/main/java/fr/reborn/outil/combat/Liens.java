package fr.reborn.outil.combat;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Chaque champ et chaque méthode appelés existent-ils, dans le jar et dans le « monde » donné (Purpur API, ShinobiCore,
 * client Minecraft) ? C'est ce qui garantit que les patrons de signature du pont disent vrai. Une classe absente du jar
 * et du monde n'est pas jugée, sauf si elle porte notre paquet.
 */
final class Liens {

    /** @param prive membres privés : interdits depuis une autre classe */
    private record Classe(String parent, List<String> interfaces, Map<String, Integer> membres) { }

    private final Map<String, Classe> classes = new HashMap<>();

    static void verifier(Jar jar, List<Jar> monde, Journal j) {
        Liens l = new Liens();
        monde.forEach(l::lire);
        l.lire(jar);
        Map<String, Set<String>> casses = new TreeMap<>();
        int n = 0;
        for (String nom : jar.classes()) {
            ClassNode c = jar.classe(nom);
            for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
                List<String[]> refs = new ArrayList<>();
                switch (i) {
                    case MethodInsnNode a -> refs.add(new String[] {a.owner, a.name + a.desc, a.getOpcode() == Opcodes.INVOKESTATIC ? "s" : "i"});
                    case FieldInsnNode a -> refs.add(new String[] {a.owner, a.name + ":" + a.desc,
                            a.getOpcode() == Opcodes.GETSTATIC || a.getOpcode() == Opcodes.PUTSTATIC ? "s" : "i"});
                    case InvokeDynamicInsnNode a -> {
                        for (Object o : a.bsmArgs) if (o instanceof Handle h && h.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
                            refs.add(new String[] {h.getOwner(), h.getName() + h.getDesc(), h.getTag() == Opcodes.H_INVOKESTATIC ? "s" : "i"});
                        }
                    }
                    default -> { }
                }
                for (String[] r : refs) {
                    n++;
                    String pb = l.probleme(nom, r[0], r[1], r[2].equals("s"));
                    if (pb != null) casses.computeIfAbsent(r[0] + "." + r[1] + " : " + pb, k -> new TreeSet<>()).add(nom + "." + m.name);
                }
            }
        }
        if (casses.isEmpty()) j.info(n + " références vérifiées contre " + monde.size() + " jar(s), aucune cassée");
        else casses.forEach((k, v) -> j.erreur("référence cassée " + k + " (depuis " + v + ")"));
    }

    private void lire(Jar jar) {
        for (var e : jar.entrees.entrySet()) if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) lire(e.getValue());
    }

    private Classe lire(byte[] b) {
        ClassNode c = new ClassNode();
        new ClassReader(b).accept(c, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
        Map<String, Integer> m = new HashMap<>();
        c.methods.forEach(x -> m.put(x.name + x.desc, x.access));
        c.fields.forEach(x -> m.put(x.name + ":" + x.desc, x.access));
        Classe r = new Classe(c.superName, c.interfaces, m);
        classes.put(c.name, r);
        return r;
    }

    private Classe classe(String nom) {
        Classe c = classes.get(nom);
        if (c == null && nom.startsWith("java")) {
            try (var in = ClassLoader.getSystemResourceAsStream(nom + ".class")) {
                if (in != null) return lire(in.readAllBytes());
            } catch (java.io.IOException e) {
                return null;
            }
        }
        return c;
    }

    private String probleme(String depuis, String proprietaire, String membre, boolean statique) {
        if (proprietaire.startsWith("[")) return null;
        Classe c = classe(proprietaire);
        if (c == null) return proprietaire.startsWith(Noms.P) ? "classe absente" : null;
        if (proprietaire.equals("java/lang/invoke/MethodHandle") || proprietaire.equals("java/lang/invoke/VarHandle")) return null;
        boolean[] inconnu = {false};
        Object[] t = trouver(proprietaire, membre, inconnu);
        if (t == null) return inconnu[0] ? null : "absent";
        int acces = (Integer) t[1];
        if ((acces & Opcodes.ACC_STATIC) != 0 != statique) return "statique d'un côté, pas de l'autre";
        if ((acces & Opcodes.ACC_PRIVATE) != 0 && !racine((String) t[0]).equals(racine(depuis))) return "privé";
        return null;
    }

    private static String racine(String classe) {
        int i = classe.indexOf('$');
        return i < 0 ? classe : classe.substring(0, i);
    }

    private Object[] trouver(String nom, String membre, boolean[] inconnu) {
        Classe c = classe(nom);
        if (c == null) {
            inconnu[0] = true;
            return null;
        }
        Integer a = c.membres.get(membre);
        if (a != null) return new Object[] {nom, a};
        List<String> au = new ArrayList<>(c.interfaces);
        if (c.parent != null) au.add(c.parent);
        for (String p : au) {
            Object[] r = trouver(p, membre, inconnu);
            if (r != null) return r;
        }
        return null;
    }
}
