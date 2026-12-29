package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le mod réduit à ses points d'accroche, puis chargé pour de bon : le code greffé doit passer le contrôle de Java. */
class CorrectifsClientTest implements Opcodes {

    private static final String VIVANT = "net/minecraft/world/entity/LivingEntity", ANIM = Noms.C + "Anim", ETAT = ANIM + "$State",
            CLIP = Noms.C + "efn/BakedClip", ASSETS = "assets/" + Noms.ESPACE + "/";

    private static ClassNode classe(String nom, String... champs) {
        ClassNode c = new ClassNode();
        c.visit(V21, ACC_PUBLIC, nom, null, "java/lang/Object", null);
        for (int i = 0; i < champs.length; i += 2) c.fields.add(new FieldNode(ACC_PUBLIC | (c.name.equals(ANIM) ? ACC_STATIC : 0), champs[i], champs[i + 1], null, null));
        methode(c, 0, "<init>", "()V", Code.objet(0), new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false), new InsnNode(RETURN));
        return c;
    }

    private static void methode(ClassNode c, int acces, String nom, String desc, org.objectweb.asm.tree.AbstractInsnNode... code) {
        MethodNode m = new MethodNode(ACC_PUBLIC | acces, nom, desc, null, null);
        m.instructions.add(Code.suite(code));
        c.methods.add(m);
    }

    private static Jar adapter(ClassNode... classes) throws Exception {
        Jar jar = new Jar();
        ClassNode client = classe(Noms.C + "MurasamaClient");
        methode(client, ACC_STATIC, "tick", "(Lnet/minecraft/client/Minecraft;)V", new InsnNode(RETURN));
        methode(client, 0, "onInitializeClient", "()V", new InsnNode(RETURN));
        jar.ranger(client);
        for (ClassNode c : classes) jar.ranger(c);
        BufferedImage feu = new BufferedImage(2048, 2, BufferedImage.TYPE_4BYTE_ABGR);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(feu, "png", o);
        jar.entrees.put(ASSETS + "textures/vfx/feu.png", o.toByteArray());
        jar.texte(ASSETS + "shaders/core/poing.fsh", "avant\nconst uint GLYPHES[2] = uint[2](1u,2u);\nfloat glyphe(int k, vec2 q) {\n    return 1.0;\n}\n"
                + "float trigramme(int k, vec2 q) { return glyphe(k, q); }\n");
        for (String n : new String[] {"gui/byakugan/onde.png", "gui/byakugan/onde.png.mcmeta", "entity/oeil_juken/oeil.png"}) jar.entrees.put(ASSETS + "textures/" + n, new byte[1]);
        new CorrectifsClient().appliquer(jar, new Journal());
        return jar;
    }

    private static Class<?> charger(Jar jar, String nom) throws Exception {
        return Class.forName(nom.replace('/', '.'), true, new ClassLoader(CorrectifsClientTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String n, boolean lier) throws ClassNotFoundException {
                byte[] b = jar.entrees.get(n.replace('.', '/') + ".class");
                Class<?> deja = findLoadedClass(n);
                return deja != null ? deja : b != null ? defineClass(n, b, 0, b.length) : super.loadClass(n, lier);
            }
        });
    }

    /** Sans style : la recharge toujours, la réaction au coup seulement debout, rien d'autre. */
    @Test
    void lesPosesPermisesSansStyle() throws Exception {
        ClassNode vivant = classe(VIVANT), clip = classe(CLIP, "name", "Ljava/lang/String;"), etat = classe(ETAT, "action", "L" + CLIP + ";");
        methode(vivant, 0, "getId", "()I", new InsnNode(ICONST_5), new InsnNode(IRETURN));
        ClassNode anim = classe(ANIM, "STATES", "Ljava/util/Map;", "debout", "Z");
        methode(anim, ACC_STATIC, "libreOk", "(L" + VIVANT + ";)Z", new FieldInsnNode(GETSTATIC, ANIM, "debout", "Z"), new InsnNode(IRETURN));
        methode(anim, ACC_STATIC, "libreName", "(L" + VIVANT + ";L" + ETAT + ";F)Ljava/lang/String;", new LdcInsnNode("libre/idle"), new InsnNode(ARETURN));
        Class<?> a = charger(adapter(vivant, clip, etat, anim), ANIM);
        Class<?> v = a.getClassLoader().loadClass(VIVANT.replace('/', '.')), e = a.getClassLoader().loadClass(ETAT.replace('/', '.')),
                b = a.getClassLoader().loadClass(CLIP.replace('/', '.'));
        Object joueur = v.getConstructor().newInstance(), s = e.getConstructor().newInstance(), action = b.getConstructor().newInstance();
        Map<Integer, Object> etats = new HashMap<>();
        a.getField("STATES").set(null, etats);
        Method ok = a.getMethod("libreOk", v);
        a.getField("debout").set(null, true);
        assertEquals(false, ok.invoke(null, joueur), "aucun état");
        etats.put(5, s);
        assertEquals(false, ok.invoke(null, joueur), "aucune action");
        e.getField("action").set(s, action);
        for (Object[] cas : new Object[][] {{"poing/chakra_charge", true, true}, {"poing/chakra_charge", false, true}, {"poing/touche_dos", true, true},
                {"poing/touche_dos", false, false}, {"poing/xy", true, false}}) {
            b.getField("name").set(action, cas[0]);
            a.getField("debout").set(null, cas[1]);
            assertEquals(cas[2], ok.invoke(null, joueur), cas[0] + ", debout : " + cas[1]);
        }
        assertEquals("poing/repos", a.getMethod("libreName", v, e, float.class).invoke(null, joueur, s, 0F));
    }

    /** Sabre au fourreau : debout, les poses libres du développeur ; sans pose, le sabre ne se dessinerait plus. */
    @Test
    void auFourreauLesPosesLibresReviennent() throws Exception {
        ClassNode vivant = classe(VIVANT), clip = classe(CLIP, "name", "Ljava/lang/String;"), etat = classe(ETAT, "action", "L" + CLIP + ";");
        methode(vivant, 0, "getId", "()I", new InsnNode(ICONST_5), new InsnNode(IRETURN));
        ClassNode anim = classe(ANIM, "STATES", "Ljava/util/Map;", "debout", "Z", "range", "Z"), styles = classe(Noms.C + "Styles");
        methode(anim, ACC_STATIC, "libreOk", "(L" + VIVANT + ";)Z", new FieldInsnNode(GETSTATIC, ANIM, "debout", "Z"), new InsnNode(IRETURN));
        methode(anim, ACC_STATIC, "libreName", "(L" + VIVANT + ";L" + ETAT + ";F)Ljava/lang/String;", new LdcInsnNode("libre/idle"), new InsnNode(ARETURN));
        methode(styles, ACC_STATIC, "rangee", "(L" + VIVANT + ";)Z", new FieldInsnNode(GETSTATIC, ANIM, "range", "Z"), new InsnNode(IRETURN));
        Class<?> a = charger(adapter(vivant, clip, etat, anim, styles), ANIM);
        Class<?> v = a.getClassLoader().loadClass(VIVANT.replace('/', '.')), e = a.getClassLoader().loadClass(ETAT.replace('/', '.'));
        Object joueur = v.getConstructor().newInstance();
        a.getField("STATES").set(null, new HashMap<>());
        for (Object[] cas : new Object[][] {{true, true, true, "libre/idle"}, {true, false, false, "libre/idle"}, {false, true, false, "poing/repos"}}) {
            a.getField("range").set(null, cas[0]);
            a.getField("debout").set(null, cas[1]);
            assertEquals(cas[2], a.getMethod("libreOk", v).invoke(null, joueur), "rangé : " + cas[0] + ", debout : " + cas[1]);
            assertEquals(cas[3], a.getMethod("libreName", v, e, float.class).invoke(null, joueur, null, 0F));
        }
    }

    @Test
    void lesEffetsLourdsOntUneLimite() throws Exception {
        ClassNode vague = classe(Noms.C + "Deferlante"), arret = classe(Noms.C + "ArretMonde");
        vague.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "TS", "Ljava/util/List;", null, null));
        methode(vague, ACC_STATIC, "leve", "(Ljava/lang/Object;)V", new FieldInsnNode(GETSTATIC, vague.name, "TS", "Ljava/util/List;"), Code.objet(0),
                new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "add", "(Ljava/lang/Object;)Z", true), new InsnNode(org.objectweb.asm.Opcodes.POP), new InsnNode(RETURN));
        methode(vague, ACC_STATIC, "tsunami", "()I", new org.objectweb.asm.tree.IntInsnNode(BIPUSH, 72), new InsnNode(IRETURN));
        methode(arret, ACC_STATIC, "pres", "()D", new LdcInsnNode(2304.0), new InsnNode(DRETURN));
        Jar jar = adapter(vague, arret);
        Class<?> d = charger(jar, vague.name);
        List<Object> l = new java.util.ArrayList<>();
        d.getField("TS").set(null, l);
        for (int i = 0; i < 5; i++) d.getMethod("leve", Object.class).invoke(null, i);
        assertEquals(List.of(2, 3, 4), l, "les plus récents restent");
        assertEquals(40, d.getMethod("tsunami").invoke(null));
        assertEquals(1024.0, charger(jar, arret.name).getMethod("pres").invoke(null));
    }

    /** La texture d'une épée : le vide n'assombrit pas la lame, et son contour reste net. */
    @Test
    void laMoitieDUnObjetGardeSonContour() throws Exception {
        BufferedImage im = new BufferedImage(4, 2, BufferedImage.TYPE_4BYTE_ABGR);
        im.getRaster().setPixels(0, 0, 4, 2, new int[] {200, 100, 0, 255, 0, 0, 0, 0, 9, 9, 9, 255, 0, 0, 0, 0,
                100, 100, 0, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(im, "png", o);
        BufferedImage r = Dessins.lire(Dessins.moitieObjet(o.toByteArray()));
        assertArrayEquals(new int[] {150, 100, 0, 255}, r.getRaster().getPixel(0, 0, (int[]) null));
        assertEquals(0, r.getRaster().getPixel(1, 0, (int[]) null)[3]);
    }

    @Test
    void unSeulByakugan() throws Exception {
        ClassNode b = classe(Noms.C + "Byakugan"), o = classe(Noms.C + "OeilJuken");
        methode(b, ACC_STATIC, "eveil", "()V", new InsnNode(RETURN));
        methode(b, ACC_STATIC, "ecran", "()V", Code.statique(Noms.C + "ClanFx", "ecran", "()V"), Code.statique(Noms.C + "Byakugan", "eveil", "()V"), new InsnNode(RETURN));
        methode(o, ACC_STATIC, "peau", "()V", Code.statique(Noms.C + "OeilJuken", "oeil", "()V"), new InsnNode(RETURN));
        Jar jar = adapter(b, o);
        MethodNode ecran = Code.methode(jar.classe(b.name), "ecran");
        assertEquals(1, Code.chercher(ecran, x -> x instanceof MethodInsnNode).size());
        assertTrue(Code.appel(ecran.instructions.getFirst(), Noms.C + "ClanFx", "ecran"), "la vue du Sharingan reste");
        assertEquals(1, Code.methode(jar.classe(o.name), "peau").instructions.size());
        assertEquals(List.of(), jar.entrees.keySet().stream().filter(n -> n.contains("byakugan") || n.contains("textures/entity/oeil_juken")).toList());
    }

    /** Une barre ne garde que ce qu'on possède : trois techniques reçues ensemble y restent toutes les trois. */
    @Test
    void uneBarreGardeLesTechniquesArriveesEnsemble() throws Exception {
        String t = Noms.C + "Techniques", ens = "java/util/Set", liste = "java/util/List", o = "Ljava/lang/Object;";
        ClassNode c = classe(t);
        c.version = V1_5;   // sans image de pile à écrire
        c.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "DEBLOQUEES", "L" + ens + ";", null, null));
        c.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "barre", "L" + liste + ";", null, null));
        methode(c, ACC_STATIC, "ajouterABarre", "(Ljava/lang/String;)V", new FieldInsnNode(GETSTATIC, t, "barre", "L" + liste + ";"),
                new FieldInsnNode(GETSTATIC, t, "DEBLOQUEES", "L" + ens + ";"), new MethodInsnNode(INVOKEINTERFACE, liste, "retainAll", "(Ljava/util/Collection;)Z", true),
                new InsnNode(POP), new FieldInsnNode(GETSTATIC, t, "barre", "L" + liste + ";"), Code.objet(0),
                new MethodInsnNode(INVOKEINTERFACE, liste, "add", "(" + o + ")Z", true), new InsnNode(POP), new InsnNode(RETURN));
        LabelNode tour = new LabelNode(), neuve = new LabelNode(), fin = new LabelNode();
        methode(c, ACC_STATIC, "lireArbre", "(L" + ens + ";)V", Code.objet(0), new MethodInsnNode(INVOKEINTERFACE, ens, "iterator", "()Ljava/util/Iterator;", true),
                new VarInsnNode(ASTORE, 1), tour, Code.objet(1), new MethodInsnNode(INVOKEINTERFACE, "java/util/Iterator", "hasNext", "()Z", true),
                new JumpInsnNode(IFEQ, fin), Code.objet(1), new MethodInsnNode(INVOKEINTERFACE, "java/util/Iterator", "next", "()" + o, true),
                new TypeInsnNode(CHECKCAST, "java/lang/String"), new VarInsnNode(ASTORE, 2), new FieldInsnNode(GETSTATIC, t, "DEBLOQUEES", "L" + ens + ";"),
                Code.objet(2), new MethodInsnNode(INVOKEINTERFACE, ens, "contains", "(" + o + ")Z", true), new JumpInsnNode(IFEQ, neuve),
                new JumpInsnNode(GOTO, tour), neuve, Code.objet(2), Code.statique(t, "ajouterABarre", "(Ljava/lang/String;)V"), new JumpInsnNode(GOTO, tour),
                fin, new InsnNode(RETURN));
        Class<?> k = charger(adapter(c), t);
        List<String> barre = new ArrayList<>();
        k.getField("DEBLOQUEES").set(null, new HashSet<>(Set.of("dash_y")));
        k.getField("barre").set(null, barre);
        k.getMethod("lireArbre", Set.class).invoke(null, Set.of("juken_kaiten", "juken_64", "juken_lions", "dash_y"));
        assertEquals(List.of("juken_64", "juken_kaiten", "juken_lions"), barre);
    }

    @Test
    void leFeuEstReduitEtCharge() throws Exception {
        Jar jar = adapter();
        assertEquals(1024, Dessins.largeur(jar.entrees.get(ASSETS + "textures/vfx/feu.png")));
        charger(jar, Noms.C + "MurasamaClient");
        MethodNode tick = Code.methode(jar.classe(Noms.C + "MurasamaClient"), "tick");
        assertEquals(1, Code.chercher(tick, x -> Code.appel(x, null, "reborn$prechauffer")).size());
    }

    /** Les canaux de feu.png sont des données : un pixel transparent garde sa couleur, et compte autant que les autres. */
    @Test
    void laMoitieMoyenneChaqueCanalSeparement() throws Exception {
        BufferedImage im = new BufferedImage(2, 2, BufferedImage.TYPE_4BYTE_ABGR);
        im.getRaster().setPixels(0, 0, 2, 2, new int[] {200, 0, 40, 0, 100, 0, 40, 0, 100, 0, 40, 255, 0, 8, 40, 255});
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(im, "png", o);
        BufferedImage r = Dessins.lire(Dessins.moitie(o.toByteArray()));
        assertArrayEquals(new int[] {100, 2, 40, 128}, r.getRaster().getPixel(0, 0, (int[]) null));
    }

    @Test
    void lesCaracteresQuittentLeSol() throws Exception {
        String s = adapter().texte(ASSETS + "shaders/core/poing.fsh");
        assertFalse(s.contains("GLYPHES"), s);
        assertTrue(s.startsWith("avant\nfloat glyphe(int k, vec2 q) {") && s.contains("}\nfloat trigramme("), s);
    }
}
