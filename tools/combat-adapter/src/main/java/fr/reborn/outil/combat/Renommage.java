package fr.reborn.outil.combat;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Noms d'origine → noms Reborn, partout : classes, chaînes, constantes, dossiers, JSON, shaders. Stable : la même
 * entrée donne toujours le même nom, donc les données enregistrées se retrouvent d'une version à l'autre. Un jar qui
 * porte déjà les noms Reborn traverse cette étape sans changer.
 */
final class Renommage implements Etape {

    /** Du plus précis au plus général : l'ordre compte. */
    private static final String[][] TEXTE = {
            {"fr.shinoda.murasama.ShinodaMurasama", "fr.reborn.combat.RebornCombat"},
            {"fr.shinoda.murasama", "fr.reborn.combat"},
            {"fr/shinoda/murasama", "fr/reborn/combat"},
            {"fr.shinoda", "fr.reborn.combat"},
            {"shinoda:murasama", Noms.CANAL},
            {"shinodamurasama", Noms.CLE},
            {"shinoda_murasama", Noms.ESPACE},
            {"ShinodaMurasama", "RebornCombat"},
            {"shinodaMurasama", "rebornCombat"},
            {"ShinodaClientNRP", "RebornCombat"},
            {"TEST REBORN", "REBORN COMBAT"},
            {"Test Reborn", "Reborn Combat"},
            {"TestReborn", "RebornCombat"},
            {"testreborn", Noms.CLE},
    };

    static String texte(String s) {
        for (String[] r : TEXTE) s = s.replace(r[0], r[1]);
        return s;
    }

    static String classe(String interne) {
        if (interne.equals("fr/shinoda/murasama/ShinodaMurasama")) return "fr/reborn/combat/RebornCombat";
        return interne.startsWith("fr/shinoda/murasama/") ? "fr/reborn/combat/" + interne.substring(20) : interne;
    }

    @Override
    public String nom() { return "Noms Reborn (classes, chaînes, ressources, canal)"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        Map<String, byte[]> avant = new LinkedHashMap<>(jar.entrees);
        jar.entrees.clear();
        int classes = 0, fichiers = 0;
        for (var e : avant.entrySet()) {
            String nom = e.getKey();
            byte[] b = e.getValue();
            if (nom.startsWith("META-INF/maven/")) continue;   // pom d'origine : inutile au jeu, porte l'ancien nom
            if (nom.endsWith(".class")) {
                byte[] r = classe(b);
                String n = classe(nom.substring(0, nom.length() - 6)) + ".class";
                if (!n.equals(nom)) classes++;
                jar.entrees.put(n, r);
                continue;
            }
            String n = texte(nom);
            if (!n.equals(nom)) fichiers++;
            jar.entrees.put(n, b);
            if (estTexte(nom)) {
                String t = jar.texte(n), r = texte(t);
                if (!r.equals(t)) jar.texte(n, r);
            }
        }
        j.fait(classes + " classes et " + fichiers + " ressources renommées");
    }

    static boolean estTexte(String nom) {
        return nom.matches(".*\\.(json|mcmeta|fsh|vsh|glsl|txt|yml|properties|bbmodel|MF)");
    }

    private static byte[] classe(byte[] b) {
        ClassReader r = new ClassReader(b);
        ClassWriter w = new ClassWriter(0);
        Remapper noms = new Remapper(Opcodes.ASM9) {
            @Override
            public String map(String interne) { return classe(interne); }

            @Override
            public String mapMethodName(String proprietaire, String nom, String desc) { return texte(nom); }

            @Override
            public String mapFieldName(String proprietaire, String nom, String desc) { return texte(nom); }
        };
        ClassVisitor sources = new ClassVisitor(Opcodes.ASM9, new Chaines(w, (classe, methode, s) -> s.equals("shinoda") || s.equals("murasama")
                ? isole(classe, s) : texte(s))) {
            @Override
            public void visitSource(String source, String debug) {
                super.visitSource(source == null ? null : texte(source), debug);
            }

            /** Les variables et paramètres du code d'origine gardent leur nom dans la classe : il se renomme aussi. */
            @Override
            public MethodVisitor visitMethod(int acces, String nom, String desc, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(acces, nom, desc, signature, exceptions)) {
                    @Override
                    public void visitParameter(String n, int a) { super.visitParameter(n == null ? null : texte(n), a); }

                    @Override
                    public void visitLocalVariable(String n, String d, String sig, Label debut, Label fin, int rang) {
                        super.visitLocalVariable(texte(n), d, sig, debut, fin, rang);
                    }
                };
            }
        };
        r.accept(new ClassRemapper(sources, noms), 0);
        return w.toByteArray();
    }

    /** Mots trop courts pour être remplacés partout : le canal du client, et les filtres des journaux de diagnostic. */
    private static String isole(String classe, String s) {
        if (classe.endsWith("Payload")) return s.equals("shinoda") ? Noms.CANAL.split(":")[0] : Noms.CANAL.split(":")[1];
        return s.equals("shinoda") ? "reborn.combat" : s;
    }
}
