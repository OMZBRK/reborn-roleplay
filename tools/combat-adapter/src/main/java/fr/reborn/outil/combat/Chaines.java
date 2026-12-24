package fr.reborn.outil.combat;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Passe toutes les chaînes d'une classe dans une fonction : constantes, valeurs de champs, textes concaténés. */
final class Chaines extends ClassVisitor {

    interface Regle { String appliquer(String classe, String methode, String texte); }

    private final Regle regle;
    private String classe = "";

    Chaines(ClassVisitor suite, Regle regle) {
        super(Opcodes.ASM9, suite);
        this.regle = regle;
    }

    private Object passer(String methode, Object v) { return v instanceof String s ? regle.appliquer(classe, methode, s) : v; }

    @Override
    public void visit(int version, int acces, String nom, String signature, String parent, String[] interfaces) {
        classe = nom;
        super.visit(version, acces, nom, signature, parent, interfaces);
    }

    @Override
    public FieldVisitor visitField(int acces, String nom, String desc, String signature, Object valeur) {
        return super.visitField(acces, nom, desc, signature, passer("", valeur));
    }

    @Override
    public MethodVisitor visitMethod(int acces, String nom, String desc, String signature, String[] exceptions) {
        return new MethodVisitor(Opcodes.ASM9, super.visitMethod(acces, nom, desc, signature, exceptions)) {
            @Override
            public void visitLdcInsn(Object v) { super.visitLdcInsn(passer(nom, v)); }

            @Override
            public void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                Object[] a = args.clone();
                // Textes concaténés seulement : les autres amorces (enregistrements, lambdas) portent des noms de code.
                if (bsm.getOwner().equals("java/lang/invoke/StringConcatFactory")) {
                    for (int i = 0; i < a.length; i++) a[i] = passer(nom, a[i]);
                }
                super.visitInvokeDynamicInsn(n, d, bsm, a);
            }
        };
    }
}
