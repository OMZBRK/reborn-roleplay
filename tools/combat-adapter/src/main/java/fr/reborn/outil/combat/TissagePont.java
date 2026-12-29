package fr.reborn.outil.combat;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Branche le moteur sur ShinobiCore : ses accès au chakra, aux dégâts et au droit d'agir passent par
 * {@code fr.reborn.combat.MoteurReborn} (module minecraft/shinobi/CombatPont). Étape sautée dès que le plugin appelle
 * {@code CombatService} lui-même. Ici un point d'accroche manquant est une erreur : un combat à moitié branché ne se
 * livre pas.
 */
final class TissagePont implements Etape, Opcodes {

    private static final String PONT = Noms.P + "MoteurReborn", COMBAT = Noms.P + "Combat", ETAT = Noms.P + "PState",
            OS = Noms.P + "Os", RESERVES = Noms.P + "StylesReserves", PRINCIPAL = Noms.P + "RebornCombat",
            SUIVI = "L" + Noms.P + "pont/Suivi;", JOUEUR = "Lorg/bukkit/entity/Player;", VIVANT = "Lorg/bukkit/entity/LivingEntity;",
            HAKKE = Noms.P + "Hakke", UCHIHA = Noms.P + "Uchiha", TOMOE = Noms.P + "Tomoe", ARBRE = Noms.P + "Arbre", BETE = Noms.P + "Bete",
            ARTS = Noms.P + "Arts", LOURD = Noms.P + "Lourd", MOVE = Noms.P + "Move",
            MOTEUR = "L" + COMBAT + ";", ETAT_L = "L" + ETAT + ";", CHAINE = "Ljava/lang/String;", LIEU = "Lorg/bukkit/Location;";
    /**
     * Coups directs du moteur, avec les méthodes d'autres classes qu'il appelle pour eux (os géants du Shikotsumyaku) ;
     * partout ailleurs, des dégâts viennent d'une technique.
     */
    private static final String COUPS = "doHits";
    private static final String CIBLES = "Ljava/util/Collection;";
    /** Dégâts hors de tout geste dont la technique est connue : le pont n'a pas à la deviner. */
    private static final Map<String, String> EFFETS = Map.of(UCHIHA + ".eclate", "clan_uchiha_boule", UCHIHA + ".flamme", "clan_uchiha_boule",
            TOMOE + ".eclate", "corbeau_feu");
    /** Les classes du pont à livrer. Le reste de son jar n'est que patrons de signature. */
    private static final Pattern DU_PONT = Pattern.compile(Noms.P + "(pont/.*|(MoteurReborn|Recharge|StylesReserves|TechniquesReservees)(\\$.*)?)\\.class");

    /**
     * Là où un mort se remarque pendant qu'une technique dure : arts d'eau et de feu, épée lourde, tâches du moteur. Chez Reborn
     * on tombe à terre au lieu de mourir. Restent au moteur : qui se laisse viser ou frapper (on peut achever quelqu'un), et les
     * dégâts reçus.
     */
    private static final Pattern DUREES = Pattern.compile("(" + ARTS + "|" + LOURD + ")(\\$.*)?|" + COMBAT + "(\\$\\d+)?");
    private static final Set<String> VISEES = Set.of("onInput", "degatsMoteur", "visableMoteur", "targets", "dansLeJet", "energie", "onDamage", "onTouche",
            "touche", "reagit", "tickBlade", "arrache");

