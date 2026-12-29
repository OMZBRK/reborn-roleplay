package fr.reborn.outil.combat.fusion;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.outil.combat.Code;
import fr.reborn.outil.combat.Jar;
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
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Côté mod : effets, écrans, sons et animations du Juken, des Uchiha et des tomoe dans le nouveau moteur.
 *
 * <p>Trois numéros du second développeur ont été pris depuis par le moteur, et changent ici d'un bout à l'autre : le style
 * (9 → premier libre), la famille d'icônes (8 → première libre) et les modes du shader (70 à 80 → 100 à 110). Aucun message
 * réseau ne change.
 */
public class GreffeClient extends Greffe {

    private static final String C = "client/", K = P + C, MIXIN = C + "mixin/", ASSETS = "assets/shinoda_murasama/";
    private static final List<String> RACINES = Stream.of("Byakugan", "ClanFx", "HakkeFx", "JukenFx", "JukenPont", "OeilJuken", "TomoeFx",
            "mixin/SonDegatsMixin").map(C::concat).toList();

    /** Numéros d'origine du second développeur. */
    private static final int STYLE = 9, FAMILLE = 8, MODE_MIN = 70, MODE_MAX = 80;
    /** Le mode voyage sur sept bits (mode × 256 dans un entier court) : 127 au plus. */
    private static final int DECALAGE = 30;
    private static final String CLAN = "clan_";

    private static final String LIVING = "net/minecraft/world/entity/LivingEntity", MC = "net/minecraft/client/Minecraft",
            GFX = "net/minecraft/client/gui/GuiGraphicsExtractor", FONT = "net/minecraft/client/gui/Font",
            NIVEAU = "net/minecraft/client/multiplayer/ClientLevel", PART = "net/minecraft/client/model/geom/ModelPart",
            RENDU = "net/minecraft/client/renderer/entity/state/", TECH = K + "Techniques$Tech", POSE = K + "efn/BakedClip$Pose",
            SUIVI = "(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;";

    /** Ce que le second développeur a ajouté au mod, hors classes. */
    private static final Predicate<String> RESSOURCES = Pattern.compile(ASSETS + "(anims/jk_.*|sounds/(juken|clan)/.*"
            + "|(items|models/item|textures/item)/(oeil_)?juken\\..*|textures/entity/oeil_juken/.*|textures/gui/(byakugan|clan)/.*"
            + "|textures/gui/recharge/esquive\\..*|textures/gui/technique/(juken|clan)_.*)").asMatchPredicate();

    /** Appels de l'ancien moteur que le nouveau rend inutiles : ses écrans rangent déjà les techniques par grade, de D à S. */
    private static final Set<String> INUTILES = Set.of("ClanFx.lignes", "ClanFx.grades", "ClanFx.rang", "ClanFx.haut", "ClanFx.hautLigne",
            "ClanFx.teintes");

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Numéro du Juken : le premier que le nouveau moteur n'emploie pas. */
    int juken;
    /** Rang de la famille « clans » dans les écrans de techniques. */
    private int famille;

    public GreffeClient(Jar clans) { super(clans); }

    @Override
    public String nom() { return "Clans du second développeur (mod)"; }

    @Override
    List<String> racines() { return RACINES; }

    @Override
    void greffer() {
        juken = constante("Styles", "NB");
        famille = taille("Images", "FAMILLES");
        int avant = j.erreurs.size();
        compte("noms de styles", taille("Styles", "NOMS"), juken);
        compte("familles de techniques, préfixes", taille("Images", "PREFIXES"), famille);
        compte("familles de techniques, teintes", taille("Images", "TEINTES"), famille);
        compte("grades de techniques", taille("Images", "GRADES"), 5);
        compte("icônes de recharge", taille("Recharges", "IMAGES"), 2);
        if (j.erreurs.size() > avant) return;   // les numéros ne veulent plus dire la même chose : rien ne peut être posé

        numeros();
        styles();
        reglages();
        techniques();
        recharges();
        arbre();
        corps();
        effets();
        mixins();
        shader();
        ressources();
        acces();
        comparer();
        if (j.erreurs.size() == avant) {
            j.fait("Juken : style n° " + juken + " ; clans : famille n° " + famille + " ; modes du shader " + (MODE_MIN + DECALAGE) + " à "
                    + (MODE_MAX + DECALAGE));
        }
    }

    // ------------------------------------------------------------------ numéros

