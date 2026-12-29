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

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Défauts prouvés du mod, corrigés sans ses sources (liste et raisons : docs/technique/INTEGRATION_COMBAT.md). Chaque
 * correctif est indépendant : si le développeur l'a fait de son côté, l'outil le reconnaît au code nouveau et le dit ; s'il
 * ne reconnaît rien, il alerte.
 */
final class CorrectifsClient implements Etape, Opcodes {

    private static final String VIVANT = "net/minecraft/world/entity/LivingEntity", MINECRAFT = "net/minecraft/client/Minecraft";
    private static final String ASSETS = "assets/" + Noms.ESPACE + "/", FEU = "textures/vfx/feu.png", EPEE = "textures/item/brise_ecume.png",
            STYLES = Noms.C + "Styles";
    /** Liste d'un effet lourd → combien à la fois chez un joueur. Assez pour un vrai combat de groupe, 5 au plus (ICONST). */
    private static final Map<String, Integer> EFFETS = new TreeMap<>(Map.of("Deferlante.TS", 3, "Cataracte.KS", 3, "DragonEau.TOUS", 3, "PrisonEau.PS", 4,
            "Dome.DS", 4, "SphereNoire.SPHERES", 3, "SpiraleNoire.LS", 2, "Panthere.BETES", 2));
    /** Tranches de la vague du Tsunami, large de 13 blocs ; et portée, en blocs, des effets plein écran de l'arrêt du monde. */
    private static final int TRANCHES = 72, TRANCHES_REBORN = 40, VOILE = 32;

