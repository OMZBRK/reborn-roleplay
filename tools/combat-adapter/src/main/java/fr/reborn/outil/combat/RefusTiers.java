package fr.reborn.outil.combat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.Map;

/**
 * Le réglage {@code contenu-tiers} du plugin : éteint, le serveur refuse ce qui repose sur Epic Fight ou Nightfall. Les
 * accès du moteur passent par {@code fr.reborn.combat.ContenuTiers} (module minecraft/shinobi/CombatPont). Un point
 * d'accroche manquant est une erreur : un refus à moitié posé laisserait un joueur figé dans un coup sans animation.
 */
final class RefusTiers implements Etape, Opcodes {

    private static final String REFUS = Noms.P + "ContenuTiers", COMBAT = Noms.P + "Combat", ETAT = Noms.P + "PState",
            PRINCIPAL = Noms.P + "RebornCombat", COUP = Noms.P + "Move", TECHNIQUES = Noms.P + "Techniques",
            JOUEUR = "Lorg/bukkit/entity/Player;", VIVANT = "Lorg/bukkit/entity/LivingEntity;", CHAINE = "Ljava/lang/String;";
    /** Morceaux de /combat et de ses propositions, chacun dans sa classe → la méthode de ContenuTiers qui passe devant. */
    private static final Map<String, String> DETOURS = Map.of(Noms.P + "Reglages.commande", "commande", Noms.P + "Debug.completion", "completion",
            Noms.P + "Tomoe.commande", "commandeTomoe", Noms.P + "Tomoe.completion", "completionTomoe", Noms.P + "Juken.completion", "completionJuken");

    private final Jar pont;
    private int sons, commandes, propositions, techniques;

    RefusTiers(Jar pont) { this.pont = pont; }

    @Override
    public String nom() { return "Refus du contenu tiers (réglage contenu-tiers)"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws Exception {
        ClassNode combat = jar.classe(COMBAT), principal = jar.classe(PRINCIPAL);
        MethodNode style = Code.methode(combat, "setStyle"), coup = Code.methode(combat, "start"),
                reglages = Code.methode(principal, "loadSettings");
        String descCoup = "(" + VIVANT + "L" + ETAT + ";L" + COUP + ";" + CHAINE + "F)V";
        if (style == null || !style.desc.equals("(" + JOUEUR + "IZ)V") || coup == null || !coup.desc.equals(descCoup) || reglages == null) {
            j.erreur("setStyle, start ou loadSettings introuvable, ou d'une autre forme");
            return;
        }
        Code.siFauxRetour(style, Code.suite(Code.objet(1), Code.entier(2), vers("style", "(" + JOUEUR + "I)Z")));
        Code.siFauxRetour(coup, Code.suite(Code.objet(1), Code.objet(2), Code.objet(3), Code.objet(4),
                vers("coup", "(" + VIVANT + "L" + ETAT + ";L" + COUP + ";" + CHAINE + ")Z")));
        jar.ranger(combat);
        for (AbstractInsnNode r : Code.chercher(reglages, x -> x.getOpcode() == RETURN)) {
            reglages.instructions.insertBefore(r, Code.suite(Code.objet(0), Code.objet(0),
                    new FieldInsnNode(GETFIELD, PRINCIPAL, "combat", "L" + COMBAT + ";"), vers("charger", "(L" + PRINCIPAL + ";L" + COMBAT + ";)V")));
        }
        jar.ranger(principal);
        for (String n : jar.classes()) if (n.startsWith(Noms.P)) partout(jar, n);
        String s = sons + " sons, " + commandes + " commandes, " + propositions + " listes de propositions, " + techniques + " remise à zéro";
        if (sons == 0 || commandes != 2 || propositions != 3 || techniques != 1) j.erreur("refus incomplet : " + s);
        else j.fait("styles, coups et catalogue filtrés ; " + s);
        var ouverts = Style.ouverts(jar, j);
        Style.ecrire(jar, ouverts);
        j.fait("styles ouverts sans contenu tiers : " + Style.lister(ouverts));
        for (var e : pont.entrees.entrySet()) {
            if (e.getKey().matches(Noms.P + "(ContenuTiers|pont/Tiers)(\\$.*)?\\.class")) jar.entrees.put(e.getKey(), e.getValue());
        }
        if (!jar.a(REFUS + ".class") || !jar.a(Noms.P + "pont/Tiers.class")) j.erreur("ContenuTiers absent du jar du pont");
        TissagePont.controler(jar, pont, REFUS, j);
    }

    private static MethodInsnNode vers(String nom, String desc) { return Code.statique(REFUS, nom, desc); }

    /** Remplacements un pour un, sans toucher à la pile. */
    private void partout(Jar jar, String nom) {
        if (nom.startsWith(REFUS)) return;
        ClassNode c = jar.classe(nom);
        boolean change = false;
        for (MethodNode m : c.methods) for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof MethodInsnNode)) {
            MethodInsnNode a = (MethodInsnNode) i;
            MethodInsnNode par = null;
            if (a.name.equals("playSound") && List.of(Type.getArgumentTypes(a.desc)).contains(Type.getType(String.class))) {
                par = vers("son", a.desc.replace("(", "(L" + a.owner + ";"));
                sons++;
            } else if (nom.equals(PRINCIPAL) && DETOURS.containsKey(a.owner + "." + a.name)) {
                par = vers(DETOURS.get(a.owner + "." + a.name), a.desc);
                if (a.name.equals("commande")) commandes++;
                else propositions++;
            } else if (nom.equals(Noms.P + "Arbre") && m.name.equals("reset") && Code.appel(a, TECHNIQUES, "get")) {
                par = vers("technique", a.desc);
                techniques++;
            }
            if (par == null) continue;
            m.instructions.set(a, par);
            change = true;
        }
        if (change) jar.ranger(c);
    }
}
