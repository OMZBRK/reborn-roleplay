package fr.reborn.outil.combat;

import fr.reborn.combat.client.Disponibles;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

/**
 * Défauts prouvés du mod, corrigés sans ses sources (liste et raisons : docs/technique/INTEGRATION_COMBAT.md). Chaque
 * correctif est indépendant : si le développeur l'a fait de son côté, l'outil le reconnaît au code nouveau et le dit ; s'il
 * ne reconnaît rien, il alerte.
 */
final class CorrectifsClient implements Etape, Opcodes {

    private static final String VIVANT = "net/minecraft/world/entity/LivingEntity";

    @Override
    public String nom() { return "Correctifs du mod client"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        ClassNode client = jar.classe(Noms.C + "MurasamaClient");
        if (client == null) {
            j.erreur("classe d'entrée du client introuvable");
            return;
        }
        vueHorsCombat(client, j);
        rechargeTousStyles(client, j);
        touches(client, j);
        jar.ranger(client);
        toucheCitee(jar, j);
        posesLibres(jar, j);
        rapport(jar, j);
        telechargement(jar, j);
        atlas(jar, j);
    }

    /** ThirdPerson.tick recevait toujours vrai : lui passer « un style est actif », calculé juste avant. */
    private void vueHorsCombat(ClassNode c, Journal j) {
        for (AbstractInsnNode i : Code.chercher(Code.methode(c, "tick"), x -> Code.appel(x, Noms.C + "ThirdPerson", "tick"))) {
            AbstractInsnNode vrai = Code.precedente(i);
            AbstractInsnNode v = vrai;
            while (v != null && v.getOpcode() != ISTORE) v = Code.precedente(v);
            if (vrai.getOpcode() == ICONST_1 && v instanceof VarInsnNode actif) {
                Code.methode(c, "tick").instructions.set(vrai, Code.entier(actif.var));
                j.fait("3e personne forcée seulement en style de combat");
                return;
            }
        }
        j.alerte("3e personne forcée : point d'accroche absent (déjà corrigé ?)");
    }

