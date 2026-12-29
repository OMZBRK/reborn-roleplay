package fr.reborn.outil.combat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Petites aides de lecture et d'écriture du bytecode. */
public final class Code implements Opcodes {

    private Code() { }

    public static MethodNode methode(ClassNode c, String nom) {
        if (c == null) return null;
        for (MethodNode m : c.methods) if (m.name.equals(nom)) return m;
        return null;
    }

    public static List<AbstractInsnNode> chercher(MethodNode m, Predicate<AbstractInsnNode> p) {
        List<AbstractInsnNode> l = new ArrayList<>();
        if (m != null) for (AbstractInsnNode i : m.instructions) if (p.test(i)) l.add(i);
        return l;
    }

    public static boolean appel(AbstractInsnNode i, String classe, String nom) {
        return i instanceof MethodInsnNode m && m.name.equals(nom) && (classe == null || m.owner.equals(classe));
    }

    public static boolean champ(AbstractInsnNode i, int op, String classe, String nom) {
        return i instanceof FieldInsnNode f && f.getOpcode() == op && f.name.equals(nom) && f.owner.equals(classe);
    }

    public static boolean chaine(AbstractInsnNode i, String s) { return i instanceof LdcInsnNode l && s.equals(l.cst); }

    /** Instruction suivante ou précédente qui fait quelque chose (étiquettes, lignes et images sautées). */
    public static AbstractInsnNode suivante(AbstractInsnNode i) {
        do i = i.getNext(); while (i != null && i.getOpcode() < 0);
        return i;
    }

    public static AbstractInsnNode precedente(AbstractInsnNode i) {
        do i = i.getPrevious(); while (i != null && i.getOpcode() < 0);
        return i;
    }

    public static InsnList suite(AbstractInsnNode... l) {
        InsnList r = new InsnList();
        for (AbstractInsnNode i : l) r.add(i);
        return r;
    }

    public static VarInsnNode objet(int local) { return new VarInsnNode(ALOAD, local); }

    public static VarInsnNode entier(int local) { return new VarInsnNode(ILOAD, local); }

    public static MethodInsnNode statique(String classe, String nom, String desc) {
        return new MethodInsnNode(INVOKESTATIC, classe, nom, desc, false);
    }

    /** Après un booléen empilé, en tête de méthode void : faux = on sort. L'image ajoutée est celle de l'entrée. */
    static void siFauxRetour(MethodNode m, InsnList test) {
        LabelNode suite = new LabelNode();
        test.add(new JumpInsnNode(IFNE, suite));
        test.add(new InsnNode(RETURN));
        test.add(suite);
        // Deux images au même endroit sont interdites : si la méthode commence déjà par une image, la garder.
        AbstractInsnNode premiere = m.instructions.getFirst();
        while (premiere != null && premiere.getOpcode() < 0 && !(premiere instanceof FrameNode)) premiere = premiere.getNext();
        if (!(premiere instanceof FrameNode)) test.add(new FrameNode(F_SAME, 0, null, 0, null));
        m.instructions.insert(test);
    }

    /** Remplace tout le corps d'une méthode. */
    static void corps(MethodNode m, AbstractInsnNode... l) {
        m.instructions.clear();
        m.tryCatchBlocks.clear();
        if (m.localVariables != null) m.localVariables.clear();
        if (m.visibleLocalVariableAnnotations != null) m.visibleLocalVariableAnnotations.clear();
        if (m.invisibleLocalVariableAnnotations != null) m.invisibleLocalVariableAnnotations.clear();
        m.instructions.add(suite(l));
    }
}
