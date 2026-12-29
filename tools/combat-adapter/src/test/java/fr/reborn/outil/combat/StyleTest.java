package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un style de plus chez le développeur ne s'ouvre jamais tout seul, et ne casse pas les points d'accroche. */
class StyleTest implements Opcodes {

    private static final String LIGNE = "# commentaire\nsans-tiers = poings jambes shikotsumyaku juken\n";

    /** Un jar réduit à la classe Styles : NB, et {@code NOMS[NB - 1] = nom}. */
    private static Jar jar(int nb, String nom) {
        ClassNode c = new ClassNode();
        c.visit(V21, ACC_PUBLIC, Noms.C + "Styles", null, "java/lang/Object", null);
        c.fields.add(new FieldNode(ACC_STATIC | ACC_FINAL, "NB", "I", null, nb));
        c.fields.add(new FieldNode(ACC_STATIC, "NOMS", "[Ljava/lang/String;", null, null));
        MethodNode m = new MethodNode(ACC_STATIC, "<clinit>", "()V", null, null);
        m.instructions.add(Code.suite(new IntInsnNode(BIPUSH, nb), new org.objectweb.asm.tree.TypeInsnNode(ANEWARRAY, "java/lang/String"),
                new InsnNode(DUP), new IntInsnNode(BIPUSH, nb - 1), new LdcInsnNode(nom), new InsnNode(AASTORE),
                new FieldInsnNode(PUTSTATIC, c.name, "NOMS", "[Ljava/lang/String;"), new InsnNode(RETURN)));
        c.methods.add(m);
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(w);
        Jar j = new Jar();
        j.entrees.put(c.name + ".class", w.toByteArray());
        return j;
    }

    @Test
    void laLigneDonneLesStylesDuJar() {
        Journal j = new Journal();
        assertEquals(List.of(3, 4, 7, 10), List.copyOf(Style.ouverts(LIGNE, jar(11, "Juken"), j)), "les deux Kenjutsu (8 et 9) restent fermés");
        assertEquals(List.of(3, 4, 7), List.copyOf(Style.ouverts(LIGNE, jar(10, "Kenjutsu lourd"), j)), "jar reçu, avant la greffe des clans");
        assertEquals(List.of(3, 4, 7), List.copyOf(Style.ouverts(LIGNE, jar(8, "Shikotsumyaku"), j)), "jar d'avant le Kenjutsu et le Juken");
        assertEquals(List.of(3, 4), List.copyOf(Style.ouverts(LIGNE, jar(7, "Chaînes"), j)), "ancien jar : pas de style 7");
        assertEquals(List.of(3), List.copyOf(Style.ouverts("sans-tiers = poings", jar(8, "Shikotsumyaku"), j)));
        assertEquals(List.of(), j.alertes);
        assertEquals(List.of(), j.erreurs);
    }

    @Test
    void unStyleInconnuEstSignaleEtFerme() {
        Journal j = new Journal();
        assertEquals(List.of(3, 4, 7, 10), List.copyOf(Style.ouverts(LIGNE, jar(12, "Marionnettes"), j)));
        assertEquals(1, j.alertes.size());
        assertTrue(j.alertes.getFirst().contains("n° 11 « Marionnettes »"), j.alertes.getFirst());
    }

    @Test
    void unStyleTiersOuMalEcritNeSOuvrePas() {
        for (String l : List.of("sans-tiers = katana", "sans-tiers = kenjutsu", "sans-tiers = kenjutsu_lourd", "sans-tiers = poing", "autre = poings")) {
            Journal j = new Journal();
            Style.ouverts(l, jar(8, "Shikotsumyaku"), j);
            assertEquals(1, j.erreurs.size(), l);
        }
    }

    @Test
    void leReglageLivreEstLisible() throws Exception {
        Journal j = new Journal();
        TreeSet<Integer> l = new TreeSet<>(Style.ouverts(jar(11, "Juken"), j));
        assertEquals(List.of(), j.erreurs);
        assertEquals(List.of(), j.alertes, "plus de style inconnu dans la livraison 1.209 greffée");
        assertTrue(l.containsAll(List.of(3, 4)), "Poings et Jambes sont au mod");
    }