    @Override
    public String nom() { return "Correctifs du mod client"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws IOException {
        ClassNode client = jar.classe(Noms.C + "MurasamaClient");
        if (client == null) {
            j.erreur("classe d'entrée du client introuvable");
            return;
        }
        vueHorsCombat(client, j);
        rechargeTousStyles(client, j);
        touches(client, j);
        feu(client, jar, j);
        jar.ranger(client);
        toucheCitee(jar, j);
        posesLibres(jar, j);
        byakugan(jar, j);
        signes(jar, j);
        epee(jar, j);
        effetsLourds(jar, j);
        rapport(jar, j);
        telechargement(jar, j);
        barres(jar, j);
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
     * Plusieurs techniques débloquées d'un coup (connexion, changement de personnage ou de clan) : le mod les rangeait une à une
     * dans la barre en croyant ne pas posséder les autres, et n'en gardait qu'une. Elles sont maintenant toutes connues d'abord.
     */
    private void barres(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "Techniques");
        MethodNode m = Code.methode(c, "lireArbre");
        String ens = "java/util/Set", connues = "DEBLOQUEES";
        List<AbstractInsnNode> tours = Code.chercher(m, i -> Code.appel(i, ens, "iterator")),
                sues = Code.chercher(m, i -> Code.champ(i, GETSTATIC, Noms.C + "Techniques", connues) && Code.appel(Code.suivante(Code.suivante(i)), ens, "contains"));
        if (tours.size() != 1 || sues.size() != 1) {
            j.alerte("barres : arrivée de plusieurs techniques à la fois non reconnue (déjà corrigé ?)");
            return;
        }
        m.instructions.insertBefore(tours.getFirst(), Code.suite(new FieldInsnNode(GETSTATIC, c.name, connues, "L" + ens + ";"),
                Code.statique(RoueDesStyles.DISPONIBLES, "nouvelles", "(L" + ens + ";L" + ens + ";)L" + ens + ";")));
        // La boucle ne reçoit plus que des nouvelles : la question « déjà connue ? » répond non.
        AbstractInsnNode connue = Code.suivante(Code.suivante(sues.getFirst()));
        m.instructions.insertBefore(connue, new InsnNode(POP2));
        m.instructions.set(connue, new InsnNode(ICONST_0));
        jar.ranger(c);
        j.fait("barres gardées quand plusieurs techniques arrivent ensemble");
    }

    /**
     * Hors combat, la pose « libre » écrasait emotes, démarches et postures de tous les joueurs affichés. Deux restent : la
     * recharge du chakra, qui se fait aussi sans style, et la réaction au coup reçu, sur quelqu'un debout (ni à terre, ni dans
     * l'eau, ni en selle : la condition du développeur). Elles partent de la garde des poings, les poses libres étant tierces.
     * Sabre au fourreau, le joueur est en style : il garde les poses libres du développeur, sans quoi il marcherait en garde de
     * poings ; et sans pose du tout, le sabre à la ceinture ne se dessine plus.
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
            j.alerte("recharge et réaction au coup sans style : point d'accroche absent, elles ne se verront qu'avec un style");
        } else {
            m.name = "reborn$debout";
            MethodNode ok = new MethodNode(m.access, "libreOk", m.desc, null, null);
            ok.instructions.add(Code.suite(new FieldInsnNode(GETSTATIC, anim, "STATES", "Ljava/util/Map;"), Code.objet(0),
                    new MethodInsnNode(INVOKEVIRTUAL, VIVANT, "getId", "()I", false),
                    Code.statique("java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;"),
                    new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", true),
                    new TypeInsnNode(CHECKCAST, etat), Code.objet(0),
                    Code.statique(anim, "reborn$permise", "(L" + etat + ";L" + VIVANT + ";)Z"), new InsnNode(IRETURN)));
            boolean fourreau = Code.methode(jar.classe(STYLES), "rangee") != null && nom.desc.equals("(L" + VIVANT + ";L" + etat + ";F)Ljava/lang/String;");
            if (fourreau) c.methods.add(auFourreau(anim, nom));
            else {
                Code.corps(nom, new LdcInsnNode("poing/repos"), new InsnNode(ARETURN));
                j.alerte("sabre au fourreau : point d'accroche absent, le joueur y garde la pose de garde");
            }
            c.methods.add(ok);
            c.methods.add(permise(anim, etat, action, fourreau));
        }
        jar.ranger(c);
        j.fait("aucune pose du mod sur un joueur hors combat, sauf la recharge du chakra et la réaction au coup reçu");
    }

    /** {@code libreName} : la pose libre du développeur si le sabre est au fourreau, sinon la garde des poings. */
    private static MethodNode auFourreau(String anim, MethodNode nom) {
        MethodNode m = new MethodNode(nom.access, nom.name, nom.desc, null, null);
        nom.name = "reborn$libre";
        LabelNode non = new LabelNode();
        m.instructions.add(Code.suite(Code.objet(0), Code.statique(STYLES, "rangee", "(L" + VIVANT + ";)Z"), new JumpInsnNode(IFEQ, non),
                Code.objet(0), Code.objet(1), new VarInsnNode(FLOAD, 2), Code.statique(anim, nom.name, nom.desc), new InsnNode(ARETURN),
                non, new FrameNode(F_SAME, 0, null, 0, null), new LdcInsnNode("poing/repos"), new InsnNode(ARETURN)));
        return m;
    }

    /**
     * {@code etat != null && etat.action != null && (nom.startsWith("poing/chakra_") || nom.startsWith("poing/touche_") &&
     * reborn$debout(joueur)) || Styles.rangee(joueur) && reborn$debout(joueur)}, où {@code nom} est celui de l'action en cours.
     */
    private static MethodNode permise(String anim, String etat, FieldNode action, boolean fourreau) {
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "reborn$permise", "(L" + etat + ";L" + VIVANT + ";)Z", null, null);
        LabelNode non = new LabelNode(), touche = new LabelNode();
        m.instructions.add(Code.suite(Code.objet(0), new JumpInsnNode(IFNULL, non),
                Code.objet(0), new FieldInsnNode(GETFIELD, etat, action.name, action.desc), new JumpInsnNode(IFNULL, non)));
        m.instructions.add(commence(etat, action, "poing/chakra_"));
        m.instructions.add(Code.suite(new JumpInsnNode(IFEQ, touche), new InsnNode(ICONST_1), new InsnNode(IRETURN),
                touche, new FrameNode(F_SAME, 0, null, 0, null)));
        m.instructions.add(commence(etat, action, "poing/touche_"));
        m.instructions.add(Code.suite(new JumpInsnNode(IFEQ, non), Code.objet(1),
                Code.statique(anim, "reborn$debout", "(L" + VIVANT + ";)Z"), new InsnNode(IRETURN),
                non, new FrameNode(F_SAME, 0, null, 0, null)));
        if (fourreau) {
            LabelNode range = new LabelNode();
            m.instructions.add(Code.suite(Code.objet(1), Code.statique(STYLES, "rangee", "(L" + VIVANT + ";)Z"), new JumpInsnNode(IFEQ, range),
                    Code.objet(1), Code.statique(anim, "reborn$debout", "(L" + VIVANT + ";)Z"), new InsnNode(IRETURN),
                    range, new FrameNode(F_SAME, 0, null, 0, null)));
        }
        m.instructions.add(Code.suite(new InsnNode(ICONST_0), new InsnNode(IRETURN)));
        return m;
    }

