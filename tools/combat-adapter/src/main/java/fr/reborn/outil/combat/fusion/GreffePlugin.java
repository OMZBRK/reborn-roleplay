package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Code;
import fr.reborn.outil.combat.Jar;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Côté serveur : le Juken, les Uchiha, les tomoe et les adversaires d'essai dans le nouveau moteur.
 *
 * <p>L'ancien moteur appelait ces classes en une centaine d'endroits. Chaque appel est repris au même endroit, dans le même
 * ordre et avec les mêmes conditions. Ce que le moteur a gagné depuis, et que ces classes ignorent, est dans {@link #nouveautes}.
 */
public class GreffePlugin extends Greffe {

    private static final String VIVANT = "Lorg/bukkit/entity/LivingEntity;", JOUEUR = "Lorg/bukkit/entity/Player;", LIEU = "Lorg/bukkit/Location;",
            VECTEUR = "Lorg/bukkit/util/Vector;", TEXTE = "Ljava/lang/String;", TEXTES = "[" + TEXTE, LISTE = "Ljava/util/List;", TABLE = "Ljava/util/Map;",
            C = "L" + P + "Combat;", S = "L" + P + "PState;", M = "L" + P + "Move;", PLUGIN = "L" + P + "ShinodaMurasama;",
            MONDE = "org/bukkit/World", OBJET = "Lorg/bukkit/inventory/ItemStack;", CLE = "org/bukkit/NamespacedKey",
            CLE_MODELE = "net/kyori/adventure/key/Key", CANAL = "Lorg/bukkit/SoundCategory;", ENVOI = "Lorg/bukkit/command/CommandSender;",
            DEGATS = "Lorg/bukkit/event/entity/EntityDamageEvent;", RECUL = "io/papermc/paper/event/entity/EntityKnockbackEvent",
            FLUIDES = "Lorg/bukkit/FluidCollisionMode;", TRACE = "Lorg/bukkit/util/RayTraceResult;",
            RAYON = "(" + LIEU + VECTEUR + "D" + FLUIDES + "Z)" + TRACE, VISEE = "(" + LIEU + VECTEUR + "D" + FLUIDES + "ZDLjava/util/function/Predicate;)" + TRACE;

    /** Numéro du Juken dans l'ancien moteur ; dans le nouveau, c'est celui du Kenjutsu lourd. */
    private static final int STYLE = 9;
    /** Coups et prix que le second développeur a créés. */
    private static final Pattern DU_CLAN = Pattern.compile("(juken|clan|corbeau)_\\w+");

    /** Le sol sous les pieds ou sous un effet : le Tourbillon Divin n'y change rien, l'ancien moteur les laissait déjà passer. */
    private static final Set<String> SOLS = Set.of("Envol.sol", "Os.sol", "Os.lieu");
    /** Simples questions, posées pour chaque cible : la sphère répond, sans éclat ni son. */
    private static final Set<String> MUETS = Set.of("Combat.degage", "Combat.souffleZone", "Combat.contact");


    private static final AbstractInsnNode[] RIEN = {};

    /** Numéro du Juken : le premier que le nouveau moteur n'emploie pas. */
    int juken;

    public GreffePlugin(Jar clans) { super(clans); }

    @Override
    public String nom() { return "Clans du second développeur (plugin)"; }

    @Override
    List<String> racines() { return List.of("Hakke", "Juken", "Tomoe", "Uchiha", "Pnj"); }

    @Override
    void greffer() {
        int avant = j.erreurs.size();
        FieldNode styles = champ(ouvrir("Weapon"), "NB");
        if (styles == null || !(styles.value instanceof Integer n)) {
            j.erreur("Weapon.NB : nombre de styles introuvable, le Juken n'a pas de numéro");
            return;
        }
        juken = n;
        styles.value = juken + 1;
        numeros();
        arme();
        acces();
        entrees();
        coups();
        defense();
        os();
        commandes();
        rayons();
        etourdissements();
        nouveautes();
        ressources();
        if (j.erreurs.size() == avant) comparer();
        if (j.erreurs.size() == avant) j.fait("Juken : style n° " + juken + " ; accroches des clans posées dans le moteur");
    }

    // ------------------------------------------------------------------ style et objet du Juken

    /** Le 9 du second développeur devient le premier numéro libre, là où il veut dire « Juken » et nulle part ailleurs. */
    private void numeros() {
        FieldNode style = champ(ouvrir("Juken"), "STYLE");
        if (style == null || !Integer.valueOf(STYLE).equals(style.value)) j.erreur("Juken.STYLE : ne vaut plus " + STYLE);
        else style.value = juken;
        numero(ouvrir("Hakke"), "competences", "()V", STYLE, juken, i -> Code.appel(i, P + "Techniques", "style"));
        numero(ouvrir("Hakke"), "sonStyle", "(L" + MONDE + ";" + LIEU + "Lorg/bukkit/Sound;" + CANAL + "FFI)V", STYLE, juken,
                i -> i.getOpcode() == IF_ICMPNE || i.getOpcode() == IF_ICMPEQ);
        numero(ouvrir("Uchiha"), "style", "(" + VIVANT + ")I", STYLE, juken, i -> i.getOpcode() == GOTO || i.getOpcode() == IRETURN);
        // Le serveur ignore un style au-delà du dernier : la limite est écrite en clair dans la lecture des messages.
        numero(ouvrir("Combat"), "onInput", "(" + JOUEUR + "[B)V", juken, juken + 1, i -> i.getOpcode() == IF_ICMPGE);
    }

    private void numero(ClassNode c, String nom, String desc, int de, int vers, Predicate<AbstractInsnNode> puis) {
        List<AbstractInsnNode> l = Code.chercher(methode(c, nom, desc), i -> i.getOpcode() == BIPUSH && ((IntInsnNode) i).operand == de && puis.test(Code.suivante(i)));
        if (compte(court(c) + "." + nom + ", numéro de style " + de, l.size(), 1)) ((IntInsnNode) l.getFirst()).operand = vers;
    }

    private void arme() {
        ClassNode vieille = ancienne("Weapon"), arme = ouvrir("Weapon");
        for (String nom : List.of("TAG_JUKEN", "MODEL_JUKEN")) {
            FieldNode f = champ(vieille, nom);
            if (f == null || champ(arme, nom) != null) j.erreur("Weapon." + nom + " : " + (f == null ? "absent du jar des clans" : "déjà dans le moteur"));
            else arme.fields.add(f);
        }
        for (String[] m : new String[][] {{"isJuken", "(" + OBJET + ")Z"}, {"holdingJuken", "(" + VIVANT + ")Z"}, {"createJuken", "()" + OBJET}}) {
            reprendre(vieille, arme, m[0], m[1]);
        }
        fin(arme, "<clinit>", "()V", new LdcInsnNode("shinoda_murasama"), new LdcInsnNode("juken"),
                new MethodInsnNode(INVOKESTATIC, CLE_MODELE, "key", "(" + TEXTE + TEXTE + ")L" + CLE_MODELE + ";", true),
                new FieldInsnNode(PUTSTATIC, arme.name, "MODEL_JUKEN", "L" + CLE_MODELE + ";"),
                new FieldInsnNode(GETSTATIC, arme.name, "NOMS", TEXTES), new IntInsnNode(BIPUSH, juken + 1),
                Code.statique("java/util/Arrays", "copyOf", "([Ljava/lang/Object;I)[Ljava/lang/Object;"), new TypeInsnNode(CHECKCAST, TEXTES),
                new InsnNode(DUP), new IntInsnNode(BIPUSH, juken), new LdcInsnNode("Juken"), new InsnNode(AASTORE),
                new FieldInsnNode(PUTSTATIC, arme.name, "NOMS", TEXTES));
        fin(arme, "init", "(" + PLUGIN + ")V", new TypeInsnNode(NEW, CLE), new InsnNode(DUP), new LdcInsnNode("shinodamurasama"),
                new LdcInsnNode("juken"), new MethodInsnNode(INVOKESPECIAL, CLE, "<init>", "(" + TEXTE + TEXTE + ")V", false),
                new FieldInsnNode(PUTSTATIC, arme.name, "TAG_JUKEN", "L" + CLE + ";"));
        tete(arme, methode(arme, "modele", "(I)" + OBJET), IF_ICMPNE, Code.suite(Code.entier(0), new IntInsnNode(BIPUSH, juken)),
                Code.suite(clan("Juken.modele", "()" + OBJET), new InsnNode(ARETURN)));
        si(arme, "styleParNom", "(" + TEXTE + ")I", l(Code.objet(0), clan("Juken.nom", "(" + TEXTE + ")Z")),
                new IntInsnNode(BIPUSH, juken), new InsnNode(IRETURN));
    }

    /** Ce que les classes des clans lisent dans le moteur et que son développeur a gardé pour lui, ou supprimé. */
    private void acces() {
        ClassNode combat = ouvrir("Combat");
        ouvert(combat, "anim", "(" + VIVANT + TEXTE + "FFFZFF)V");
        ouvert(combat, "ascensionSuite", "(" + VIVANT + S + ")I");
        ouvert(combat, "dosDe", "(" + VIVANT + VIVANT + ")" + LIEU);
        FieldNode f = champ(combat, "jutsuRecu");
        if (f == null) j.erreur("Combat.jutsuRecu : champ introuvable");
        else f.access &= ~ACC_PRIVATE;
        reprendre(ancienne("Combat"), combat, "pitchJutsu", "(" + VIVANT + ")F");
    }

    private void ouvert(ClassNode c, String nom, String desc) {
        methode(c, nom, desc).access &= ~ACC_PRIVATE;
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
            // Un appel réservé aux méthodes privées ne vaut plus pour une méthode ouverte.
            if (i.getOpcode() == INVOKESPECIAL && Code.appel(i, c.name, nom) && ((MethodInsnNode) i).desc.equals(desc)) ((MethodInsnNode) i).setOpcode(INVOKEVIRTUAL);
        }
    }

    // ------------------------------------------------------------------ touches, techniques et coups

    private void entrees() {
        ClassNode c = ouvrir("Combat");
        // Avant la lecture du rapport de réglage, qui partage le numéro de message de la touche tenue.
        si(c, "onInput", "(" + JOUEUR + "[B)V", l(Code.objet(1), Code.objet(2), clan("Uchiha.entree", "(" + JOUEUR + "[B)Z")), new InsnNode(RETURN));
        echange(c, "setStyle", "(" + JOUEUR + "IZ)V", MONDE + ".playSound", l(Code.entier(2)),
                clan("Hakke.sonStyle", "(L" + MONDE + ";" + LIEU + "Lorg/bukkit/Sound;" + CANAL + "FFI)V"));
        si(c, "clicGauche", "(" + VIVANT + S + "I)V", l(Code.objet(0), Code.objet(1), Code.objet(2), Code.entier(3),
                clan("Juken.inputX", "(" + C + VIVANT + S + "I)Z")), new InsnNode(RETURN));
        si(c, "lanceR", "(" + VIVANT + S + "I)V", l(Code.objet(0), Code.objet(1), Code.objet(2), clan("Juken.fireY", "(" + C + VIVANT + S + ")Z")),
                new InsnNode(RETURN));
        // L'objet du Juken est fait des bandes de combat : là où le moteur demande « des poings ? », demander d'abord « le Juken ? ».
        si(c, "breakerOf", "(" + VIVANT + ")" + TEXTE, tientLeJuken(), Code.objet(0), clan("Hakke.charge", "(" + VIVANT + ")" + TEXTE), new InsnNode(ARETURN));
        si(c, "blackFlashOf", "(" + VIVANT + ")" + TEXTE, tientLeJuken(), new LdcInsnNode("bf_juken"), new InsnNode(ARETURN));
        si(c, "taijutsu", "(" + VIVANT + ")Z", tientLeJuken(), new InsnNode(ICONST_0), new InsnNode(IRETURN));
        for (String ou : List.of("Hakke.arrete", "Uchiha.technique")) {   // chacune se pose tout en haut : la première jouée vient en dernier
            si(c, "technique", "(" + JOUEUR + S + TEXTE + ")V", l(Code.objet(0), Code.objet(1), Code.objet(2), Code.objet(3),
                    clan(ou, "(" + C + JOUEUR + S + TEXTE + ")Z")), new InsnNode(RETURN));
        }
        echange(c, "<clinit>", "()V", P + "Chaines.sprintR", RIEN, clan("Juken.courses", "(" + TABLE + ")" + TABLE));
        echange(c, "<clinit>", "()V", P + "Chaines.rKind", RIEN, clan("Juken.lourds", "(" + TABLE + ")" + TABLE));
        fin(ouvrir("Move"), "<clinit>", "()V", clan("Juken.coups", "()V"), clan("Uchiha.coups", "()V"));
        fin(ouvrir("Techniques"), "<clinit>", "()V", clan("Hakke.competences", "()V"), clan("Uchiha.competences", "()V"));
    }

    private static AbstractInsnNode[] tientLeJuken() { return l(Code.objet(0), Code.statique(P + "Weapon", "holdingJuken", "(" + VIVANT + ")Z")); }

    private void coups() {
        ClassNode c = ouvrir("Combat");
        // Un coup critique devant un tomoe complet devient celui des corbeaux, juste avant d'être retenu et payé.
        MethodNode m = methode(c, "start", "(" + VIVANT + S + M + TEXTE + "F)V");
        List<AbstractInsnNode> l = Code.chercher(m, i -> Code.champ(i, PUTFIELD, P + "PState", "move"));
        if (compte("Combat.start, coup retenu", l.size(), 1)) {
            m.instructions.insertBefore(Code.precedente(Code.precedente(l.getFirst())), Code.suite(Code.objet(3), Code.objet(0), Code.objet(1), Code.objet(2),
                    clan("Tomoe.remplace", "(" + M + C + VIVANT + S + ")" + M), new VarInsnNode(ASTORE, 3)));
        }
        echange(c, "start", "(" + VIVANT + S + M + TEXTE + "F)V", c.name + ".anim", RIEN, clan("Tomoe.anim", "(" + C + VIVANT + TEXTE + "FFFZFF)V"));

        m = methode(c, "tickMove", "(" + VIVANT + S + ")V");
        l = Code.chercher(m, i -> Code.appel(i, P + "Arts", "tick"));
        if (compte("Combat.tickMove, suivi des jutsus", l.size(), 1)) {
            int coup = ((VarInsnNode) Code.precedente(l.getFirst())).var;
            m.instructions.insert(l.getFirst(), Code.suite(Code.objet(0), Code.objet(1), Code.objet(2), Code.objet(coup),
                    clan("Uchiha.pas", "(" + C + VIVANT + S + M + ")V")));
        }
        echange(c, "tickFighter", "(" + VIVANT + S + ")V", c.name + ".tickMove", RIEN, clan("Tomoe.avance", "(" + C + VIVANT + S + ")V"));
        debut(c, "tickFighter", "(" + VIVANT + S + ")V", Code.objet(0), Code.objet(1), Code.objet(2), clan("Uchiha.tick", "(" + C + VIVANT + S + ")V"),
                Code.objet(0), Code.objet(1), Code.objet(2), clan("Hakke.tick", "(" + C + VIVANT + S + ")V"));

        // Les bandes du Juken annoncent leurs coups au mod comme les poings.
        m = methode(c, "annonceSuite", "(" + JOUEUR + S + ")V");
        l = Code.chercher(m, i -> Code.appel(i, P + "Weapon", "holdingFists"));
        if (l.isEmpty()) j.erreur("Combat.annonceSuite : ne regarde plus les poings");
        else m.instructions.set(l.getFirst(), clan("Juken.anticipe", "(" + VIVANT + ")Z"));
        echange(c, "annonceSuite", "(" + JOUEUR + S + ")V", P + "Proto.suite", l(Code.objet(1)),
                clan("Tomoe.suite", "(" + TEXTE + "F" + M + M + M + "Z" + JOUEUR + ")[B"));

        si(c, "ascension", "(" + M + ")Z", l(Code.objet(0), clan("Juken.ascension", "(" + M + ")Z")), new InsnNode(ICONST_1), new InsnNode(IRETURN));
        si(c, "jutsu", "(" + M + ")Z", l(Code.objet(0), clan("Uchiha.jutsu", "(" + M + ")Z")), new InsnNode(ICONST_1), new InsnNode(IRETURN));
        si(c, "finSignes", "(" + M + ")I", l(Code.objet(0), clan("Uchiha.jutsu", "(" + M + ")Z")), Code.objet(0), clan("Uchiha.signes", "(" + M + ")I"),
                new InsnNode(IRETURN));

        String touche = "(" + VIVANT + S + M + "I)V";
        echange(c, "doHits", touche, c.name + ".stun", l(Code.objet(1), Code.objet(3), Code.entier(4)), clan("Pnj.stun", "(" + C + VIVANT + "IZ" + VIVANT + M + "I)V"));
        echange(c, "doHits", touche, P + "Chaines.son", 2, RIEN, clan("Juken.son", "(L" + MONDE + ";" + LIEU + TEXTE + CANAL + "FF" + M + ")V"));
        si(c, "doHits", touche, l(Code.objet(0), Code.objet(1), Code.objet(2), Code.objet(3), Code.entier(4),
                clan("Uchiha.frappe", "(" + C + VIVANT + S + M + "I)Z")), new InsnNode(RETURN));
    }

    // ------------------------------------------------------------------ esquive, garde, dégâts

    private void defense() {
        ClassNode c = ouvrir("Combat");
        String esquive = "(" + VIVANT + S + "IZ)V";
        echange(c, "dodge", esquive, c.name + ".anim", RIEN, clan("Tomoe.animEsquive", "(" + C + VIVANT + TEXTE + "FFFZ)V"));
        MethodNode m = methode(c, "dodge", esquive);
        List<AbstractInsnNode> l = Code.chercher(m, i -> Code.appel(i, c.name, "vfx") && Code.chercher(m, x -> Code.chaine(x, "esquive_trainee")).size() == 1);
        if (compte("Combat.dodge, traînée", l.size(), 1)) {
            echange(c, "dodge", esquive, c.name + ".vfx", l(Code.objet(1)), clan("Tomoe.trainee", "(" + TEXTE + LIEU + "FFFFI" + VIVANT + ")V"));
        }
        l = Code.chercher(m, i -> i.getOpcode() == RETURN);
        if (l.isEmpty()) j.erreur("Combat.dodge : aucune sortie");
        for (AbstractInsnNode sortie : l) m.instructions.insertBefore(sortie, Code.suite(finEsquive()));
        List<AbstractInsnNode> bloquee = new ArrayList<>(List.of(finEsquive()));
        bloquee.add(new InsnNode(RETURN));
        si(c, "dodge", esquive, l(Code.objet(0), Code.objet(1), Code.entier(4), clan("Tomoe.bloque", "(" + C + VIVANT + "Z)Z")), bloquee.toArray(RIEN));

        garde(c, clan("Hakke.captif", "(" + C + VIVANT + ")Z"), Code.objet(0), Code.objet(1));
        garde(c, clan("Uchiha.captif", "(" + VIVANT + ")Z"), Code.objet(1));
        si(c, "freeze", "(" + VIVANT + "I)V", intouchable(), new InsnNode(RETURN));
        si(c, "stun", "(" + VIVANT + "IZ)V", l(Code.objet(0), clan("Uchiha.jutsuEnCours", "(" + C + ")Z")), new InsnNode(RETURN));
        si(c, "stun", "(" + VIVANT + "IZ)V", intouchable(), new InsnNode(RETURN));
        si(c, "stunned", "(" + VIVANT + ")Z", l(Code.objet(1), clan("Uchiha.captif", "(" + VIVANT + ")Z")), new InsnNode(ICONST_1), new InsnNode(IRETURN));
        debut(c, "release", "(" + JOUEUR + S + ")V", Code.objet(1), clan("Hakke.oublier", "(" + VIVANT + ")V"));
        debut(c, "cleanup", "(" + JOUEUR + ")V", Code.objet(1), clan("Hakke.oublier", "(" + VIVANT + ")V"),
                Code.objet(1), clan("Uchiha.adieu", "(" + VIVANT + ")V"));
        si(c, "onDamage", "(" + DEGATS + ")V", l(Code.objet(0), Code.objet(1), clan("Hakke.pare", "(" + C + DEGATS + ")Z")), new InsnNode(RETURN));
        debut(c, "onDamage", "(" + DEGATS + ")V", Code.objet(0), Code.objet(1), clan("Uchiha.avantDegats", "(" + C + DEGATS + ")V"));
        si(c, "onKnockback", "(L" + RECUL + ";)V", l(Code.objet(0), Code.objet(1), new MethodInsnNode(INVOKEVIRTUAL, RECUL, "getEntity", "()Lorg/bukkit/entity/Entity;", false),
                        clan("Hakke.ancree", "(" + C + "Lorg/bukkit/entity/Entity;)Z")),
                Code.objet(1), new InsnNode(ICONST_1), new MethodInsnNode(INVOKEVIRTUAL, RECUL, "setCancelled", "(Z)V", false), new InsnNode(RETURN));
    }

    private AbstractInsnNode[] finEsquive() {
        return l(Code.objet(0), Code.objet(1), Code.objet(2), clan("Tomoe.esquive", "(" + C + VIVANT + S + ")V"));
    }

    private AbstractInsnNode[] intouchable() { return l(Code.objet(0), Code.objet(1), clan("Hakke.intouchable", "(" + C + VIVANT + ")Z")); }

    /** Un prisonnier ne lève pas sa garde, mais la baisse toujours : {@code leve & captif}, sans second saut. */
    private void garde(ClassNode c, MethodInsnNode captif, AbstractInsnNode... qui) {
        List<AbstractInsnNode> test = new ArrayList<>(List.of(qui));
        test.addAll(List.of(captif, Code.entier(3), new InsnNode(IAND)));
        si(c, "guard", "(" + VIVANT + S + "Z)V", test.toArray(RIEN), new InsnNode(RETURN));
    }

    /** Portée, cibles, son et impact d'un coup de Juken. */
    private void os() {
        ClassNode c = ouvrir("Os");
        si(c, "part", "(" + VIVANT + M + "I)V", l(Code.objet(1), clan("Juken.est", "(" + M + ")Z")),
                Code.objet(0), Code.objet(1), Code.entier(2), clan("Juken.part", "(" + VIVANT + M + "I)V"), new InsnNode(RETURN));
        si(c, "cibles", "(" + C + VIVANT + LIEU + VECTEUR + M + "I)" + LISTE, l(Code.objet(0), Code.objet(1), Code.objet(4), clan("Hakke.regle", "(" + C + VIVANT + M + ")Z")),
                Code.objet(0), Code.objet(1), Code.objet(4), Code.entier(5), clan("Hakke.cibles", "(" + C + VIVANT + M + "I)" + LISTE), new InsnNode(ARETURN));
        si(c, "impact", "(" + C + VIVANT + "FFIZZZ" + M + ")V", l(Code.objet(8), clan("Juken.est", "(" + M + ")Z")), Code.objet(0), Code.objet(1), new VarInsnNode(FLOAD, 2),
                Code.entier(4), Code.objet(8), clan("Juken.impact", "(" + C + VIVANT + "FI" + M + ")V"), new InsnNode(RETURN));
    }

    private void commandes() {
        ClassNode c = ouvrir("ShinodaMurasama");
        fin(c, "loadSettings", "()V", Code.objet(0), clan("Hakke.couts", "(" + PLUGIN + ")V"), Code.objet(0), clan("Uchiha.couts", "(" + PLUGIN + ")V"));
        String commande = "(" + ENVOI + "Lorg/bukkit/command/Command;" + TEXTE + TEXTES + ")Z";
        debut(c, "onCommand", commande, Code.objet(4), clan("Juken.args", "(" + TEXTES + ")" + TEXTES), new VarInsnNode(ASTORE, 4));
        si(c, "onCommand", commande, l(Code.objet(0), Code.objet(1), Code.objet(4), clan("Tomoe.commande", "(" + PLUGIN + ENVOI + TEXTES + ")Z")),
                new InsnNode(ICONST_1), new InsnNode(IRETURN));
        MethodNode m = methode(c, "onTabComplete", "(" + ENVOI + "Lorg/bukkit/command/Command;" + TEXTE + TEXTES + ")" + LISTE);
        List<AbstractInsnNode> l = Code.chercher(m, i -> i.getOpcode() == ARETURN);
        if (l.isEmpty()) j.erreur("ShinodaMurasama.onTabComplete : ne rend plus de liste");
        String completion = "(" + LISTE + TEXTES + ")" + LISTE;
        for (AbstractInsnNode i : l) m.instructions.insertBefore(i, Code.suite(Code.objet(4), clan("Juken.completion", completion), Code.objet(4), clan("Tomoe.completion", completion)));
        int n = 0;
        for (MethodNode x : c.methods) for (AbstractInsnNode i : x.instructions) if (i instanceof LdcInsnNode t && t.cst instanceof String s) {
            String avec = s.replace("shikotsumyaku|", "shikotsumyaku|juken|").replace("shikotsumyaku [joueur]", "shikotsumyaku|juken [joueur]");
            if (!avec.equals(s)) n++;
            t.cst = avec;
        }
        if (n == 0) j.alerte("aide de la commande : le Juken n'y est pas nommé, le texte a changé");
    }

    // ------------------------------------------------------------------ Tourbillon Divin

    /**
     * Un trait lancé dans une sphère s'arrête à son bord. Tous les rayons du moteur passent par elle, y compris ceux des
     * techniques que le second développeur n'a jamais vues ; seuls les calculs de sol gardent celui du jeu.
     */
    private void rayons() {
        int n = 0;
        for (String nom : jar.classes()) {
            String court = nom.substring(nom.lastIndexOf('/') + 1);
            if (!nom.startsWith(P) || greffee(court)
                    || !new String(jar.entrees.get(nom + ".class"), StandardCharsets.ISO_8859_1).contains("rayTrace")) continue;
            ClassNode c = ouvrir(court);
            for (MethodNode m : c.methods) {
                String ou = court + "." + m.name;
                if (SOLS.contains(ou)) continue;
                String par = ou.equals("Combat.chemin") ? "Hakke.rayonSol" : MUETS.contains(ou) ? "Hakke.rayonMuet" : "Hakke.rayon";
                n += passer(m, MONDE + ".rayTraceBlocks", RIEN, clan(par, "(L" + MONDE + ";" + RAYON.substring(1)));
                n += passer(m, MONDE + ".rayTrace", RIEN, clan("Hakke.visee", "(L" + MONDE + ";" + VISEE.substring(1)));
                List<AbstractInsnNode> bruts = Code.chercher(m, i -> i instanceof MethodInsnNode a && a.owner.equals(MONDE) && a.name.startsWith("rayTrace"));
                if (!bruts.isEmpty()) j.erreur(ou + " : rayon d'une forme inconnue, le Tourbillon Divin ne l'arrêterait pas : " + ((MethodInsnNode) bruts.getFirst()).desc);
            }
        }
        for (String sol : SOLS) if (Code.methode(ouvrir(sol.substring(0, sol.indexOf('.'))), sol.substring(sol.indexOf('.') + 1)) == null) j.alerte(sol + " : calcul de sol disparu");
        for (String muet : MUETS) if (Code.methode(ouvrir("Combat"), muet.substring(muet.indexOf('.') + 1)) == null) j.erreur(muet + " : introuvable, la sphère y sonnerait à chaque question");
        j.info(n + " rayons du moteur passent par le Tourbillon Divin");

        // Un trajet entre deux points : la sphère d'abord, puis les murs du moteur.
        ClassNode arts = ouvrir("Arts"), combat = ouvrir("Combat");
        String trajet = "(" + LIEU + VECTEUR + ")Z";
        MethodNode coupe = methode(arts, "coupe", trajet);
        if (Code.methode(arts, "mure") != null) j.erreur("Arts.mure : déjà dans le moteur");
        else {
            MethodNode mure = new MethodNode(coupe.access, "mure", trajet, null, null);
            coupe.accept(mure);
            arts.methods.add(mure);
            coupe.instructions.clear();
            coupe.tryCatchBlocks.clear();
            coupe.localVariables = null;
            coupe.instructions.add(Code.suite(Code.objet(0), Code.objet(1), Code.statique(arts.name, "mure", trajet), new InsnNode(IRETURN)));
            si(arts, "coupe", trajet, l(Code.objet(0), Code.objet(1), clan("Hakke.coupe", trajet)), new InsnNode(ICONST_1), new InsnNode(IRETURN));
        }
        for (String nom : List.of("degage", "souffleZone")) {
            MethodNode m = Code.methode(combat, nom);
            if (m != null) compte("Combat." + nom + ", trajet", passer(m, arts.name + ".coupe", RIEN, clan("Hakke.masque", trajet)), 1);
        }
        debut(combat, "chemin", "(" + LIEU + VECTEUR + "DZ)" + LISTE, Code.objet(0), clan("Hakke.part", "(" + LIEU + ")V"));
    }

    // ------------------------------------------------------------------ étourdissements

    /**
     * Règle du second développeur : un jutsu de nature blesse et repousse, il n'étourdit pas. Elle reste où il l'avait posée,
     * et ne touche pas aux techniques nouvelles du moteur, équilibrées avec leur étourdissement.
     */
    private void etourdissements() {
        String court = "(" + C + VIVANT + "I)V", long_ = "(" + C + VIVANT + "IZ)V";
        for (String nom : List.of("astre 1", "etau 1", "eclats 1", "jugement 2", "dards 1")) {
            String[] t = nom.split(" ");
            sansEtourdir(ouvrir("Arts"), "Arts." + t[0], m -> m.name.matches("lambda\\$" + t[0] + "\\$\\d+"), "etourdit", "Uchiha.sansEtourdir", court, Integer.parseInt(t[1]));
        }
        ClassNode combat = ouvrir("Combat");
        sansEtourdir(combat, "Combat.foudroie", m -> m.name.equals("foudroie"), "etourdit", "Uchiha.sansEtourdir", court, 1);
        sansEtourdir(combat, "Combat.rayonRaiton", m -> m.name.equals("rayonRaiton"), "stun", "Uchiha.sansEtourdir", long_, 1);
        sansEtourdir(combat, "Combat.eclateOrbe", m -> m.name.matches("lambda\\$eclateOrbe\\$\\d+"), "stun", "Uchiha.sansEtourdir", long_, 1);
        for (String nom : List.of("lanceAiguilles", "lanceColosse", "lanceSteles")) effet(nom, "etourdit", "Uchiha.sansEtourdir", court);
        effet("lanceMachoire", "stun", "Uchiha.sansEtourdir", long_);
        effet("lanceCloche", "stun", "Uchiha.retient", long_);   // la cloche garde sa prise, à sa façon
    }

    /** L'effet qu'une méthode de Combat lance est une classe sans nom, dont le numéro change à chaque livraison. */
    private void effet(String lanceur, String de, String vers, String desc) {
        int n = 0;
        for (String nom : jar.classes()) {
            if (!nom.startsWith(P + "Combat$")) continue;
            ClassNode c = jar.classe(nom);
            if (!lanceur.equals(c.outerMethod)) continue;
            for (MethodNode m : ouvrir(nom.substring(P.length())).methods) n += passer(m, P + "Combat." + de, RIEN, clan(vers, desc));
        }
        compte("Combat." + lanceur + ", étourdissement", n, 1);
    }

    private void sansEtourdir(ClassNode c, String ou, Predicate<MethodNode> lesquelles, String de, String vers, String desc, int attendu) {
        int n = 0;
        for (MethodNode m : c.methods) if (lesquelles.test(m)) n += passer(m, P + "Combat." + de, RIEN, clan(vers, desc));
        compte(ou + ", étourdissement", n, attendu);
    }

    // ------------------------------------------------------------------ ce que les clans ignorent du nouveau moteur

    private void nouveautes() {
        // Un Uchiha a ses propres signes : le moteur ne reconnaît que les cinq natures et le Kaminari.
        si(ouvrir("Envol"), "jutsu", "(" + TEXTE + ")Z", l(Code.objet(0), new LdcInsnNode("clan_"),
                new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "startsWith", "(" + TEXTE + ")Z", false)), new InsnNode(ICONST_1), new InsnNode(IRETURN));

        // L'œil doit nommer le Kenjutsu lourd quand un adversaire d'essai le porte ; c'est aussi un Kenjutsu, donc avant lui.
        MethodNode style = methode(ouvrir("Uchiha"), "style", "(" + VIVANT + ")I");
        List<AbstractInsnNode> l = Code.chercher(style, i -> Code.appel(i, P + "Weapon", "holdingKen"));
        if (compte("Uchiha.style, Kenjutsu", l.size(), 1)) {
            avant(ouvrir("Uchiha"), style, Code.precedente(l.getFirst()), Code.suite(Code.objet(0), Code.statique(P + "Weapon", "holdingLourd", "(" + VIVANT + ")Z")),
                    Code.suite(new IntInsnNode(BIPUSH, STYLE), new InsnNode(IRETURN)));
        }

        // Le Kaminari est une foudre : la sphère le dissipe comme le Raiton.
        MethodNode retient = methode(ouvrir("Hakke"), "retient", "(" + C + VIVANT + S + ")V");
        l = Code.chercher(retient, i -> Code.champ(i, GETFIELD, P + "Move", "id"));
        if (compte("Hakke.retient, nature du jutsu", l.size(), 1)) {
            retient.instructions.insert(l.getFirst(), Code.suite(new LdcInsnNode("kaminari_"), new LdcInsnNode("raiton_"),
                    new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "replace", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)" + TEXTE, false)));
        }

        // Le Sharingan accélère les coups qu'il connaît. Une technique née depuis déplace le lanceur ou sa cible à chaque pas :
        // jouée deux fois plus vite, elle irait deux fois plus loin. Elle garde son rythme.
        Set<String> neuves = techniques(jar);
        neuves.removeAll(techniques(clans));
        neuves.removeIf(t -> DU_CLAN.matcher(t).matches());
        if (!neuves.isEmpty()) {
            si(ouvrir("Tomoe"), "style", "(" + M + ")Z", parmi(neuves), new InsnNode(ICONST_0), new InsnNode(IRETURN));
            j.info(neuves.size() + " techniques que l'ancien moteur n'avait pas gardent leur rythme sous le Sharingan");
        }
    }

    private static AbstractInsnNode[] parmi(Iterable<String> ids) {
        MethodInsnNode colle = new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "concat", "(" + TEXTE + ")" + TEXTE, false);
        return l(new LdcInsnNode(" " + String.join(" ", ids) + " "), new LdcInsnNode(" "), Code.objet(0), new FieldInsnNode(GETFIELD, P + "Move", "id", TEXTE), colle,
                new LdcInsnNode(" "), colle.clone(null), new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z", false));
    }

    /** Les techniques de l'arbre, d'après la classe qui les range. */
    private static Set<String> techniques(Jar jar) {
        Set<String> l = new TreeSet<>();
        for (AbstractInsnNode i : Code.chercher(Code.methode(jar.classe(P + "Techniques"), "<clinit>"), i -> i instanceof LdcInsnNode)) {
            if (((LdcInsnNode) i).cst instanceof String s && s.matches("[a-z0-9]+_[a-z0-9_]+")) l.add(s);
        }
        return l;
    }

    // ------------------------------------------------------------------ rien d'oublié

    /**
     * Tout ce que l'ancien moteur demandait aux clans, le nouveau doit le demander aussi : si le second développeur ajoute une
     * accroche dans une prochaine livraison, elle se voit ici.
     */
    private void comparer() {
        Map<String, Integer> avant = new TreeMap<>(), apres = new TreeMap<>();
        for (String n : clans.classes()) if (n.startsWith(P) && !greffee(n.substring(P.length()))) appels(clans.classe(n), avant);
        for (String n : jar.classes()) if (n.startsWith(P) && !greffee(n.substring(P.length()))) appels(lue(n.substring(P.length())), apres);
        int erreurs = j.erreurs.size();
        avant.forEach((appel, n) -> {
            int la = apres.getOrDefault(appel, 0), voulu = appel.matches("Hakke\\.(rayon|visee).*") ? 1 : n;   // les rayons suivent les effets du moteur
            if (la < voulu) j.erreur(appel + " : appelé " + n + " fois par l'ancien moteur, " + la + " par le nouveau ; accroche à ajouter à la greffe");
        });
        if (j.erreurs.size() == erreurs) j.info(avant.values().stream().mapToInt(n -> n).sum() + " appels de l'ancien moteur vers les clans, tous retrouvés dans le nouveau");
    }

    private void appels(ClassNode c, Map<String, Integer> l) {
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
            if (!(i instanceof MethodInsnNode a) || !a.owner.startsWith(P)) continue;
            String classe = a.owner.substring(P.length());
            // « Weapon.holdingJuken » est aussi une question du second développeur, posée hors de ses classes.
            if (greffee(classe) || a.name.endsWith("Juken") && !a.owner.equals(c.name)) l.merge(classe + "." + a.name, 1, Integer::sum);
        }
    }

    // ------------------------------------------------------------------ ressources

    private void ressources() {
        for (String nom : copierRessources(n -> !n.startsWith("META-INF/") && !n.equals("plugin.yml") && !n.equals("config.yml"))) {
            j.info(nom + " : différent dans les deux livraisons, celui du moteur est gardé");
        }
        String descripteur = jar.texte("plugin.yml"), avec = descripteur.replace("<style|points|", "<style|tomoe <1-3>|cauchemar|points|");
        if (descripteur.equals(avec)) j.alerte("plugin.yml : l'usage de la commande a changé, tomoe et cauchemar n'y sont pas");
        jar.texte("plugin.yml", avec);
        jar.texte("config.yml", prix(clans.texte("config.yml"), jar.texte("config.yml")));
    }

    /** Ajoute au moteur les prix des techniques des clans, tels qu'ils sont écrits, commentaires compris. */
    String prix(String vieux, String neuf) {
        Set<String> manquent = cles("", new Yaml().load(vieux));
        manquent.removeAll(cles("", new Yaml().load(neuf)));
        String bloc = "energie.cout.";
        List<String> lignes = new ArrayList<>();
        for (String l : vieux.split("\\R")) {
            String cle = l.strip().split(":")[0];
            if (DU_CLAN.matcher(cle).matches() && manquent.remove(bloc + cle)) lignes.add(l);
        }
        if (!manquent.isEmpty()) j.alerte("réglages de l'ancien moteur que le nouveau n'a pas : " + manquent);
        if (lignes.isEmpty()) return neuf;
        List<String> l = new ArrayList<>(Arrays.asList(neuf.split("\\R", -1)));
        int i = l.indexOf("energie:");
        while (i >= 0 && i < l.size() && !l.get(i).matches("  cout:\\s*")) i++;
        if (i < 0 || i >= l.size()) {
            j.erreur("config.yml : bloc energie.cout introuvable, les techniques des clans seraient gratuites");
            return neuf;
        }
        do i++; while (i < l.size() && l.get(i).startsWith("    "));
        l.addAll(i, lignes);
        String avec = String.join("\n", l);
        Set<String> voulu = cles("", new Yaml().load(neuf));
        lignes.forEach(x -> voulu.add(bloc + x.strip().split(":")[0]));
        if (!voulu.equals(cles("", new Yaml().load(avec)))) j.erreur("config.yml : les prix des clans ne sont pas tombés au bon endroit");
        else j.fait(lignes.size() + " prix de techniques des clans ajoutés à config.yml");
        return avec;
    }

    /** Tous les chemins d'un réglage à l'autre, feuilles seulement. */
    private static Set<String> cles(String debut, Object o) {
        Set<String> l = new TreeSet<>();
        if (o instanceof Map<?, ?> m) m.forEach((k, v) -> l.addAll(cles(debut.isEmpty() ? "" + k : debut + "." + k, v)));
        else l.add(debut);
        return l;
    }

    // ------------------------------------------------------------------ outils

    private static AbstractInsnNode[] l(AbstractInsnNode... l) { return l; }

    private static FieldNode champ(ClassNode c, String nom) {
        return c.fields.stream().filter(f -> f.name.equals(nom)).findFirst().orElse(null);
    }

    private boolean greffee(String classe) { return racines().contains(classe.split("\\$")[0]); }

    /** Appel d'une méthode des clans, à condition qu'elle existe encore sous cette forme dans leur livraison. */
    private MethodInsnNode clan(String ou, String desc) {
        String classe = ou.substring(0, ou.indexOf('.')), nom = ou.substring(classe.length() + 1);
        boolean la = ouvrir(classe).methods.stream().anyMatch(m -> m.name.equals(nom) && m.desc.equals(desc) && (m.access & (ACC_STATIC | ACC_PRIVATE)) == ACC_STATIC);
        String manque = ou + desc + " : absente du jar des clans";
        if (!la && !j.erreurs.contains(manque)) j.erreur(manque);
        return Code.statique(P + classe, nom, desc);
    }

    /** Copie une méthode de l'ancien moteur, avec les lambdas qu'elle emploie. */
    private void reprendre(ClassNode de, ClassNode vers, String nom, String desc) {
        MethodNode m = methode(de, nom, desc);
        if (vers.methods.stream().anyMatch(x -> x.name.equals(nom) && x.desc.equals(desc))) {
            j.erreur(court(vers) + "." + nom + " : déjà dans le moteur");
            return;
        }
        vers.methods.add(m);
        for (AbstractInsnNode i : m.instructions) if (i instanceof InvokeDynamicInsnNode d) {
            for (Object o : d.bsmArgs) if (o instanceof Handle h && h.getOwner().equals(de.name) && h.getName().startsWith("lambda$")) reprendre(de, vers, h.getName(), h.getDesc());
        }
    }

    private void si(ClassNode c, String nom, String desc, AbstractInsnNode[] test, AbstractInsnNode... sortie) {
        tete(c, methode(c, nom, desc), Code.suite(test), Code.suite(sortie));
    }

    private void debut(ClassNode c, String nom, String desc, AbstractInsnNode... l) { methode(c, nom, desc).instructions.insert(Code.suite(l)); }

    /** À la fin d'une méthode qui n'a qu'une sortie. */
    private void fin(ClassNode c, String nom, String desc, AbstractInsnNode... l) {
        MethodNode m = methode(c, nom, desc);
        List<AbstractInsnNode> sorties = Code.chercher(m, i -> i.getOpcode() == RETURN);
        if (compte(court(c) + "." + nom + ", sortie", sorties.size(), 1)) m.instructions.insertBefore(sorties.getFirst(), Code.suite(l));
    }

    private void echange(ClassNode c, String nom, String desc, String de, AbstractInsnNode[] ajout, MethodInsnNode par) { echange(c, nom, desc, de, 1, ajout, par); }

    private void echange(ClassNode c, String nom, String desc, String de, int attendu, AbstractInsnNode[] ajout, MethodInsnNode par) {
        compte(court(c) + "." + nom + ", " + de.substring(de.lastIndexOf('/') + 1), passer(methode(c, nom, desc), de, ajout, par), attendu);
    }

    /**
     * Fait passer les appels à {@code de} par la méthode statique {@code par}, qui reçoit l'objet appelé, ses arguments, puis
     * {@code ajout}. Un appel dont les arguments ne vont pas (une autre méthode du même nom) est laissé.
     */
    private static int passer(MethodNode m, String de, AbstractInsnNode[] ajout, MethodInsnNode par) {
        String classe = de.substring(0, de.indexOf('.')), nom = de.substring(classe.length() + 1);
        int n = 0;
        for (AbstractInsnNode i : m.instructions.toArray()) {
            if (!Code.appel(i, classe, nom)) continue;
            MethodInsnNode a = (MethodInsnNode) i;
            String recu = "(" + (a.getOpcode() == INVOKESTATIC ? "" : "L" + classe + ";") + a.desc.substring(1, a.desc.indexOf(')'));
            boolean convient = ajout.length == 0 ? par.desc.equals(recu + a.desc.substring(a.desc.indexOf(')'))) : par.desc.startsWith(recu)
                    && par.desc.length() - par.desc.indexOf(')') == a.desc.length() - a.desc.indexOf(')');
            if (!convient) continue;
            for (AbstractInsnNode x : ajout) m.instructions.insertBefore(a, x.clone(null));
            m.instructions.set(a, par.clone(null));
            n++;
        }
        return n;
    }
}