    @Test
    void unStyleFermeNEmporteQueSesFichiers() {
        for (String f : List.of("anims/jk_kaiten.json", "sounds/juken/paume.ogg", "textures/item/oeil_juken.png", "textures/gui/technique/juken_64.png")) {
            assertTrue(Style.JUKEN.fichiers.matcher(f).matches(), f);
        }
        for (String f : List.of("anims/jk_u_boule.json", "textures/gui/technique/clan_uchiha_boule.png", "anims/poing_direct.json")) {
            assertFalse(Style.JUKEN.fichiers.matcher(f).matches(), f + " sert aux autres styles");
        }
    }

    @Test
    void lesDeuxKenjutsuNeSePrennentPasLeursFichiers() {
        for (String f : List.of("anims/poing_ken_x1.json", "textures/gui/technique/ken_lune.png", "items/kenjutsu_c3.json")) {
            assertTrue(Style.KENJUTSU.fichiers.matcher(f).matches() && !Style.KENJUTSU_LOURD.fichiers.matcher(f).matches(), f);
        }
        for (String f : List.of("anims/poing_ken_h1.json", "textures/gui/technique/ken_hmeule.png", "textures/item/brise_ecume.png")) {
            assertTrue(Style.KENJUTSU_LOURD.fichiers.matcher(f).matches() && !Style.KENJUTSU.fichiers.matcher(f).matches(), f);
        }
    }

    /** {@code for (int s = 1; s < borne; s++) { }}, comme javac l'écrit. */
    private static MethodNode boucle(int borne) { return boucle(new IntInsnNode(BIPUSH, borne)); }

    private static MethodNode boucle(AbstractInsnNode... borne) {
        MethodNode m = new MethodNode(ACC_STATIC, "x", "()V", null, null);
        LabelNode tete = new LabelNode(), fin = new LabelNode();
        for (AbstractInsnNode i : List.of(new InsnNode(ICONST_1), new VarInsnNode(ISTORE, 0), tete,
                new FrameNode(F_APPEND, 1, new Object[] {INTEGER}, 0, null), new VarInsnNode(ILOAD, 0),
                new JumpInsnNode(IF_ICMPGE, fin), new IincInsnNode(0, 1), new JumpInsnNode(GOTO, tete), fin,
                new FrameNode(F_CHOP, 1, null, 0, null), new InsnNode(RETURN))) m.instructions.add(i);
        m.instructions.insert(m.instructions.get(4), Code.suite(borne));
        return m;
    }

    @Test
    void lesBouclesSontReconnuesAuNombreDeStyles() {
        for (int nb : new int[] {7, 8, 9, 20}) assertEquals(1, RoueDesStyles.parcourir(boucle(nb), nb).size(), "NB = " + nb);
        assertEquals(0, RoueDesStyles.parcourir(boucle(6), 8).size(), "une autre boucle n'est pas touchée");
    }

    /** La rangée d'onglets se centre sur les styles que le joueur voit, pas sur ceux que le serveur lui ferme. */
    @Test
    void laBoucleSurLesNomsNeCompteQueLesStylesOuverts() {
        MethodNode m = boucle(new FieldInsnNode(GETSTATIC, Noms.C + "Styles", "NOMS", "[Ljava/lang/String;"), new InsnNode(ARRAYLENGTH));
        assertEquals(1, RoueDesStyles.parcourir(m, 11).size());
        for (String appel : List.of("premier", "suivant")) {
            assertEquals(1, Code.chercher(m, i -> Code.appel(i, RoueDesStyles.DISPONIBLES, appel)).size(), appel);
        }
        assertEquals(0, RoueDesStyles.parcourir(boucle(new FieldInsnNode(GETSTATIC, Noms.C + "Styles", "DESCS", "[Ljava/lang/String;"),
                new InsnNode(ARRAYLENGTH)), 11).size(), "un autre tableau n'est pas touché");
    }
}