    private final Jar pont;
    private final Set<String> delegues = new HashSet<>();
    private int corps, coups, nommes, sorts, poussees, cibles, tireurs, regards, regles, debouts, deplacements, replacements, donnees, couts, tours, fins;
    private final Set<String> directs = new TreeSet<>(), autres = new TreeSet<>();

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
        moteur(jar, j);
        questions(jar, j);
        paiements(jar, j);
        principal(jar, j);
        for (String n : jar.classes()) partout(jar, n);
        verifierCompte(j);
        for (var e : pont.entrees.entrySet()) if (DU_PONT.matcher(e.getKey()).matches()) jar.entrees.put(e.getKey(), e.getValue());
        ouvrir(jar, j);
        if (!jar.a(PONT + ".class") || !jar.a(RESERVES + ".class") || !jar.a(Noms.P + "Recharge.class")) {
            j.erreur("MoteurReborn, Recharge ou StylesReserves absent du jar du pont");
        }
        else j.fait("classes du pont ajoutées");
        controler(jar, pont, PONT, j);
        controler(jar, pont, RESERVES, j);
    }

    /**
     * Chaque méthode de cette classe du pont que le moteur appelle existe-t-elle dans son jar, statique, ouverte et de même
     * signature ? Le pont se compile sans le moteur tissé : c'est ici qu'un nom ou un type qui a bougé se voit.
     */
    static void controler(Jar jar, Jar pont, String classe, Journal j) {
        ClassNode c = pont.classe(classe);
        Set<String> appelees = new TreeSet<>();
        for (String n : jar.classes()) {
            if (n.startsWith(classe)) continue;
            for (MethodNode m : jar.classe(n).methods) for (AbstractInsnNode i : m.instructions) {
                if (i instanceof MethodInsnNode a && a.owner.equals(classe)) appelees.add(a.name + a.desc);
            }
        }
        int avant = j.erreurs.size();
        for (String a : appelees) {
            MethodNode m = c == null ? null : c.methods.stream().filter(x -> (x.name + x.desc).equals(a)).findFirst().orElse(null);
            if (m == null) j.erreur("pont : " + court(classe) + "." + a + " absente du jar, ou d'une autre forme");
            else if ((m.access & ACC_STATIC) == 0 || (m.access & ACC_PRIVATE) != 0) j.erreur("pont : " + court(classe) + "." + a + " doit être statique et non privée");
        }
        if (j.erreurs.size() == avant) j.fait(appelees.size() + " méthodes de " + court(classe) + " appelées, toutes dans le jar du pont");
    }

    private static String court(String classe) { return classe.substring(classe.lastIndexOf('/') + 1); }

    /**
     * Le pont se sert de membres privés du moteur (immobilité de la recharge, Sharingan ouvert, retour à la vue…) : ceux qu'il
     * cite s'ouvrent à son paquet. Un membre absent ou d'une autre forme est signalé plus tard, avec toutes les références (Liens).
     */
    private void ouvrir(Jar jar, Journal j) {
        Set<String> cites = new HashSet<>(), ouverts = new TreeSet<>();
        for (String n : pont.classes()) {
            if (jar.a(n + ".class") && !DU_PONT.matcher(n + ".class").matches()) continue;   // un patron
            for (MethodNode m : pont.classe(n).methods) for (AbstractInsnNode i : m.instructions) {
                if (i instanceof MethodInsnNode a) cites.add(a.owner + "." + a.name + a.desc);
                else if (i instanceof FieldInsnNode a) cites.add(a.owner + "." + a.name + a.desc);
                else if (i instanceof InvokeDynamicInsnNode d) for (Object o : d.bsmArgs) {
                    if (o instanceof Handle h) cites.add(h.getOwner() + "." + h.getName() + h.getDesc());
                }
            }
        }
        for (String n : jar.classes()) {
            if (!n.startsWith(Noms.P) || DU_PONT.matcher(n + ".class").matches()) continue;
            ClassNode c = jar.classe(n);
            int avant = ouverts.size();
            for (MethodNode m : c.methods) if ((m.access & ACC_PRIVATE) != 0 && cites.contains(n + "." + m.name + m.desc)) {
                m.access &= ~ACC_PRIVATE;
                ouverts.add(court(n) + "." + m.name);
            }
            for (FieldNode f : c.fields) if ((f.access & ACC_PRIVATE) != 0 && cites.contains(n + "." + f.name + f.desc)) {
                f.access &= ~ACC_PRIVATE;
                ouverts.add(court(n) + "." + f.name);
            }
            if (ouverts.size() > avant) jar.ranger(c);
        }
        j.info("membres du moteur ouverts au pont : " + String.join(", ", ouverts));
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

    private static MethodInsnNode vers(String nom, String desc) { return Code.statique(PONT, nom, desc); }

    /** Change la méthode qui porte exactement ce nom et cette signature. Absente ou d'une autre forme : erreur. */
    private static void dans(Jar jar, Journal j, String classe, String nom, String desc, Consumer<MethodNode> f) {
        ClassNode c = jar.classe(classe);
        MethodNode m = c == null ? null : c.methods.stream().filter(x -> x.name.equals(nom) && x.desc.equals(desc)).findFirst().orElse(null);
        if (m == null) {
            j.erreur(court(classe) + "." + nom + " introuvable, ou d'une autre forme");
            return;
        }
        f.accept(m);
        jar.ranger(c);
    }

    private void moteur(Jar jar, Journal j) {
        ClassNode c = jar.classe(COMBAT);
        for (String m : List.of("onInput", "tick", "tickFighter", "damage", "visable", "stun", "unstun", "setStyle")) {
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
        Code.methode(c, "damage").name = "degatsMoteur";
        Code.methode(c, "visable").name = "visableMoteur";
        Code.methode(c, "tickFighter").name = "tickMoteur";
        Code.siFauxRetour(Code.methode(c, "setStyle"), Code.suite(Code.objet(1), Code.entier(2),
                Code.statique(RESERVES, "permis", "(" + JOUEUR + "I)Z")));
        clicDeMinecraft(Code.methode(c, "onDamage"), j);
        jauge(c, j);
        jar.ranger(c);
        j.fait("droit d'agir, étourdi et recharge branchés");
    }

    /** Ce que le pont décide en tête d'une méthode (faux = on sort), et les deux réponses qu'il reprend. */
    private void questions(Jar jar, Journal j) {
        int avant = j.erreurs.size();
        // Joueur : la réserve commande. PNJ : la jauge d'origine continue.
        dans(jar, j, COMBAT, "energie", "(" + VIVANT + ETAT_L + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), Code.objet(2),
                vers("energie", "(" + VIVANT + ETAT_L + ")Z"))));
        dans(jar, j, COMBAT, "freeze", "(" + VIVANT + "I)V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), vers("geler", "(" + VIVANT + ")Z"))));
        dans(jar, j, UCHIHA, "emprisonne", "(" + MOTEUR + VIVANT + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(0), Code.objet(1),
                vers("enfermer", "(" + MOTEUR + VIVANT + ")Z"))));
        dans(jar, j, UCHIHA, "reveille", "(" + MOTEUR + VIVANT + "Z)V", m -> m.instructions.insert(Code.suite(Code.objet(1),
                vers("liberer", "(" + VIVANT + ")V"))));
        dans(jar, j, UCHIHA, "bascule", "(" + MOTEUR + JOUEUR + ETAT_L + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1),
                new LdcInsnNode("clan_uchiha_sharingan"), vers("autorise", "(" + JOUEUR + CHAINE + ")Z"))));
        dans(jar, j, ARBRE, "debloquer", "(" + JOUEUR + CHAINE + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), Code.objet(2),
                vers("autorise", "(" + JOUEUR + CHAINE + ")Z"))));
        // Avant le choix du personnage, l'arbre envoyé serait celui du compte, vide : le suivant passerait pour des déblocages.
        dans(jar, j, ARBRE, "sync", "(" + JOUEUR + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), vers("arbrePret", "(" + JOUEUR + ")Z"))));
        dans(jar, j, UCHIHA, "observe", "(" + MOTEUR + JOUEUR + ETAT_L + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1),
                vers("observer", "(" + JOUEUR + ")Z"))));
        String copie = UCHIHA + "$Copie";
        dans(jar, j, UCHIHA, "envoie", "(" + MOTEUR + JOUEUR + ETAT_L + "L" + copie + ";)V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), Code.objet(3),
                new FieldInsnNode(GETFIELD, copie, "id", CHAINE), vers("envoyer", "(" + JOUEUR + CHAINE + ")Z"))));
        // Là où le moteur retient la dernière technique vue de quelqu'un : le pont a besoin de savoir de qui.
        dans(jar, j, UCHIHA, "tick", "(" + MOTEUR + VIVANT + ETAT_L + ")V", m -> {
            List<AbstractInsnNode> l = Code.chercher(m, x -> Code.appel(x, UCHIHA, "copiable"));
            if (l.size() == 1) m.instructions.insert(l.getFirst(), Code.suite(Code.objet(1), vers("copiable", "(" + CHAINE + VIVANT + ")" + CHAINE)));
            else j.erreur("Uchiha.tick : " + l.size() + " lecture(s) de la technique copiable au lieu d'une");
        });
        // Une seule endurance : celle de Reborn, que la course dépense aussi.
        dans(jar, j, COMBAT, "paie", "(" + VIVANT + ETAT_L + ")V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(1), Code.objet(2),
                vers("essouffler", "(" + VIVANT + ETAT_L + ")Z"))));
        for (String nom : List.of("englue", "trempe")) {
            dans(jar, j, COMBAT, nom, "(" + VIVANT + "Z)V", m -> Code.siFauxRetour(m, Code.suite(Code.objet(0), Code.entier(1), vers("ralentir", "(" + VIVANT + "Z)Z"))));
        }
        dans(jar, j, ARTS, "prend", "(" + VIVANT + ETAT_L + "L" + MOVE + ";" + VIVANT + "Lorg/bukkit/util/Vector;FI)V", m -> Code.siFauxRetour(m,
                Code.suite(Code.objet(0), Code.objet(1), Code.objet(4), Code.entier(7), vers("prendre", "(L" + ARTS + ";" + VIVANT + VIVANT + "I)Z"))));
        dans(jar, j, ARTS, "libere", "(" + VIVANT + VIVANT + "Ljava/util/UUID;" + LIEU + "DFFI)V", m -> m.instructions.insert(Code.suite(
                Code.objet(2), Code.objet(4), new VarInsnNode(FLOAD, 8), Code.entier(9), vers("relacher", "(" + VIVANT + LIEU + "FI)V"))));
        dans(jar, j, COMBAT, "cleanup", "(" + JOUEUR + ")V", m -> m.instructions.insert(Code.suite(Code.objet(0), Code.objet(1),
                vers("adieu", "(" + MOTEUR + JOUEUR + ")V"))));
        dans(jar, j, TOMOE, "reglage", "(" + JOUEUR + ")I", m -> Code.corps(m, Code.objet(0), vers("tomoe", "(" + JOUEUR + ")I"), new InsnNode(IRETURN)));
        if (j.erreurs.size() == avant) j.fait("gel, ralentissement, prison, genjutsu, copie, Sharingan, déblocage, endurance et départ soumis au pont");
    }

    /** Les techniques de clan et l'aura paient chacune de leur côté, sans passer par {@code technique} : cinq endroits, plus le PNJ. */
    private void paiements(Jar jar, Journal j) {
        int avant = j.erreurs.size();
        dans(jar, j, COMBAT, "technique", "(" + JOUEUR + ETAT_L + CHAINE + ")V", m -> payer("technique", m, j));
        dans(jar, j, COMBAT, "basculeAura", "(" + JOUEUR + ETAT_L + "L" + Noms.P + "Techniques$Tech;)V", m -> payer("basculeAura", m, j));
        for (String nom : List.of("observe", "royaume")) dans(jar, j, UCHIHA, nom, "(" + MOTEUR + JOUEUR + ETAT_L + ")V", m -> payer(nom, m, j));
        dans(jar, j, UCHIHA, "envoie", "(" + MOTEUR + JOUEUR + ETAT_L + "L" + UCHIHA + "$Copie;)V", m -> payer("envoie", m, j));
        if (j.erreurs.size() == avant) j.fait("techniques payées dans la réserve du personnage, copie et genjutsu compris ; un seul message quand le chakra manque");
        avant = j.erreurs.size();
        dans(jar, j, COMBAT, "techniquePnj", "(" + VIVANT + ETAT_L + CHAINE + ")Z", m -> coutPnj("techniquePnj", m, j));
        ClassNode bete = jar.classe(BETE);
        coutPnj("Bete.jutsu", Code.methode(bete, "jutsu"), j);
        if (bete != null) jar.ranger(bete);
        if (j.erreurs.size() == avant) j.fait("coûts ramenés à l'échelle du PNJ d'entraînement");
    }

    /** La lecture unique de la table des coûts dans cette méthode, ou null. */
    private static AbstractInsnNode table(MethodNode m) {
        List<AbstractInsnNode> l = Code.chercher(m, x -> Code.champ(x, GETFIELD, PRINCIPAL, "energieCout"));
        return l.size() == 1 ? l.getFirst() : null;
    }

    /** Là où le coût lu devient un nombre. */
    private static AbstractInsnNode valeur(AbstractInsnNode table) {
        AbstractInsnNode i = table;
        while (i != null && !Code.appel(i, "java/lang/Integer", "intValue")) i = i.getNext();
        return i;
    }

    private static void coutPnj(String ou, MethodNode m, Journal j) {
        AbstractInsnNode valeur = valeur(table(m));
        if (valeur == null) j.erreur(ou + " : coût de la technique introuvable");
        else m.instructions.insert(valeur, vers("coutPnj", "(I)I"));
    }

    /**
     * Coût réel après la lecture de la table, débit de la réserve à la place de la soustraction. Partout le joueur est en case 1
     * et son état en case 2 ; la technique est celle dont le coût vient d'être lu.
     */
    private static void payer(String ou, MethodNode m, Journal j) {
        AbstractInsnNode table = table(m), valeur = valeur(table);
        List<AbstractInsnNode> id = new ArrayList<>(), debits = Code.chercher(m, TissagePont::debit);
        for (AbstractInsnNode i = table == null ? null : Code.suivante(table); i != null && i.getOpcode() != ICONST_0; i = Code.suivante(i)) id.add(i);
        // Le mod prévient déjà le joueur dès l'appui : le texte du serveur ne part que si le mod n'a pas pu savoir.
        List<AbstractInsnNode> refus = Code.chercher(m, x -> x instanceof InvokeDynamicInsnNode d && d.bsmArgs.length > 0
                && String.valueOf(d.bsmArgs[0]).contains("pas assez de chakra"));
        if (valeur == null || debits.size() != 1 || refus.size() != 1 || id.isEmpty() || id.size() > 2) {
            j.erreur(ou + " : coût, débit de la jauge ou refus de chakra introuvable");
            return;
        }
        m.instructions.insert(valeur, Code.suite(Code.objet(1), vers("cout", "(I" + JOUEUR + ")I")));
        m.instructions.insertBefore(debits.getFirst(), Code.suite(Code.objet(1), Code.objet(2)));
        id.forEach(i -> m.instructions.insertBefore(debits.getFirst(), i.clone(null)));
        m.instructions.set(debits.getFirst(), vers("payer", "(FF" + JOUEUR + ETAT_L + CHAINE + ")F"));
        InsnList suite = Code.suite(Code.objet(1), Code.objet(2));
        id.forEach(i -> suite.add(i.clone(null)));
        suite.add(vers("refusChakra", "(" + CHAINE + JOUEUR + ETAT_L + CHAINE + ")" + CHAINE));
        m.instructions.insert(refus.getFirst(), suite);
    }

    /** « energie -= … » : la jauge du moteur débitée. */
    private static boolean debit(AbstractInsnNode i) { return i.getOpcode() == FSUB && Code.champ(Code.suivante(i), PUTFIELD, ETAT, "energie"); }

    /**
     * Le moteur annule le clic de Minecraft d'un joueur en style ou étourdi : les deux premières lectures de
     * {@code dealing}. Une technique de Reborn a la même cause de dégâts et tombait avec ; le pont sait les distinguer. La
     * troisième, avec {@code imparable}, demande si le coup du moteur passe la garde : elle reste.
     */
    private void clicDeMinecraft(MethodNode m, Journal j) {
        List<AbstractInsnNode> l = Code.chercher(m, x -> Code.champ(x, GETFIELD, COMBAT, "dealing"));
        int lues = l.size();
        l.removeIf(i -> {
            AbstractInsnNode suite = i;
            for (int n = 0; n < 3 && suite != null; n++) if (Code.champ(suite = Code.suivante(suite), GETFIELD, COMBAT, "imparable")) return true;
            return false;
        });
        if (l.size() != 2 || lues != 3) {
            j.erreur("techniques de Reborn en style : " + lues + " lecture(s) de dealing trouvée(s), dont " + l.size() + " à tisser, au lieu de 3 et 2");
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
        List<AbstractInsnNode> relu = Code.chercher(reglages, x -> Code.appel(x, PRINCIPAL, "reloadConfig"));
        if (relu.size() != 1) j.erreur("loadSettings : relecture de config.yml introuvable");
        else reglages.instructions.insert(relu.getFirst(), Code.suite(Code.objet(0), vers("defauts", "(L" + PRINCIPAL + ";)V")));
        // Le moteur calcule là la force de chaque technique d'après son rang : la nôtre se pose par-dessus.
        List<AbstractInsnNode> grades = Code.chercher(reglages, x -> Code.appel(x, MOVE, "degatsParGrade"));
        if (grades.size() != 1) j.erreur("loadSettings : " + grades.size() + " calcul(s) de la force par rang au lieu d'un");
        else reglages.instructions.insert(grades.getFirst(), Code.suite(Code.objet(0), vers("forces", "(L" + PRINCIPAL + ";)V")));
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
                    String effet = EFFETS.get(nom + "." + m.name);
                    if (effet != null) m.instructions.insertBefore(a, new LdcInsnNode(effet));
                    boolean auCorps = nom.equals(COMBAT) && m.name.equals("coup"),
                            coup = nom.equals(COMBAT) && m.name.equals(COUPS) || delegues.contains(nom + m.name + m.desc);
                    par = vers(auCorps ? "corps" : coup ? "frapper" : "sort", "(" + MOTEUR + VIVANT + VIVANT + (effet == null ? "F)Z" : "F" + CHAINE + ")Z"));
                    if (auCorps) corps++;
                    else if (coup) coups++;
                    else if (effet != null) nommes++;
                    else sorts++;
                } else if (a.owner.equals(COMBAT) && a.name.equals("visable")) {
                    boolean ruee = nom.equals(HAKKE) && m.name.equals("premier");   // la ruée des 64 Poings ne s'arrête pas sur un corps à terre
                    par = vers(ruee ? "visableDebout" : "visable", "(" + VIVANT + VIVANT + ")Z");
                    if (ruee) debouts++;
                    regles++;
                } else if (a.owner.equals(COMBAT) && a.name.equals("tickFighter")) {
                    par = vers("vivre", "(" + MOTEUR + VIVANT + ETAT_L + ")V");
                    tours++;
                } else if (nom.equals(HAKKE) && m.name.equals("fixe") && a.name.equals("teleport") && a.desc.equals("(" + LIEU + ")Z")) {
                    par = vers("deplacer", "(Lorg/bukkit/entity/Entity;" + LIEU + ")Z");
                    deplacements++;
                } else if (a.name.equals("teleport") && a.desc.equals("(" + LIEU + ")Z")) {
                    par = vers("replacer", "(Lorg/bukkit/entity/Entity;" + LIEU + ")Z");
                    replacements++;
                } else if (a.name.startsWith("teleport") && a.owner.startsWith("org/bukkit/entity/")) {
                    autres.add(court(nom) + "." + m.name);
                } else if (a.name.equals("isDead") && a.desc.equals("()Z") && DUREES.matcher(nom).matches() && !VISEES.contains(m.name)) {
                    par = vers("horsCombat", "(Lorg/bukkit/entity/Entity;)Z");
                    fins++;
                } else if (a.name.equals("setVelocity") && a.desc.equals("(Lorg/bukkit/util/Vector;)V")
                        && a.owner.startsWith("org/bukkit/entity/")) {   // pas PlayerVelocityEvent : un événement n'est pas une entité
                    par = vers("pousser", "(Lorg/bukkit/entity/Entity;Lorg/bukkit/util/Vector;)V");
                    poussees++;
                } else if (a.name.equals("getNearbyLivingEntities")) {
                    boolean regard = nom.equals(UCHIHA) && m.name.equals("vise") && m.desc.equals("(" + JOUEUR + ")" + VIVANT);
                    if (regard) regards++;
                    int tireur = regard ? 0 : tireur(m);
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
            boolean pnj = nom.equals(COMBAT) && m.name.equals("techniquePnj");
            if (!pnj && !Code.chercher(m, TissagePont::debit).isEmpty()) directs.add(court(nom) + "." + m.name);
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
        String s = corps + " coup au corps, " + coups + " frappe(s), " + nommes + " effets nommés, " + sorts + " autres effets de technique, "
                + regles + " choix de cible, " + poussees + " poussées, " + deplacements + " déplacement de cible, " + replacements + " autre(s), " + cibles + " recherches de cibles ("
                + tireurs + " avec le tireur), " + donnees + " accès aux données, " + couts + " envois de coûts, " + tours + " tours de combattant, "
                + fins + " fins de technique sur qui ne combat plus";
        boolean uniques = corps == 1 && nommes == EFFETS.size() && regards == 1 && deplacements == 1 && debouts == 1;
        if (!uniques || coups == 0 || sorts == 0 || regles == 0 || poussees == 0 || tireurs <= regards || donnees == 0 || couts == 0 || tours == 0 || fins == 0) {
            j.erreur("liaison incomplète : " + s + ", " + regards + " regard du Sharingan, " + debouts + " ruée des 64 Poings");
        } else j.fait(s);
        if (!autres.isEmpty()) j.erreur("téléportation d'une autre forme, qui rendrait le joueur intouchable : " + String.join(", ", autres));
        if (!directs.isEmpty()) j.erreur("technique payée dans la jauge du mod, donc gratuite : " + String.join(", ", directs));
    }
}
