package fr.reborn.outil.combat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Branche le moteur sur ShinobiCore : ses accès au chakra, aux dégâts et au droit d'agir passent par
 * {@code fr.reborn.combat.MoteurReborn} (module minecraft/shinobi/CombatPont). Étape sautée dès que le plugin appelle
 * {@code CombatService} lui-même. Ici un point d'accroche manquant est une erreur : un combat à moitié branché ne se
 * livre pas.
 */
final class TissagePont implements Etape, Opcodes {

    private static final String PONT = Noms.P + "MoteurReborn", COMBAT = Noms.P + "Combat", ETAT = Noms.P + "PState",
            OS = Noms.P + "Os", RESERVES = Noms.P + "StylesReserves", PRINCIPAL = Noms.P + "RebornCombat", SUIVI = "L" + Noms.P + "pont/Suivi;", JOUEUR = "Lorg/bukkit/entity/Player;", VIVANT = "Lorg/bukkit/entity/LivingEntity;";
    /**
     * Coups directs du moteur, avec les méthodes d'autres classes qu'il appelle pour eux (os géants du Shikotsumyaku) ;
     * partout ailleurs, des dégâts viennent d'une technique.
     */
    private static final String COUPS = "doHits";
    private static final String CIBLES = "Ljava/util/Collection;";

    private final Jar pont;
    private final Set<String> delegues = new HashSet<>();
    private int coups, sorts, poussees, cibles, tireurs, donnees, couts;

    TissagePont(Jar pont) { this.pont = pont; }

    @Override
    public String nom() { return "Liaison à ShinobiCore"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        for (String n : jar.classes()) {
            if (new String(jar.entrees.get(n + ".class"), java.nio.charset.StandardCharsets.ISO_8859_1)
                    .contains("com/reborn/shinobicore/api/CombatService")) {
                j.info("le plugin appelle déjà CombatService (" + n + ") : rien à brancher");
                return;
            }
        }
        for (AbstractInsnNode i : Code.chercher(Code.methode(jar.classe(COMBAT), COUPS), x -> x instanceof MethodInsnNode)) {
            MethodInsnNode a = (MethodInsnNode) i;
            if (a.owner.startsWith(Noms.P) && !a.owner.equals(COMBAT)) delegues.add(a.owner + a.name + a.desc);
        }
        etat(jar, j);
        geants(jar, j);
        recharge(jar, j);
        moteur(jar, j);
        principal(jar, j);
        for (String n : jar.classes()) partout(jar, n);
        verifierCompte(j);
        for (var e : pont.entrees.entrySet()) {
            String n = e.getKey();
            boolean utile = n.startsWith(Noms.P + "pont/") || n.matches(Noms.P + "(MoteurReborn|Recharge|StylesReserves)(\\$.*)?\\.class");
            if (utile) jar.entrees.put(n, e.getValue());
        }
        if (!jar.a(PONT + ".class") || !jar.a(RESERVES + ".class") || !jar.a(Noms.P + "Recharge.class")) {
            j.erreur("MoteurReborn, Recharge ou StylesReserves absent du jar du pont");
        }
        else j.fait("classes du pont ajoutées");
    }

    private void etat(Jar jar, Journal j) {
        ClassNode c = jar.classe(ETAT);
        if (c == null) {
            j.erreur("PState introuvable");
            return;
        }
        c.fields.add(new FieldNode(0, "reborn", SUIVI, null, null));
        jar.ranger(c);
    }