    /** Dans les classes greffées : style, famille et modes du shader. */
    private void numeros() {
        int styles = 0, pages = 0, boucles = 0;
        for (String nom : greffees()) {
            ClassNode c = ouvrir(nom);
            for (FieldNode f : c.fields) if (f.name.equals("STYLE") && Integer.valueOf(STYLE).equals(f.value)) f.value = juken;
            for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
                if (!(i instanceof IntInsnNode n) || n.getOpcode() != BIPUSH || !(Code.suivante(i) instanceof JumpInsnNode)) continue;
                AbstractInsnNode lu = Code.precedente(i);
                boolean local = lu instanceof VarInsnNode v && v.getOpcode() == ILOAD;
                if (n.operand == STYLE && (Code.appel(lu, K + "Styles", "of") || lu instanceof FieldInsnNode f && f.name.equals("dernier"))) {
                    n.operand = juken;
                    styles++;
                } else if (n.operand == FAMILLE && local && ((VarInsnNode) lu).var < 3 && c.name.equals(K + "ClanFx")) {
                    n.operand = famille;
                    pages++;
                } else if (n.operand == STYLE + 1 && local && m.name.equals("icone")) {
                    n.operand = juken + 1;
                    boucles++;
                }
            }
        }
        compte("Juken : comparaisons au numéro de style", styles, 6);
        compte("Clans : comparaisons au numéro de famille", pages, 6);
        compte("Clans : recherche d'une technique copiée dans tous les styles", boucles, 1);
        modes("JukenFx", 3);
        modes("HakkeFx", 17);
        modes("ClanFx", 1);
        modes("TomoeFx", 2);
    }

    private void modes(String classe, int attendu) {
        ClassNode c = ouvrir(C + classe);
        for (FieldNode f : c.fields) if (f.value instanceof Integer v && v >= MODE_MIN && v <= MODE_MAX) f.value = v + DECALAGE;
        int n = 0;
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
            // ClanFx.haut : une hauteur d'écran, pas un mode.
            if (!(i instanceof IntInsnNode v) || v.getOpcode() != BIPUSH || v.operand < MODE_MIN || v.operand > MODE_MAX || m.name.equals("haut")) continue;
            v.operand += DECALAGE;
            n++;
        }
        compte(classe + " : modes du shader", n, attendu);
    }

    // ------------------------------------------------------------------ styles, familles, recharges

    private void styles() {
        ClassNode c = ouvrir(C + "Styles");
        queue("Styles", n -> n == STYLE + 1 ? juken + 1 : n == STYLE ? juken : n);
        fixer(c, "NB", juken + 1);
        compte("Styles : numéros admis", bornes(c), 2);
        compte("MurasamaClient : numéros de style admis", bornes(ouvrir(C + "MurasamaClient")), 2);

        ClassNode roue = ouvrir(C + "EcranStyle");
        fixer(roue, "N", juken);
        compte("roue des styles : boucles", bornes(roue), 2);
        int n = 0;
        for (AbstractInsnNode i : Code.chercher(methode(roue, "<init>", "(Z)V"), x -> x.getOpcode() == NEWARRAY)) {
            if (Code.precedente(i) instanceof IntInsnNode t && t.operand == juken) {
                t.operand = juken + 1;
                n++;
            }
        }
        compte("roue des styles : une animation par style", n, 1);
        // Une part de roue par style : ses angles sont écrits en dur, pour un style de moins.
        int vieux = juken - 1, parts = 0;
        for (MethodNode m : roue.methods) for (AbstractInsnNode i : m.instructions) {
            if (!(i instanceof LdcInsnNode l) || !(l.cst instanceof Double d)) continue;
            if (d == 180.0 / vieux) l.cst = 180.0 / juken;
            else if (d == 360.0 / vieux) l.cst = 360.0 / juken;
            else if (d == vieux) l.cst = (double) juken;
            else continue;
            parts++;
        }
        compte("roue des styles : angles", parts, 5);

        ClassNode partage = ouvrir(C + "Partage");
        fixer(partage, "STYLES", juken);
        MethodNode tous = methode(partage, "jutsus", "(Ljava/util/Map;)V");
        n = 0;
        for (AbstractInsnNode i : tous.instructions) {
            if (i instanceof IntInsnNode v && v.operand == juken - 1 && Code.suivante(i) instanceof JumpInsnNode s && s.getOpcode() == IF_ICMPGT) {
                v.operand = juken;
                n++;
            }
        }
        compte("techniques partagées entre tous les styles", n, 1);
        tete(partage, methode(partage, "jutsu", "(Ljava/lang/String;)Z"), commence(Code.objet(0)), Code.suite(new InsnNode(ICONST_1), new InsnNode(IRETURN)));
    }

    /**
     * Le mod écrit chez le joueur le numéro de son dernier style et une barre par numéro. Qui avait le Juken retrouverait le
     * Kenjutsu lourd : ses deux réglages passent au nouveau numéro, une seule fois. Tout fichier écrit depuis porte le repère.
     */
    void reglages() {
        ClassNode c = ouvrir(C + "Reglages");
        String type = "L" + c.name + ";", repere = "jukenDeplace", reprise = "deplacerJuken", table = "Ljava/util/Map;";
        MethodNode lire = methode(c, "charger", "()" + type), ecrire = methode(c, "sauver", "()V");
        List<AbstractInsnNode> lus = Code.chercher(lire, i -> i.getOpcode() == ARETURN);
        boolean champs = c.fields.stream().anyMatch(f -> f.name.equals("styleCombat") && f.desc.equals("I"))
                && c.fields.stream().anyMatch(f -> f.name.equals("barres") && f.desc.equals(table));
        if (!compte("réglages du mod : fins de la lecture", lus.size(), 2)) return;
        if (!champs) {
            j.erreur("réglages du mod : dernier style ou barres introuvables, le Juken d'un joueur deviendrait le style n° " + STYLE);
            return;
        }
        c.fields.add(new FieldNode(ACC_PUBLIC, repere, "Z", null, null));
        for (AbstractInsnNode i : lus) lire.instructions.insertBefore(i, Code.statique(c.name, reprise, "(" + type + ")" + type));
        debut(ecrire, Code.statique(c.name, "get", "()" + type), new InsnNode(ICONST_1), new FieldInsnNode(PUTFIELD, c.name, repere, "Z"));

        MethodNode m = new MethodNode(ACC_STATIC, reprise, "(" + type + ")" + type, null, null);
        LabelNode barre = new LabelNode(), marque = new LabelNode(), fin = new LabelNode();
        String vieux = Integer.toString(STYLE), neuf = Integer.toString(juken), map = "java/util/Map", o = "Ljava/lang/Object;";
        m.instructions.add(Code.suite(Code.objet(0), new FieldInsnNode(GETFIELD, c.name, repere, "Z"), new JumpInsnNode(IFNE, fin),
                Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "styleCombat", "I"), pousser(STYLE), new JumpInsnNode(IF_ICMPNE, barre),
                Code.objet(0), pousser(juken), new FieldInsnNode(PUTFIELD, c.name, "styleCombat", "I"),
                barre, image(c.name),
                Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "barres", table), new LdcInsnNode(vieux),
                new MethodInsnNode(INVOKEINTERFACE, map, "containsKey", "(" + o + ")Z", true), new JumpInsnNode(IFEQ, marque),
                Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "barres", table), new LdcInsnNode(neuf),
                Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "barres", table), new LdcInsnNode(vieux),
                new MethodInsnNode(INVOKEINTERFACE, map, "remove", "(" + o + ")" + o, true),
                new MethodInsnNode(INVOKEINTERFACE, map, "put", "(" + o + o + ")" + o, true), new InsnNode(POP),
                marque, image(c.name), Code.objet(0), new InsnNode(ICONST_1), new FieldInsnNode(PUTFIELD, c.name, repere, "Z"),
                fin, image(c.name), Code.objet(0), new InsnNode(ARETURN)));
        c.methods.add(m);
        j.fait("réglages du joueur : dernier style et barre du Juken passés du n° " + vieux + " au n° " + neuf + ", une seule fois");
    }

    /** Un seul paramètre, rien d'empilé : ce que la machine virtuelle attend à l'arrivée de chaque saut de la reprise. */
    private static FrameNode image(String classe) { return new FrameNode(F_NEW, 1, new Object[] {classe}, 0, new Object[0]); }

    private void techniques() {
        queue("Images", n -> n == FAMILLE + 1 ? famille + 1 : n == FAMILLE ? famille : n);
        ClassNode c = ouvrir(C + "Images");
        // Les rangs des clans vont de C à S ; la grille du moteur commence à D.
        tete(c, methode(c, "grade", "(L" + TECH + ";)I"), commence(Code.objet(0), new MethodInsnNode(INVOKEVIRTUAL, TECH, "id", "()Ljava/lang/String;", false)),
                Code.suite(new InsnNode(ICONST_1), Code.objet(0), vers("ClanFx", "grade", "(L" + TECH + ";)I"), new InsnNode(IADD), new InsnNode(IRETURN)));
        String dessin = "(L" + GFX + ";L" + FONT + ";L" + TECH + ";IIIF)";
        tete(c, methode(c, "dessine", dessin + "V"), Code.suite(Code.objet(0), Code.objet(1), Code.objet(2), Code.entier(3), Code.entier(4),
                Code.entier(5), new VarInsnNode(FLOAD, 6), vers("ClanFx", "icone", dessin + "Z")), Code.suite(new InsnNode(RETURN)));

        ClassNode t = ouvrir(C + "Techniques");
        debut(methode(t, "tick", "(L" + MC + ";)V"), Code.objet(0), vers("ClanFx", "touches", "(L" + MC + ";)V"));
        tete(t, methode(t, "lancer", "(Ljava/lang/String;)V"), Code.suite(Code.objet(0), vers("JukenPont", "arreter", "(Ljava/lang/String;)Z")),
                Code.suite(new InsnNode(RETURN)));

        // Page de départ : la première quand le style a changé, sinon celle qu'on a quittée.
        ClassNode barre = ouvrir(C + "EcranTechniques");
        debut(methode(barre, "<init>", "()V"), new FieldInsnNode(GETSTATIC, barre.name, "memoire", "I"), vers("JukenPont", "pageBarre", "(I)I"),
                new FieldInsnNode(PUTSTATIC, barre.name, "memoire", "I"));
    }

    private void recharges() {
        queue("Recharges", n -> n);
        ClassNode c = ouvrir(C + "Recharges");
        MethodNode m = methode(c, "dessiner", "(L" + GFX + ";)V");
        List<AbstractInsnNode> mc = Code.chercher(m, i -> Code.appel(i, MC, "getInstance"));
        List<AbstractInsnNode> icones = Code.chercher(m, i -> Code.appel(i, c.name, "icone"));
        List<AbstractInsnNode> places = Code.chercher(m, i -> Code.appel(i, c.name, "place"));
        if (compte("recharges à l'écran", mc.size() + icones.size() + places.size(), 4) && Code.suivante(mc.getFirst()) instanceof VarInsnNode jeu
                && Code.suivante(places.getFirst()) instanceof VarInsnNode place) {
            // La troisième, à droite des deux autres : l'esquive des tomoe.
            m.instructions.insert(icones.getLast(), Code.suite(Code.objet(0), Code.objet(jeu.var), new FieldInsnNode(GETFIELD, MC, "font", "L" + FONT + ";"),
                    new InsnNode(ICONST_2), Code.objet(place.var), new InsnNode(ICONST_0), new InsnNode(IALOAD), new IntInsnNode(BIPUSH, 72), new InsnNode(IADD),
                    Code.objet(place.var), new InsnNode(ICONST_1), new InsnNode(IALOAD), new InsnNode(ICONST_0), new InsnNode(ICONST_0),
                    icones.getLast().clone(Map.of())));
            m.instructions.insert(jeu, Code.suite(Code.objet(0), Code.objet(jeu.var), vers("Byakugan", "ecran", "(L" + GFX + ";L" + MC + ";)V")));
        }
        List<AbstractInsnNode> large = Code.chercher(methode(c, "place", "(II)[I"), i -> i instanceof IntInsnNode v && v.operand == 64);
        if (compte("recharges : largeur des deux icônes", large.size(), 1)) ((IntInsnNode) large.getFirst()).operand = 100;
    }

    private void arbre() {
        ClassNode c = ouvrir(C + "EcranArbre");
        compte("onglets de l'arbre", bornes(c), 4);
        MethodNode debut = methode(c, "<init>", "(I)V"), clic = methode(c, "mouseClicked", "(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z");
        for (MethodNode m : List.of(debut, clic)) {
            List<AbstractInsnNode> l = Code.chercher(m, i -> Code.champ(i, PUTFIELD, c.name, "style"));
            if (compte("arbre : changement de style dans " + m.name, l.size(), 1)) {
                m.instructions.insert(l.getFirst(), Code.suite(Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "style", "I"),
                        new FieldInsnNode(GETSTATIC, c.name, "memoire", "I"), vers("JukenPont", "pageArbre", "(II)I"),
                        new FieldInsnNode(PUTSTATIC, c.name, "memoire", "I")));
            }
        }
        // Dix noms ne tiennent plus dans un petit écran : la rangée suit l'onglet choisi.
        MethodNode x0 = methode(c, "ongletX0", "()I");
        List<AbstractInsnNode> fin = Code.chercher(x0, i -> i.getOpcode() == IRETURN);
        if (compte("arbre : début des onglets", fin.size(), 1)) {
            x0.instructions.insertBefore(fin.getFirst(), Code.suite(Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "width", "I"),
                    Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "style", "I"), Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "font", "L" + FONT + ";"),
                    vers("JukenPont", "onglets", "(IIIL" + FONT + ";)I")));
        }
        // « CLAN / UCHIHA », dans la case vide en haut à gauche : après les bandes de grade, qui la voileraient.
        MethodNode rendu = methode(c, "extractRenderState", "(L" + GFX + ";IIF)V");
        List<AbstractInsnNode> sous = Code.chercher(rendu, i -> Code.appel(i, c.name, "sous"));
        if (compte("arbre : technique sous la souris", sous.size(), 1) && Code.suivante(sous.getFirst()).getOpcode() == ASTORE) {
            rendu.instructions.insert(Code.suivante(sous.getFirst()), Code.suite(Code.objet(1), Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "font", "L" + FONT + ";"),
                    Code.objet(0), a(c, "page"), Code.objet(0), a(c, "gx"), Code.objet(0), a(c, "pas"), Code.objet(0), a(c, "gy"),
                    vers("ClanFx", "entete", "(L" + GFX + ";L" + FONT + ";IIII)V")));
        }
    }

    private MethodInsnNode a(ClassNode c, String nom) {
        MethodNode m = methode(c, nom, "()I");
        return new MethodInsnNode((m.access & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL, c.name, nom, "()I", false);
    }

    // ------------------------------------------------------------------ corps, messages

    private void corps() {
        ClassNode os = ouvrir(C + "OsFx");
        String texte = "Ljava/lang/String;", rendu = "(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderContext;)V";
        debut(methode(os, "assurer", "(" + texte + ")V"), Code.objet(0), vers("JukenFx", "assurer", "(" + texte + ")V"));
        String vivant = "(L" + LIVING + ";" + texte + ")" + texte;
        debut(methode(os, "vivant", vivant), Code.objet(0), Code.objet(1), vers("JukenFx", "vivant", vivant), new VarInsnNode(ASTORE, 1));
        tete(os, methode(os, "cache", "(" + texte + ")Z"), Code.suite(new LdcInsnNode("shinoda_murasama:juken"), Code.objet(0),
                new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false)), Code.suite(new InsnNode(ICONST_1), new InsnNode(IRETURN)));
        // L'ancien moteur n'appelait qu'avec une pose : la garde est mise dans la méthode appelée.
        ClassNode fx = ouvrir(C + "JukenFx");
        String ajuste = "(L" + LIVING + ";L" + POSE + ";)";
        tete(fx, methode(fx, "ajuster", ajuste + "V"), Code.suite(Code.objet(1), Code.statique("java/util/Objects", "isNull", "(Ljava/lang/Object;)Z")),
                Code.suite(new InsnNode(RETURN)));
        debut(methode(os, "ajuster", ajuste + "L" + POSE + ";"), Code.objet(0), Code.objet(1), vers("JukenFx", "ajuster", ajuste + "V"));
        debut(methode(os, "clear", "()V"), vers("JukenFx", "clear", "()V"));
        debut(methode(os, "capture", "(IFDDDF)V"), Code.entier(0), new VarInsnNode(FLOAD, 1), new VarInsnNode(DLOAD, 2), new VarInsnNode(DLOAD, 4),
                new VarInsnNode(DLOAD, 6), new VarInsnNode(FLOAD, 8), vers("JukenFx", "capture", "(IFDDDF)V"));
        debut(methode(os, "render", rendu), Code.objet(0), vers("JukenFx", "render", rendu));

        ClassNode jets = ouvrir(C + "OsJets");
        tete(jets, methode(jets, "recu", "(Ljava/io/DataInputStream;)V"), Code.suite(Code.objet(0), vers("JukenPont", "recu", "(Ljava/io/DataInputStream;)Z")),
                Code.suite(new InsnNode(RETURN)));

        ClassNode mudras = ouvrir(C + "Mudras");
        String signes = "(Lnet/minecraft/world/entity/Avatar;)L" + K + "Mudras$Jutsu;";
        tete(mudras, methode(mudras, "jutsu", signes), Code.suite(Code.objet(0), vers("ClanFx", "signes", signes),
                Code.statique("java/util/Objects", "nonNull", "(Ljava/lang/Object;)Z")), Code.suite(Code.objet(0), vers("ClanFx", "signes", signes), new InsnNode(ARETURN)));

        // Les autres déplacements de cette méthode sont nuls à plat : l'élan des tomoe n'y change rien.
        String joueur = "net/minecraft/client/player/LocalPlayer";
        int n = remplacer(methode(ouvrir(C + "Anim"), "rootMotion", "(L" + joueur + ";)V"), a -> a.owner.equals(joueur) && a.name.equals("setDeltaMovement")
                && a.desc.equals("(DDD)V") ? vers("TomoeFx", "elan", "(L" + joueur + ";DDD)V") : null);
        if (n == 0) j.erreur("Anim.rootMotion : plus de déplacement à allonger pour l'esquive des tomoe");

        MethodNode esquive = methode(ouvrir(C + "Esquive"), "joue", "(L" + joueur + ";I)V");
        compte("esquive : animation", remplacer(esquive, a -> Code.appel(a, K + "Anim", "play") ? vers("TomoeFx", "joue", a.desc) : null), 1);
        compte("esquive : traînée", remplacer(esquive, a -> Code.appel(a, K + "FrappeFx", "esquive") ? vers("TomoeFx", "trainee", a.desc) : null), 1);
        List<AbstractInsnNode> pret = Code.chercher(esquive, i -> Code.champ(i, PUTSTATIC, K + "Esquive", "pretLe"));
        if (compte("esquive : délai", pret.size(), 1)) esquive.instructions.insertBefore(pret.getFirst(), vers("TomoeFx", "pret", "(J)J"));
    }

    // ------------------------------------------------------------------ effets

    /** Le Tourbillon Divin arrête les techniques : tout effet qui cherche un mur demande aussi la sphère, nouveautés comprises. */
    void effets() {
        Set<String> faits = new TreeSet<>();
        Predicate<AbstractInsnNode> mur = i -> i instanceof MethodInsnNode a && a.owner.equals(NIVEAU) && a.name.equals("clip") && a.desc.equals(SUIVI);
        for (String nom : jar.classes()) {
            if (!nom.startsWith(K) || nom.startsWith(P + MIXIN) || greffee(nom)) continue;
            if (jar.classe(nom).methods.stream().allMatch(m -> Code.chercher(m, mur).isEmpty())) continue;
            ClassNode c = ouvrir(nom.substring(P.length()));
            for (MethodNode m : c.methods) remplacer(m, a -> mur.test(a) ? vers("JukenPont", "mur", "(L" + NIVEAU + ";" + SUIVI.substring(1)) : null);
            faits.add(court(c));
        }
        if (faits.isEmpty()) j.erreur("aucun effet ne cherche plus de mur : le Tourbillon Divin n'arrêterait rien");
        else j.fait("le Tourbillon Divin arrête : " + String.join(", ", faits));
    }

    private void mixins() {
        ClassNode c = ouvrir(MIXIN + "AvatarRendererMixin");
        String etat = RENDU + "AvatarRenderState";
        MethodNode m = methode(c, "murasama$extract", "(Lnet/minecraft/world/entity/Avatar;L" + etat + ";FLorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        List<AbstractInsnNode> fins = Code.chercher(m, i -> i.getOpcode() == RETURN);
        if (fins.isEmpty()) j.erreur("AvatarRendererMixin : fin de murasama$extract introuvable");
        for (AbstractInsnNode fin : fins) {
            m.instructions.insertBefore(fin, Code.suite(Code.objet(1), Code.objet(2), new TypeInsnNode(CHECKCAST, K + "anim/MurasamaRenderState"),
                    new MethodInsnNode(INVOKEINTERFACE, K + "anim/MurasamaRenderState", "murasama$pose", "()L" + POSE + ";", true),
                    vers("TomoeFx", "efface", "(Lnet/minecraft/world/entity/Avatar;L" + POSE + ";)V")));
        }
        List<AbstractInsnNode> l = Code.chercher(m, i -> Code.appel(i, K + "TraineePoing", "capture"));
        if (compte("regard du Byakugan", l.size(), 1)) {
            m.instructions.insert(l.getFirst(), Code.suite(Code.objet(1), new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/world/entity/Avatar", "getId", "()I", false),
                    Code.objet(1), new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/world/entity/Avatar", "getXRot", "()F", false), Code.objet(2),
                    vers("Byakugan", "regard", "(IFL" + etat + ";)V")));
        }

        m = seule(ouvrir(MIXIN + "CameraMixin"), "murasama$shoulder");
        l = Code.chercher(m, i -> Code.champ(i, GETFIELD, K + "Reglages", "hauteur"));
        if (compte("caméra : hauteur", l.size(), 1)) m.instructions.insert(l.getFirst(), vers("JukenPont", "hausse", "(F)F"));
        l = Code.chercher(m, i -> Code.appel(i, null, "getMaxZoom"));
        if (compte("caméra : recul", l.size(), 1)) m.instructions.insertBefore(l.getFirst(), vers("JukenPont", "recul", "(F)F"));

        String peau = "(L" + RENDU + "ArmedEntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";
        debut(seule(ouvrir(MIXIN + "ItemInHandLayerMixin"), "murasama$arm"), Code.objet(1), Code.objet(4), Code.objet(5), Code.objet(6), Code.entier(7),
                vers("OeilJuken", "peau", peau));

        c = ouvrir(MIXIN + "PlayerModelMixin");
        m = seule(c, "murasama$pose");
        l = Code.chercher(m, i -> Code.champ(i, PUTFIELD, PART, "zRot"));
        if (compte("tête du joueur", l.size(), 1)) {
            m.instructions.insert(l.getFirst(), Code.suite(Code.objet(1), Code.objet(0), new FieldInsnNode(GETFIELD, c.name, "head", "L" + PART + ";"),
                    vers("OeilJuken", "tete", "(L" + etat + ";L" + PART + ";)V")));
        }
    }

    // ------------------------------------------------------------------ shader et fichiers

    /** Les dessins du Juken forment un bloc du shader, et une suite de cas en tête de son aiguillage. */
    void shader() {
        String f = ASSETS + "shaders/core/poing.fsh", neuf = jar.texte(f), vieux = clans.texte(f);
        String main = "void main() {", aiguille = "vec4 f = ", premier = "vMode == 2 ? ";
        int bloc = vieux == null ? -1 : vieux.indexOf("// ================= Juken"), fin = bloc < 0 ? -1 : vieux.indexOf(main, bloc);
        int cas = fin < 0 ? -1 : vieux.indexOf(aiguille + "vMode == ", fin), casFin = cas < 0 ? -1 : vieux.indexOf(premier, cas);
        int ici = neuf == null ? -1 : neuf.indexOf(main), la = ici < 0 ? -1 : neuf.indexOf(aiguille + premier, ici);
        if (casFin < 0 || la < 0) {
            j.erreur("shader poing.fsh : bloc du Juken ou aiguillage introuvable");
            return;
        }
        String dessins = vieux.substring(bloc, fin);
        Matcher mode = Pattern.compile("vMode == (\\d+)").matcher(vieux.substring(cas + aiguille.length(), casFin));
        StringBuilder suite = new StringBuilder();
        int n = 0;
        while (mode.find()) {
            int m = Integer.parseInt(mode.group(1));
            if (m < MODE_MIN || m > MODE_MAX) j.erreur("shader poing.fsh : mode " + m + " du second développeur, hors de " + MODE_MIN + " à " + MODE_MAX);
            if (Pattern.compile("vMode == " + (m + DECALAGE) + "\\b").matcher(neuf).find()) j.erreur("shader poing.fsh : mode " + (m + DECALAGE) + " déjà pris");
            mode.appendReplacement(suite, "vMode == " + (m + DECALAGE));
            n++;
        }
        mode.appendTail(suite);
        compte("shader poing.fsh : dessins du Juken", n, MODE_MAX - MODE_MIN + 1);
        Matcher noms = Pattern.compile("(?m)^(?:const )?\\w+ (\\w+)[(\\[ ]").matcher(dessins);
        while (noms.find()) {
            if (Pattern.compile("(?m)^(?:const )?\\w+ " + noms.group(1) + "[(\\[ ]").matcher(neuf).find()) j.erreur("shader poing.fsh : " + noms.group(1) + " existe des deux côtés");
        }
        jar.texte(f, neuf.substring(0, ici) + dessins + neuf.substring(ici, la + aiguille.length()) + suite + neuf.substring(la + aiguille.length()));
    }

    void ressources() {
        List<String> differentes = copierRessources(RESSOURCES);
        if (!differentes.isEmpty()) j.info("présentes des deux côtés, celles du moteur sont gardées : " + differentes);
        TreeSet<String> reste = new TreeSet<>();
        for (String n : clans.entrees.keySet()) if (!n.endsWith(".class") && !jar.a(n)) reste.add(n);
        if (!reste.isEmpty()) j.alerte("ressources du jar des clans non reprises : " + reste);

        completer(ASSETS + "sounds.json");
        for (String n : clans.entrees.keySet()) if (n.startsWith(ASSETS + "lang/") && jar.a(n)) completer(n);

        String mixins = "shinoda_murasama.mixins.json";
        JsonObject la = objet(clans, mixins), ici = objet(jar, mixins);
        if (la == null || ici == null) return;
        int n = 0;
        for (String liste : List.of("mixins", "client")) {
            if (!la.has(liste)) continue;
            if (!ici.has(liste)) ici.add(liste, new JsonArray());
            for (var e : la.getAsJsonArray(liste)) {
                if (ici.getAsJsonArray(liste).contains(e) || !greffee(P + MIXIN + e.getAsString())) continue;
                ici.getAsJsonArray(liste).add(e);
                n++;
            }
        }
        if (compte("mixins du second développeur déclarés", n, (int) RACINES.stream().filter(r -> r.startsWith(MIXIN)).count())) jar.texte(mixins, JSON.toJson(ici) + "\n");
    }

    /** Ajoute les clés qui manquent, sans toucher aux autres. */
    private void completer(String fichier) {
        JsonObject la = objet(clans, fichier), ici = objet(jar, fichier);
        if (la == null || ici == null) return;
        List<String> ajoutees = la.keySet().stream().filter(k -> !ici.has(k)).toList();
        if (ajoutees.isEmpty()) return;
        ajoutees.forEach(k -> ici.add(k, la.get(k)));
        jar.texte(fichier, JSON.toJson(ici) + "\n");
        j.fait(ajoutees.size() + " entrées ajoutées à " + fichier.substring(ASSETS.length()));
    }

    private JsonObject objet(Jar d, String fichier) {
        String t = d.texte(fichier);
        if (t != null) return JsonParser.parseString(t).getAsJsonObject();
        j.erreur(fichier + " : absent");
        return null;
    }

    // ------------------------------------------------------------------ contrôles

    /** Les classes greffées appellent des membres que leur auteur avait ouverts dans son moteur : les ouvrir dans le nouveau. */
    void acces() {
        Set<String> ouverts = new TreeSet<>();
        for (String nom : greffees()) for (MethodNode m : jar.classe(P + nom).methods) for (AbstractInsnNode i : m.instructions) {
            String o, n, d;
            boolean ecrit = false;
            switch (i) {
                case MethodInsnNode a -> { o = a.owner; n = a.name; d = a.desc; }
                case FieldInsnNode a -> { o = a.owner; n = a.name; d = a.desc; ecrit = a.getOpcode() == PUTSTATIC || a.getOpcode() == PUTFIELD; }
                default -> { continue; }
            }
            if (!o.startsWith(P) || greffee(o)) continue;
            ClassNode c = jar.classe(o);
            if (c == null) {
                j.erreur(nom + " : " + o + " n'existe plus dans le moteur");
                continue;
            }
            boolean paquet = o.substring(0, o.lastIndexOf('/')).equals((P + nom).substring(0, (P + nom).lastIndexOf('/')));
            Integer acces = acces(c, n, d);
            if (acces == null) continue;   // hérité, ou absent : Liens le dira
            boolean prive = (acces & ACC_PRIVATE) != 0, ferme = !paquet && (acces & ACC_PUBLIC) == 0, fige = ecrit && (acces & ACC_FINAL) != 0;
            if (!prive && !ferme && !fige) continue;
            int retirer = ACC_PRIVATE | (ferme ? ACC_PROTECTED : 0) | (fige ? ACC_FINAL : 0), ajouter = ferme ? ACC_PUBLIC : 0;
            ClassNode cible = ouvrir(o.substring(P.length()));
            for (MethodNode x : cible.methods) if (x.name.equals(n) && x.desc.equals(d)) x.access = x.access & ~retirer | ajouter;
            for (FieldNode x : cible.fields) if (x.name.equals(n) && x.desc.equals(d)) x.access = x.access & ~retirer | ajouter;
            ouverts.add(court(c) + "." + n);
        }
        if (!ouverts.isEmpty()) j.fait("membres du moteur ouverts aux clans : " + String.join(", ", ouverts));
    }

    private static Integer acces(ClassNode c, String nom, String desc) {
        for (MethodNode x : c.methods) if (x.name.equals(nom) && x.desc.equals(desc)) return x.access;
        for (FieldNode x : c.fields) if (x.name.equals(nom) && x.desc.equals(desc)) return x.access;
        return null;
    }

    /** Chaque appel de l'ancien moteur vers les clans doit exister dans le nouveau, ou être connu comme inutile. */
    void comparer() {
        int n = 0;
        for (String nom : clans.classes()) {
            if (!nom.startsWith(P) || greffee(nom)) continue;
            Set<String> avant = appels(clans.classe(nom));
            if (avant.isEmpty()) continue;
            Set<String> apres = appels(ouvrir(nom.substring(P.length())));
            for (String a : avant) {
                String cible = a.substring(a.lastIndexOf('>') + 1);
                if (apres.contains(a)) n++;
                else if (!INUTILES.contains(cible)) j.erreur(nom.substring(K.length()) + " : appel « " + a + " » de l'ancien moteur, pas remis dans le nouveau");
            }
        }
        j.info(n + " appels de l'ancien moteur vers les clans, tous retrouvés dans le nouveau");
    }

    /** « méthode>Classe.méthode » pour chaque appel d'une classe du moteur vers une classe greffée. */
    private Set<String> appels(ClassNode c) {
        Set<String> l = new TreeSet<>();
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
            if (i instanceof MethodInsnNode a && greffee(a.owner)) l.add(m.name + ">" + a.owner.substring(K.length()) + "." + a.name);
        }
        return l;
    }

    // ------------------------------------------------------------------ petites aides

    private static boolean greffee(String interne) {
        return interne.startsWith(P) && RACINES.stream().anyMatch(r -> interne.equals(P + r) || interne.startsWith(P + r + "$"));
    }

    private List<String> greffees() { return clans.classes().stream().filter(GreffeClient::greffee).map(c -> c.substring(P.length())).toList(); }

    /** Appel d'une méthode greffée ; elle doit exister, et être publique si l'appel vient d'un autre paquet (les mixins). */
    private MethodInsnNode vers(String classe, String nom, String desc) {
        ClassNode c = clans.classe(K + classe);
        if (c == null || acces(c, nom, desc) == null) j.erreur(classe + "." + nom + desc + " : absente du jar des clans");
        return Code.statique(K + classe, nom, desc);
    }

    private static void debut(MethodNode m, AbstractInsnNode... l) { m.instructions.insert(Code.suite(l)); }

    /** {@code texte.startsWith("clan_")}. */
    private static InsnList commence(AbstractInsnNode... texte) {
        InsnList l = Code.suite(texte);
        l.add(new LdcInsnNode(CLAN));
        l.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z", false));
        return l;
    }

    /** La méthode de ce nom, quand il n'y en a qu'une. */
    private MethodNode seule(ClassNode c, String nom) {
        List<MethodNode> l = c.methods.stream().filter(m -> m.name.equals(nom)).toList();
        if (l.size() == 1) return l.getFirst();
        j.erreur(court(c) + "." + nom + " : " + l.size() + " méthode(s) au lieu d'une");
        return new MethodNode(ACC_STATIC, nom, "()V", null, null);
    }

    /** {@code variable < NB} : le nombre de styles, écrit en dur par le compilateur, augmente d'un. */
    private int bornes(ClassNode c) {
        int n = 0;
        for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions) {
            if (!(i instanceof IntInsnNode v) || v.operand != juken || !(Code.precedente(i) instanceof VarInsnNode lu) || lu.getOpcode() != ILOAD
                    || !(Code.suivante(i) instanceof JumpInsnNode s) || s.getOpcode() != IF_ICMPGE && s.getOpcode() != IF_ICMPLT) continue;
            v.operand = juken + 1;
            n++;
        }
        return n;
    }

    private int constante(String classe, String champ) {
        for (FieldNode f : ouvrir(C + classe).fields) if (f.name.equals(champ) && f.value instanceof Integer n) return n;
        j.erreur(classe + "." + champ + " : constante introuvable");
        return 0;
    }

    private void fixer(ClassNode c, String champ, int valeur) {
        for (FieldNode f : c.fields) if (f.name.equals(champ) && f.value instanceof Integer) {
            f.value = valeur;
            return;
        }
        j.erreur(court(c) + "." + champ + " : constante introuvable");
    }

    /** Longueur d'un tableau à sa création, dans l'initialisation de la classe. */
    private int taille(String classe, String champ) {
        ClassNode c = ouvrir(C + classe);
        for (AbstractInsnNode i : Code.chercher(methode(c, "<clinit>", "()V"), x -> Code.champ(x, PUTSTATIC, c.name, champ))) {
            while (i != null && i.getOpcode() != ANEWARRAY && i.getOpcode() != NEWARRAY) i = Code.precedente(i);
            Integer n = i == null ? null : entier(Code.precedente(i));
            if (n != null) return n;
        }
        j.erreur(classe + "." + champ + " : tableau introuvable");
        return -1;
    }

    /**
     * Le second développeur agrandit les tableaux du moteur à la fin de leur initialisation : cette fin est reprise telle
     * quelle, tailles et rangs mis à jour. Aucune de ses valeurs n'est recopiée dans ce dépôt.
     */
    void queue(String classe, IntUnaryOperator nombres) {
        MethodNode vieux = Code.methode(ancienne(C + classe), "<clinit>"), neuf = methode(ouvrir(C + classe), "<clinit>", "()V");
        List<AbstractInsnNode> copies = Code.chercher(vieux, i -> Code.appel(i, "java/util/Arrays", "copyOf"));
        if (copies.isEmpty()) {
            j.erreur(classe + " : les ajouts du second développeur ne sont plus à la fin de l'initialisation");
            return;
        }
        InsnList l = new InsnList();
        for (AbstractInsnNode i = Code.precedente(Code.precedente(copies.getFirst())); i != null && i.getOpcode() != RETURN; i = Code.suivante(i)) {
            if (i instanceof JumpInsnNode) {
                j.erreur(classe + " : saut dans les ajouts du second développeur, à reprendre à la main");
                return;
            }
            Integer n = i instanceof LdcInsnNode ? null : entier(i);
            l.add(n == null ? i.clone(Map.of()) : pousser(nombres.applyAsInt(n)));
        }
        List<AbstractInsnNode> fins = Code.chercher(neuf, i -> i.getOpcode() == RETURN);
        if (compte(classe + " : fin de l'initialisation", fins.size(), 1)) neuf.instructions.insertBefore(fins.getFirst(), l);
    }

    private static Integer entier(AbstractInsnNode i) {
        if (i == null) return null;
        if (i.getOpcode() >= ICONST_M1 && i.getOpcode() <= ICONST_5) return i.getOpcode() - ICONST_0;
        if (i instanceof IntInsnNode n && n.getOpcode() != NEWARRAY) return n.operand;
        return i instanceof LdcInsnNode l && l.cst instanceof Integer n ? n : null;
    }

    private static AbstractInsnNode pousser(int n) {
        return n >= -1 && n <= 5 ? new InsnNode(ICONST_0 + n) : new IntInsnNode(n >= Byte.MIN_VALUE && n <= Byte.MAX_VALUE ? BIPUSH : SIPUSH, n);
    }
}