    /** La recharge ne partait qu'en style Poings ; le chakra est maintenant celui de Reborn, utile à tous les styles. */
    private void rechargeTousStyles(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "tick");
        for (AbstractInsnNode i : Code.chercher(m, x -> Code.champ(x, GETSTATIC, Noms.C + "Styles", "local"))) {
            AbstractInsnNode trois = Code.suivante(i), saut = trois == null ? null : Code.suivante(trois);
            if (trois != null && trois.getOpcode() == ICONST_3 && saut instanceof JumpInsnNode s && s.getOpcode() == IF_ICMPNE) {
                m.instructions.remove(trois);
                s.setOpcode(IFEQ);
                j.fait("recharge du chakra envoyée dans tous les styles");
                return;
            }
        }
        // Le développeur l'écrit lui-même : « keyCharge.isDown() && Styles.local != 0 ». Le vérifier, pas le supposer.
        for (AbstractInsnNode i : Code.chercher(m, x -> Code.champ(x, GETSTATIC, Noms.C + "MurasamaClient", "keyCharge"))) {
            AbstractInsnNode appui = Code.suivante(i), non = Code.suivante(appui), local = Code.suivante(non), aucun = Code.suivante(local);
            if (Code.appel(appui, null, "isDown") && non.getOpcode() == IFEQ && Code.champ(local, GETSTATIC, Noms.C + "Styles", "local")
                    && (aucun.getOpcode() == IFEQ || aucun.getOpcode() == ICONST_0 && Code.suivante(aucun).getOpcode() == IF_ICMPEQ)) {
                j.fait("recharge du chakra dans tous les styles : déjà corrigé par le développeur");
                return;
            }
        }
        j.alerte("recharge du chakra : point d'accroche absent (déjà corrigé ?)");
    }

    private void touches(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "onInitializeClient");
        int n = 0;
        for (Touches t : Touches.values()) {
            for (AbstractInsnNode cle : Code.chercher(m, x -> Code.chaine(x, Touches.PREFIXE + t.cle))) {
                AbstractInsnNode code = Code.suivante(Code.suivante(cle));
                int op = code.getOpcode();
                if (op == BIPUSH || op == SIPUSH || op >= ICONST_0 && op <= ICONST_5) {
                    m.instructions.set(code, new IntInsnNode(BIPUSH, t.code));
                    n++;
                }
            }
        }
        if (n == Touches.values().length) j.fait(n + " touches par défaut posées");
        else j.alerte(n + " touches posées sur " + Touches.values().length);
    }

    /** Les phrases qui citent la touche de combat, « (touche L) » ou « (L) », montrent celle du joueur, relue à l'affichage. */
    private void toucheCitee(Jar jar, Journal j) {
        int n = 0;
        for (String nom : List.of("MurasamaClient", "EcranVue")) {
            ClassNode c = jar.classe(Noms.C + nom);
            if (c == null) continue;
            int ici = 0;
            for (MethodNode m : c.methods) {
                for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof LdcInsnNode l && l.cst instanceof String s && Disponibles.citeTouche(s))) {
                    m.instructions.insert(i, Code.suite(
                            new FieldInsnNode(GETSTATIC, Noms.C + "MurasamaClient", "keyCombat", "Lnet/minecraft/client/KeyMapping;"),
                            new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/client/KeyMapping", "getTranslatedKeyMessage",
                                    "()Lnet/minecraft/network/chat/Component;", false),
                            new MethodInsnNode(INVOKEINTERFACE, "net/minecraft/network/chat/Component", "getString", "()Ljava/lang/String;", true),
                            Code.statique(RoueDesStyles.DISPONIBLES, "touche", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;")));
                    ici++;
                }
            }
            if (ici > 0) jar.ranger(c);
            n += ici;
        }
        if (n > 0) j.fait("touche de combat relue dans " + n + " phrases");
        else j.alerte("touche de combat citée : aucune phrase reconnue (déjà corrigé ?)");
    }

    /**
     * Hors combat, la pose « libre » écrasait emotes, démarches et postures de tous les joueurs affichés. Une seule reste :
     * la recharge du chakra, qui se fait aussi sans style. Elle part de la garde des poings, les poses libres étant tierces.
     */
    private void posesLibres(Jar jar, Journal j) {
        String anim = Noms.C + "Anim", etat = anim + "$State";
        ClassNode c = jar.classe(anim), s = jar.classe(etat);
        MethodNode m = Code.methode(c, "libreOk"), nom = Code.methode(c, "libreName");
        if (m == null || !m.desc.equals("(L" + VIVANT + ";)Z")) {
            j.alerte("poses libres : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        FieldNode action = s == null ? null : s.fields.stream().filter(f -> f.name.equals("action")).findFirst().orElse(null);
        boolean etats = c.fields.stream().anyMatch(f -> f.name.equals("STATES") && f.desc.equals("Ljava/util/Map;"));
        if (action == null || !etats || nom == null || !nom.desc.endsWith(")Ljava/lang/String;")) {
            Code.corps(m, new InsnNode(ICONST_0), new InsnNode(IRETURN));
            j.alerte("animation de recharge sans style : point d'accroche absent, elle ne se verra qu'avec un style");
        } else {
            Code.corps(m, new FieldInsnNode(GETSTATIC, anim, "STATES", "Ljava/util/Map;"), Code.objet(0),
                    new MethodInsnNode(INVOKEVIRTUAL, VIVANT, "getId", "()I", false),
                    Code.statique("java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;"),
                    new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", true),
                    new TypeInsnNode(CHECKCAST, etat), Code.statique(anim, "reborn$recharge", "(L" + etat + ";)Z"), new InsnNode(IRETURN));
            Code.corps(nom, new LdcInsnNode("poing/repos"), new InsnNode(ARETURN));
            c.methods.add(recharge(etat, action));
        }
        jar.ranger(c);
        j.fait("aucune pose du mod sur un joueur hors combat, sauf la recharge du chakra");
    }

    /** {@code etat != null && etat.action != null && etat.action.name.startsWith("poing/chakra_")}. */
    private static MethodNode recharge(String etat, FieldNode action) {
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "reborn$recharge", "(L" + etat + ";)Z", null, null);
        LabelNode non = new LabelNode();
        String clip = org.objectweb.asm.Type.getType(action.desc).getInternalName();
        m.instructions.add(Code.suite(Code.objet(0), new JumpInsnNode(IFNULL, non),
                Code.objet(0), new FieldInsnNode(GETFIELD, etat, action.name, action.desc), new JumpInsnNode(IFNULL, non),
                Code.objet(0), new FieldInsnNode(GETFIELD, etat, action.name, action.desc),
                new FieldInsnNode(GETFIELD, clip, "name", "Ljava/lang/String;"), new LdcInsnNode("poing/chakra_"),
                new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z", false), new InsnNode(IRETURN),
                non, new FrameNode(F_SAME, 0, null, 0, null), new InsnNode(ICONST_0), new InsnNode(IRETURN)));
        return m;
    }

    /** Le serveur pouvait demander versions, mods et journaux du joueur sans son accord. */
    private void rapport(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "Rapport");
        MethodNode m = Code.methode(c, "envoyer");
        if (m == null || !m.desc.endsWith(")V")) {
            j.alerte("rapport de diagnostic : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        Code.siFauxRetour(m, Code.suite(new LdcInsnNode("reborn.combat.rapport"),
                Code.statique("java/lang/Boolean", "getBoolean", "(Ljava/lang/String;)Z")));
        jar.ranger(c);
        j.fait("rapport de diagnostic coupé (accord du joueur : -Dreborn.combat.rapport=true)");
    }

    /** Les données sont dans le jar : ni téléchargement de secours, ni fouille des dossiers personnels. */
    private void telechargement(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "efn/EfSource");
        MethodNode d = Code.methode(c, "download"), s = Code.methode(c, "searchDirs");
        if (d == null || s == null) {
            j.alerte("téléchargeur : point d'accroche absent (déjà retiré ?)");
            return;
        }
        Code.corps(d, new InsnNode(ACONST_NULL), new InsnNode(ARETURN));
        Code.corps(s, new MethodInsnNode(INVOKESTATIC, "java/util/List", "of", "()Ljava/util/List;", true), new InsnNode(ARETURN));
        jar.ranger(c);
        j.fait("téléchargement de secours et fouille des dossiers retirés");
    }

    /** Le pack généré copiait tous les dossiers item et particle dans les atlas de Minecraft (128 Mo) : garder l'utile. */
    private void atlas(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "efn/EfnAssets");
        MethodNode copie = null;
        if (c != null) for (MethodNode m : c.methods) {
            if (m.name.startsWith("lambda$copy$") && !Code.chercher(m, x -> Code.appel(x, "java/nio/file/Files", "write")).isEmpty()) copie = m;
        }
        if (copie == null) {
            j.alerte("atlas de particules : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        int chemin = -1, local = (copie.access & ACC_STATIC) != 0 ? 0 : 1;
        for (var t : org.objectweb.asm.Type.getArgumentTypes(copie.desc)) {
            if (t.getDescriptor().equals("Ljava/lang/String;")) chemin = local;
            local += t.getSize();
        }
        Code.siFauxRetour(copie, Code.suite(Code.objet(chemin),
                Code.statique(c.name, "reborn$utile", "(Ljava/lang/String;)Z")));
        c.methods.add(utile());
        jar.ranger(c);
        j.fait("atlas : seules les images utilisées sont copiées");
    }

    /** {@code !(item ou particle) || hf_murasama || nf_claw || murasama_cut_}. */
    private MethodNode utile() {
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "reborn$utile", "(Ljava/lang/String;)Z", null, null);
        LabelNode oui = new LabelNode(), trier = new LabelNode();
        InsnList l = m.instructions;
        for (String dossier : List.of("assets/efn/textures/item/", "assets/efn/textures/particle/")) {
            l.add(contient("startsWith", dossier));
            l.add(new JumpInsnNode(IFNE, trier));
        }
        l.add(oui);
        l.add(new FrameNode(F_SAME, 0, null, 0, null));
        l.add(new InsnNode(ICONST_1));
        l.add(new InsnNode(IRETURN));
        l.add(trier);
        l.add(new FrameNode(F_SAME, 0, null, 0, null));
        for (String garde : List.of("/hf_murasama", "/nf_claw", "/murasama_cut_")) {
            l.add(contient("contains", garde));
            l.add(new JumpInsnNode(IFNE, oui));
        }
        l.add(new InsnNode(ICONST_0));
        l.add(new InsnNode(IRETURN));
        return m;
    }

    private InsnList contient(String methode, String s) {
        return Code.suite(Code.objet(0), new LdcInsnNode(s), new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", methode,
                methode.equals("contains") ? "(Ljava/lang/CharSequence;)Z" : "(Ljava/lang/String;)Z", false));
    }
}