    /** L'os géant est placé deux ticks avant l'impact : geste coupé puis joueur parti, sa place restait en mémoire. */
    private void geants(Jar jar, Journal j) {
        ClassNode os = jar.classe(OS), c = jar.classe(COMBAT);
        if (os == null) return;   // livraison d'avant le Shikotsumyaku
        FieldNode f = os.fields.stream().filter(x -> x.name.equals("GEANTS") && x.desc.equals("Ljava/util/Map;")).findFirst().orElse(null);
        MethodNode depart = Code.methode(c, "cleanup");
        if (f == null || depart == null || !depart.desc.equals("(" + JOUEUR + ")V")) {
            j.alerte("os géants oubliés à la déconnexion : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        f.access &= ~ACC_PRIVATE;
        jar.ranger(os);
        depart.instructions.insert(Code.suite(new FieldInsnNode(GETSTATIC, OS, f.name, f.desc), Code.objet(1),
                new MethodInsnNode(INVOKEINTERFACE, "org/bukkit/entity/Player", "getUniqueId", "()Ljava/util/UUID;", true),
                new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "remove", "(Ljava/lang/Object;)Ljava/lang/Object;", true), new InsnNode(POP)));
        jar.ranger(c);
        j.fait("os géants oubliés à la déconnexion");
    }

    /**
     * La recharge du pont se sert de l'immobilité, de l'arrêt et de l'éclat du moteur : ces membres-là s'ouvrent à son
     * paquet. Leur signature est comparée au patron plus tard, avec toutes les références (Liens).
     */
    private void recharge(Jar jar, Journal j) {
        ClassNode c = jar.classe(COMBAT);
        for (String nom : List.of("stopCharge", "sendState", "addMod", "vfxEnergie")) {
            MethodNode m = Code.methode(c, nom);
            if (m == null) j.erreur("recharge : Combat." + nom + " introuvable");
            else m.access &= ~ACC_PRIVATE;
        }
        for (String nom : List.of("kChargeSpeed", "kChargeJump")) {
            FieldNode f = c.fields.stream().filter(x -> x.name.equals(nom)).findFirst().orElse(null);
            if (f == null) j.erreur("recharge : Combat." + nom + " introuvable");
            else f.access &= ~ACC_PRIVATE;
        }
        jar.ranger(c);
    }

    private static MethodInsnNode vers(String nom, String desc) { return Code.statique(PONT, nom, desc); }

    private void moteur(Jar jar, Journal j) {
        ClassNode c = jar.classe(COMBAT);
        for (String m : List.of("onInput", "tick", "energie", "technique", "damage", "stun", "unstun", "setStyle")) {
            if (Code.methode(c, m) == null) {
                j.erreur("Combat." + m + " introuvable");
                return;
            }
        }
        Code.siFauxRetour(Code.methode(c, "onInput"), Code.suite(Code.objet(0), Code.objet(1), Code.objet(2),
                vers("entree", "(L" + COMBAT + ";" + JOUEUR + "[B)Z")));
        Code.methode(c, "tick").instructions.insert(Code.suite(Code.objet(0), vers("avant", "(L" + COMBAT + ";)V")));
        Code.siFauxRetour(Code.methode(c, "stun"), Code.suite(Code.objet(0), Code.objet(1), Code.entier(2),
                vers("etourdir", "(L" + COMBAT + ";" + VIVANT + "I)Z")));
        Code.methode(c, "unstun").instructions.insert(Code.suite(Code.objet(1), vers("finEtourdi", "(" + VIVANT + ")V")));
        Code.corps(Code.methode(c, "energie"), Code.objet(1), Code.objet(2),
                vers("energie", "(" + JOUEUR + "L" + ETAT + ";)V"), new InsnNode(RETURN));
        Code.methode(c, "damage").name = "degatsMoteur";
        Code.siFauxRetour(Code.methode(c, "setStyle"), Code.suite(Code.objet(1), Code.entier(2),
                Code.statique(RESERVES, "permis", "(" + JOUEUR + "I)Z")));
        technique(Code.methode(c, "technique"), j);
        clicDeMinecraft(Code.methode(c, "onDamage"), j);
        jauge(c, j);
        jar.ranger(c);
        j.fait("droit d'agir, étourdi et recharge branchés");
    }

    /** Coût réel après la lecture de la table, débit de la réserve à la place de la soustraction. */
    private void technique(MethodNode m, Journal j) {
        List<AbstractInsnNode> lus = Code.chercher(m, x -> Code.champ(x, GETFIELD, Noms.P + "RebornCombat", "energieCout"));
        List<AbstractInsnNode> debits = Code.chercher(m, x -> x.getOpcode() == FSUB
                && Code.champ(Code.suivante(x), PUTFIELD, ETAT, "energie"));
        AbstractInsnNode valeur = lus.size() == 1 ? lus.get(0) : null;
        while (valeur != null && !Code.appel(valeur, "java/lang/Integer", "intValue")) valeur = valeur.getNext();
        if (valeur == null || debits.size() != 1) {
            j.erreur("technique : coût ou débit de la jauge introuvable");
            return;
        }
        m.instructions.insert(valeur, Code.suite(Code.objet(1), vers("cout", "(I" + JOUEUR + ")I")));
        m.instructions.insertBefore(debits.get(0), Code.suite(Code.objet(1), Code.objet(2), Code.objet(3)));
        m.instructions.set(debits.get(0), vers("payer", "(FF" + JOUEUR + "L" + ETAT + ";Ljava/lang/String;)F"));
        j.fait("techniques payées dans la réserve du personnage");
        // Le mod prévient déjà le joueur dès l'appui : le texte du serveur ne part que si le mod n'a pas pu savoir.
        List<AbstractInsnNode> refus = Code.chercher(m, x -> x instanceof InvokeDynamicInsnNode d && d.bsmArgs.length > 0
                && String.valueOf(d.bsmArgs[0]).contains("pas assez de chakra"));
        if (refus.size() != 1) {
            j.alerte("refus de chakra affiché deux fois : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        m.instructions.insert(refus.getFirst(), Code.suite(Code.objet(1), Code.objet(2), Code.objet(3),
                vers("refusChakra", "(Ljava/lang/String;" + JOUEUR + "L" + ETAT + ";Ljava/lang/String;)Ljava/lang/String;")));
        j.fait("un seul message quand le chakra manque");
    }

    /**
     * Le moteur annule le clic de Minecraft d'un joueur en style ou étourdi : les deux premières lectures de
     * {@code dealing}. Une technique de Reborn a la même cause de dégâts et tombait avec ; le pont sait les distinguer.
     */
    private void clicDeMinecraft(MethodNode m, Journal j) {
        List<AbstractInsnNode> l = Code.chercher(m, x -> Code.champ(x, GETFIELD, COMBAT, "dealing"));
        if (l.size() != 2) {
            j.erreur("techniques de Reborn en style : " + l.size() + " lecture(s) de dealing trouvée(s) au lieu de deux");
            return;
        }
        for (AbstractInsnNode i : l) {
            m.instructions.insert(i, Code.suite(Code.objet(1), vers("passe", "(ZLorg/bukkit/event/entity/EntityDamageEvent;)Z")));
        }
        j.fait("un style n'annule que le clic de Minecraft, plus les techniques de Reborn");
    }

    private void jauge(ClassNode c, Journal j) {
        int n = 0;
        for (MethodNode m : c.methods) {
            if (!m.name.startsWith("lambda$sendState$") && !m.name.equals("sendState")) continue;
            for (AbstractInsnNode i : Code.chercher(m, x -> Code.champ(x, GETFIELD, ETAT, "energie"))) {
                m.instructions.set(i, vers("pourcent", "(L" + ETAT + ";)F"));
                n++;
            }
        }
        if (n == 1) j.fait("la jauge du mod montre le chakra du personnage");
        else j.erreur("jauge du mod : " + n + " lecture(s) trouvée(s) au lieu d'une");
    }

    private void principal(Jar jar, Journal j) {
        ClassNode c = jar.classe(PRINCIPAL);
        MethodNode on = Code.methode(c, "onEnable"), off = Code.methode(c, "onDisable"), reglages = Code.methode(c, "loadSettings");
        if (on == null || off == null || reglages == null) {
            j.erreur("onEnable, onDisable ou loadSettings introuvable");
            return;
        }
        for (AbstractInsnNode r : Code.chercher(reglages, x -> x.getOpcode() == RETURN)) {
            reglages.instructions.insertBefore(r, Code.suite(Code.objet(0), Code.statique(RESERVES, "charger", "(L" + PRINCIPAL + ";)V")));
        }
        for (AbstractInsnNode r : Code.chercher(on, x -> x.getOpcode() == RETURN)) {
            on.instructions.insertBefore(r, Code.suite(Code.objet(0), Code.objet(0),
                    new FieldInsnNode(GETFIELD, PRINCIPAL, "combat", "L" + COMBAT + ";"),
                    vers("demarrer", "(L" + PRINCIPAL + ";L" + COMBAT + ";)V")));
        }
        off.instructions.insert(Code.suite(vers("arreter", "()V")));
        jar.ranger(c);
    }

    /** Remplacements un pour un, dans toutes les classes du moteur. */
    private void partout(Jar jar, String nom) {
        if (!nom.startsWith(Noms.P) || nom.startsWith(PONT)) return;
        ClassNode c = jar.classe(nom);
        boolean change = false;
        for (MethodNode m : c.methods) {
            for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof MethodInsnNode)) {
                MethodInsnNode a = (MethodInsnNode) i;
                MethodInsnNode par = null;
                if (a.owner.equals(COMBAT) && a.name.equals("damage")) {
                    boolean coup = nom.equals(COMBAT) && m.name.equals(COUPS) || delegues.contains(nom + m.name + m.desc);
                    par = vers(coup ? "frapper" : "sort", "(L" + COMBAT + ";" + VIVANT + VIVANT + "F)Z");
                    if (coup) coups++;
                    else sorts++;
                } else if (a.name.equals("setVelocity") && a.desc.equals("(Lorg/bukkit/util/Vector;)V")) {
                    par = vers("pousser", "(Lorg/bukkit/entity/Entity;Lorg/bukkit/util/Vector;)V");
                    poussees++;
                } else if (a.name.equals("getNearbyLivingEntities")) {
                    int tireur = tireur(m);
                    if (tireur < 0) m.instructions.insert(a, vers("cibles", "(" + CIBLES + ")" + CIBLES));
                    else {
                        m.instructions.insert(a, Code.suite(Code.objet(tireur), vers("cibles", "(" + CIBLES + VIVANT + ")" + CIBLES)));
                        tireurs++;
                    }
                    cibles++;
                    change = true;
                } else if (a.name.equals("getPersistentDataContainer") && Set.of(Noms.P + "Arbre", Noms.P + "Couleur").contains(nom)) {
                    par = vers("donnees", "(Lorg/bukkit/persistence/PersistentDataHolder;)Lorg/bukkit/persistence/PersistentDataContainer;");
                    donnees++;
                } else if (a.owner.equals(Noms.P + "Techniques") && a.name.equals("couts") && a.desc.equals("()[B")
                        && nom.equals(COMBAT) && Set.of("onInput", "setStyle").contains(m.name)) {
                    m.instructions.insertBefore(a, Code.objet(1));
                    par = vers("couts", "(" + JOUEUR + ")[B");
                    couts++;
                }
                if (par != null) {
                    m.instructions.set(a, par);
                    change = true;
                }
            }
        }
        if (change) jar.ranger(c);
    }

    /** Case du tireur dans une méthode qui rend la liste de ses cibles (« targets », « cibles »…), ou −1. */
    private static int tireur(MethodNode m) {
        if (!m.desc.endsWith(")Ljava/util/List;")) return -1;
        int local = (m.access & ACC_STATIC) != 0 ? 0 : 1;
        for (Type t : Type.getArgumentTypes(m.desc)) {
            if (t.getDescriptor().equals(VIVANT)) return local;
            local += t.getSize();
        }
        return -1;
    }

    private void verifierCompte(Journal j) {
        String s = coups + " coup(s), " + sorts + " effets de technique, " + poussees + " poussées, " + cibles
                + " recherches de cibles (" + tireurs + " avec le tireur), " + donnees + " accès aux données, " + couts + " envois de coûts";
        if (coups == 0 || sorts == 0 || poussees == 0 || cibles == 0 || tireurs == 0 || donnees == 0 || couts == 0) j.erreur("liaison incomplète : " + s);
        else j.fait(s);
    }
}