    private static InsnList commence(String etat, FieldNode action, String debut) {
        return Code.suite(Code.objet(0), new FieldInsnNode(GETFIELD, etat, action.name, action.desc),
                new FieldInsnNode(GETFIELD, org.objectweb.asm.Type.getType(action.desc).getInternalName(), "name", "Ljava/lang/String;"),
                new LdcInsnNode(debut), new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z", false));
    }

    /**
     * Un seul Byakugan, celui de Reborn (touche O) : ni éclat plein écran, ni yeux posés sur le visage quand on prend le Juken.
     * {@code Byakugan.ecran} reste : elle dessine aussi la vue du Sharingan et celle du Royaume. Le son est coupé avec
     * {@code sounds.json} ({@link DescripteursClient}).
     */
    private void byakugan(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "Byakugan"), o = jar.classe(Noms.C + "OeilJuken");
        if (c == null && o == null) {
            j.alerte("second Byakugan du Juken : classes absentes, la greffe des clans n'est pas passée");
            return;
        }
        MethodNode ecran = Code.methode(c, "ecran"), peau = Code.methode(o, "peau");
        List<AbstractInsnNode> eveils = Code.chercher(ecran, x -> Code.appel(x, Noms.C + "Byakugan", "eveil"));
        if (eveils.size() != 1 || !((MethodInsnNode) eveils.getFirst()).desc.equals("()V") || peau == null || !peau.desc.endsWith(")V")) {
            j.alerte("second Byakugan du Juken : point d'accroche absent (déjà retiré ?)");
            return;
        }
        ecran.instructions.remove(eveils.getFirst());
        Code.corps(peau, new InsnNode(RETURN));
        jar.ranger(c);
        jar.ranger(o);
        // Plus rien ne les dessine : les images partent avec.
        jar.entrees.keySet().removeIf(n -> n.startsWith(ASSETS + "textures/gui/byakugan/") || n.startsWith(ASSETS + "textures/entity/oeil_juken/"));
        j.fait("Juken : ni éclat plein écran, ni yeux du développeur, le Byakugan est celui de Reborn");
    }

