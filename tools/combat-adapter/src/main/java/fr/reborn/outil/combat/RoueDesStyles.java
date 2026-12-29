package fr.reborn.outil.combat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;

/**
 * La roue, les onglets de l'arbre et la touche de combat ne proposent que les styles ouverts à ce joueur, par
 * {@code Disponibles}. Rien ici ne dépend du nombre de styles : les boucles sont reconnues à la constante NB du mod.
 */
final class RoueDesStyles implements Etape, Opcodes {

    static final String DISPONIBLES = Noms.C + "Disponibles";
    private static final String CLIENT = Noms.C + "MurasamaClient", ROUE = Noms.C + "EcranStyle", ARBRE = Noms.C + "EcranArbre";

    /** Vrai pour le jar sans tiers : seulement les styles de {@code styles.txt}. */
    private final boolean sansTiers;

    RoueDesStyles(boolean sansTiers) { this.sansTiers = sansTiers; }

    @Override
    public String nom() { return "Roue des styles et onglets de l'arbre"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws Exception {
        SortedSet<Integer> styles = sansTiers ? Style.ouverts(jar, j) : Style.tous(jar, j);
        int nb = Style.nombre(jar, j);
        Style.ecrire(jar, styles);
        jar.entrees.put(DISPONIBLES + ".class", ConversionClips.greffe(DISPONIBLES + ".class"));
        client(jar, j);
        roue(jar, j, nb);
        ClassNode arbre = jar.classe(ARBRE);
        int onglets = 0;
        for (MethodNode m : arbre.methods) onglets += parcourir(m, nb).size();
        jar.ranger(arbre);
        attendu(j, "onglets de l'arbre", onglets == 3);
        ClassNode pont = jar.classe(Noms.C + "JukenPont");   // la greffe des clans décale la rangée d'onglets
        if (pont != null) {
            attendu(j, "début de la rangée d'onglets", parcourir(Code.methode(pont, "onglets"), nb).size() == 1);
            jar.ranger(pont);
        }
        if (j.erreurs.isEmpty()) j.fait("styles proposés : " + Style.lister(styles) + " (moins ceux que le serveur ferme au joueur)");
    }

    /** Le message des styles fermés, et le dernier style repris par la touche de combat. */
    private void client(Jar jar, Journal j) {
        ClassNode c = jar.classe(CLIENT);
        MethodNode recu = Code.methode(c, "handle");
        boolean ok = recu != null && recu.desc.equals("([B)V") && (recu.access & ACC_STATIC) != 0;
        if (ok) Code.siFauxRetour(recu, Code.suite(Code.objet(0), Code.statique(DISPONIBLES, "message", "([B)Z")));
        attendu(j, "messages du serveur (MurasamaClient.handle)", ok);
        MethodNode touche = Code.methode(c, "combatKey");
        List<AbstractInsnNode> lus = Code.chercher(touche, x -> Code.champ(x, GETFIELD, Noms.C + "Reglages", "styleCombat"));
        for (AbstractInsnNode i : lus) touche.instructions.insert(i, Code.statique(DISPONIBLES, "dernier", "(I)I"));
        attendu(j, "dernier style repris par la touche de combat", lus.size() == 1);
        jar.ranger(c);
    }

    private void roue(Jar jar, Journal j, int nb) {
        ClassNode c = jar.classe(ROUE);
        MethodNode cible = Code.methode(c, "cible"), rendu = Code.methode(c, "extractRenderState");
        if (cible == null || !cible.desc.equals("(DD)I") || rendu == null) {
            j.erreur("roue des styles : cible ou extractRenderState introuvable");
            return;
        }
        Code.corps(cible, new VarInsnNode(DLOAD, 1), Code.objet(0), new FieldInsnNode(GETFIELD, ROUE, "width", "I"), new InsnNode(I2D),
                new LdcInsnNode(2.0), new InsnNode(DDIV), new InsnNode(DSUB),
                new VarInsnNode(DLOAD, 3), Code.objet(0), new FieldInsnNode(GETFIELD, ROUE, "height", "I"), new InsnNode(I2D),
                new LdcInsnNode(2.0), new InsnNode(DDIV), new InsnNode(DSUB),
                Code.statique(DISPONIBLES, "cible", "(DD)I"), new InsnNode(IRETURN));
        // Anneau : « 1 + secteur » recalculé juste avant d'être rangé.
        List<AbstractInsnNode> degres = Code.chercher(rendu, x -> Code.appel(x, "java/lang/Math", "toDegrees"));
        boolean anneau = degres.size() == 1 && Code.precedente(degres.getFirst()) instanceof VarInsnNode angle && angle.getOpcode() == DLOAD;
        if (anneau) {
            AbstractInsnNode range = jusqua(degres.getFirst(), ISTORE);
            rendu.instructions.insertBefore(range, Code.suite(new InsnNode(POP),
                    new VarInsnNode(DLOAD, ((VarInsnNode) Code.precedente(degres.getFirst())).var), Code.statique(DISPONIBLES, "secteur", "(D)I")));
        }
        // Cartes : l'angle est la première valeur calculée dans la boucle.
        List<VarInsnNode> boucles = parcourir(rendu, nb);
        if (boucles.size() == 1) {
            AbstractInsnNode range = jusqua(boucles.getFirst(), DSTORE);
            rendu.instructions.insertBefore(range, Code.suite(new InsnNode(POP2), Code.entier(boucles.getFirst().var),
                    Code.statique(DISPONIBLES, "angle", "(I)D")));
        }
        jar.ranger(c);
        attendu(j, "roue des styles", anneau && boucles.size() == 1);
    }

    /**
     * {@code for (s = 1; s < NB; s++)} devient {@code for (s = premier(); s < NB; s = suivant(s))}, que la borne soit la
     * constante ou {@code NOMS.length}. Rend la variable de chaque boucle.
     */
    static List<VarInsnNode> parcourir(MethodNode m, int nb) {
        List<VarInsnNode> l = new ArrayList<>();
        for (AbstractInsnNode un : Code.chercher(m, x -> x.getOpcode() == ICONST_1)) {
            if (!(Code.suivante(un) instanceof VarInsnNode v) || v.getOpcode() != ISTORE) continue;
            if (!(Code.suivante(v) instanceof VarInsnNode lu) || lu.getOpcode() != ILOAD || lu.var != v.var) continue;
            AbstractInsnNode borne = Code.suivante(lu);
            if (Code.champ(borne, GETSTATIC, Noms.C + "Styles", "NOMS")) {
                borne = Code.suivante(borne);
                if (borne.getOpcode() != ARRAYLENGTH) continue;
            } else if (!(borne instanceof IntInsnNode i) || i.operand != nb) {
                continue;
            }
            if (!(Code.suivante(borne) instanceof JumpInsnNode saut) || saut.getOpcode() != IF_ICMPGE) continue;
            AbstractInsnNode retour = Code.precedente(saut.label);
            if (retour == null || retour.getOpcode() != GOTO || Code.suivante(((JumpInsnNode) retour).label) != lu) continue;
            if (!(Code.precedente(retour) instanceof IincInsnNode pas) || pas.var != v.var || pas.incr != 1) continue;
            m.instructions.set(un, Code.statique(DISPONIBLES, "premier", "()I"));
            m.instructions.insertBefore(pas, Code.suite(Code.entier(v.var), Code.statique(DISPONIBLES, "suivant", "(I)I")));
            m.instructions.set(pas, new VarInsnNode(ISTORE, v.var));
            l.add(v);
        }
        return l;
    }

    private static AbstractInsnNode jusqua(AbstractInsnNode i, int op) {
        while (i.getOpcode() != op) i = Code.suivante(i);
        return i;
    }

    static void attendu(Journal j, String quoi, boolean ok) {
        if (!ok) j.erreur(quoi + " : code changé, points d'accroche à revoir");
    }
}