    /**
     * L'image du feu simulé (2048 x 6144) se décodait en pleine action au premier effet : l'image se figeait plusieurs
     * secondes. Elle est réduite de moitié, ses coordonnées étant relatives, et chargée au premier tick, pendant le démarrage ;
     * Minecraft la recharge ensuite avec les autres, en arrière-plan.
     */
    private void feu(ClassNode client, Jar jar, Journal j) throws IOException {
        byte[] image = jar.entrees.get(ASSETS + FEU);
        if (image == null) return;   // livraison d'avant le feu simulé
        if (Dessins.largeur(image) >= 2048) {
            byte[] r = Dessins.moitie(image);
            jar.entrees.put(ASSETS + FEU, r);
            j.fait("feu.png réduite de moitié : " + image.length / 1024 + " Ko, puis " + r.length / 1024 + " Ko");
        } else j.fait("feu.png : déjà allégée par le développeur");
        MethodNode tick = Code.methode(client, "tick");
        if (tick == null || !tick.desc.equals("(L" + MINECRAFT + ";)V") || (tick.access & ACC_STATIC) == 0) {
            j.alerte("feu.png : point d'accroche absent, elle se charge au premier effet (image figée un instant)");
            return;
        }
        client.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "reborn$feu", "Z", null, null));
        MethodNode m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "reborn$prechauffer", tick.desc, null, null);
        LabelNode fait = new LabelNode();
        m.instructions.add(Code.suite(new FieldInsnNode(GETSTATIC, client.name, "reborn$feu", "Z"), new JumpInsnNode(IFNE, fait),
                new InsnNode(ICONST_1), new FieldInsnNode(PUTSTATIC, client.name, "reborn$feu", "Z"), Code.objet(0),
                new MethodInsnNode(INVOKEVIRTUAL, MINECRAFT, "getTextureManager", "()Lnet/minecraft/client/renderer/texture/TextureManager;", false),
                new LdcInsnNode(Noms.ESPACE), new LdcInsnNode(FEU), Code.statique("net/minecraft/resources/Identifier", "fromNamespaceAndPath",
                        "(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/Identifier;"),
                new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/client/renderer/texture/TextureManager", "getTexture",
                        "(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/AbstractTexture;", false),
                new InsnNode(POP), fait, new FrameNode(F_SAME, 0, null, 0, null), new InsnNode(RETURN)));
        client.methods.add(m);
        tick.instructions.insert(Code.suite(Code.objet(0), Code.statique(client.name, m.name, m.desc)));
        j.fait("feu.png chargée au démarrage, plus au premier effet");
    }

    /** Pas d'écriture chinoise ou japonaise au sol ni sur les icônes (règle du projet) : nos signes à la place. */
    private void signes(Jar jar, Journal j) throws IOException {
        String chemin = ASSETS + "shaders/core/poing.fsh", s = jar.texte(chemin);
        if (s != null && s.contains("GLYPHES")) {
            int debut = s.indexOf("const uint GLYPHES["), fin = s.indexOf("float trigramme(", Math.max(0, debut));
            String r = debut < 0 || fin < 0 ? s : s.substring(0, debut) + Dessins.SIGNE + s.substring(fin);
            if (r.contains("GLYPHES") || !s.substring(debut, fin).contains("float glyphe(int k, vec2 q)")) {
                j.alerte("champ des 64 Poings : code changé, des caractères chinois restent au sol");
            } else {
                jar.texte(chemin, r);
                j.fait("champ des 64 Poings : huit ronds de huit points à la place des caractères");
            }
        } else j.alerte("champ des 64 Poings : caractères introuvables dans poing.fsh (déjà retirés, ou greffe des clans absente ?)");
        int n = 0;
        for (String suffixe : List.of("", "_p")) {
            String icone = ASSETS + "textures/gui/technique/juken_64" + suffixe + ".png";
            if (!jar.a(icone)) continue;
            jar.entrees.put(icone, Dessins.champDes64(Dessins.largeur(jar.entrees.get(icone))));
            n++;
        }
        if (n > 0) j.fait(n + " icônes des 64 Poings redessinées sans caractères");
        else j.alerte("icônes des 64 Poings absentes : elles portaient des caractères, vérifier leur nouveau nom");
    }

    /** L'épée lourde a une texture de 1024 x 1024 pour un seul objet, rangée dans l'atlas de tous les blocs et objets. */
    private void epee(Jar jar, Journal j) throws IOException {
        byte[] image = jar.entrees.get(ASSETS + EPEE);
        if (image == null) j.alerte("épée lourde : image introuvable");
        else if (Dessins.largeur(image) < 1024) j.fait("épée lourde : déjà allégée par le développeur");
        else {
            jar.entrees.put(ASSETS + EPEE, Dessins.moitieObjet(image));
            j.fait("épée lourde : image réduite de moitié, trois quarts de mémoire en moins");
        }
    }

    /**
     * Aucun effet n'avait de limite : chaque Tsunami ou chaque dragon de plus redessine des milliers de faces par image. Au-delà
     * du nombre donné, le plus ancien s'arrête chez ce joueur ; dégâts et déplacements viennent du serveur, qui ne change pas.
     */
    private void effetsLourds(Jar jar, Journal j) {
        int poses = 0;
        for (var e : EFFETS.entrySet()) {
            String[] ou = e.getKey().split("\\.");
            ClassNode c = jar.classe(Noms.C + ou[0]);
            int ici = 0;
            if (c != null) for (MethodNode m : c.methods) for (AbstractInsnNode i : Code.chercher(m, x -> Code.champ(x, GETSTATIC, c.name, ou[1]))) {
                AbstractInsnNode effet = Code.suivante(i), ajout = effet == null ? null : Code.suivante(effet);
                if (effet == null || effet.getOpcode() != ALOAD || !Code.appel(ajout, "java/util/List", "add")) continue;
                m.instructions.insertBefore(ajout, new InsnNode(ICONST_0 + e.getValue()));
                m.instructions.set(ajout, Code.statique(RoueDesStyles.DISPONIBLES, "ajouter", "(Ljava/util/List;Ljava/lang/Object;I)Z"));
                ici++;
            }
            if (ici == 0) j.alerte("nombre d'effets : " + e.getKey() + " introuvable, il reste sans limite");
            else {
                jar.ranger(c);
                poses++;
            }
        }
        if (poses > 0) j.fait(poses + " effets lourds limités en nombre à l'écran");
        ClassNode vague = jar.classe(Noms.C + "Deferlante"), arret = jar.classe(Noms.C + "ArretMonde");
        List<AbstractInsnNode> tranches = Code.chercher(Code.methode(vague, "tsunami"), x -> x instanceof IntInsnNode n && n.operand == TRANCHES);
        if (tranches.size() == 1) {
            ((IntInsnNode) tranches.getFirst()).operand = TRANCHES_REBORN;
            jar.ranger(vague);
            j.fait("Tsunami : la vague se dessine en " + TRANCHES_REBORN + " tranches au lieu de " + TRANCHES);
        } else j.alerte("Tsunami : découpe de la vague introuvable, il reste l'effet le plus lourd");
        List<AbstractInsnNode> portee = Code.chercher(Code.methode(arret, "pres"), x -> x instanceof LdcInsnNode l && l.cst instanceof Double d && d == 48 * 48);
        if (portee.size() == 1) {
            ((LdcInsnNode) portee.getFirst()).cst = (double) VOILE * VOILE;
            jar.ranger(arret);
            j.fait("arrêt du monde : l'image ne change que pour qui est à moins de " + VOILE + " blocs, au lieu de 48");
        } else j.alerte("arrêt du monde : portée de l'effet plein écran introuvable");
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
