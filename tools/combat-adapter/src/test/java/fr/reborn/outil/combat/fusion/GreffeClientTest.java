package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Code;
import fr.reborn.outil.combat.Jar;
import fr.reborn.outil.combat.Journal;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deux petits moteurs, l'ancien et le nouveau : les classes retouchées sont chargées pour de bon. */
class GreffeClientTest implements Opcodes {

    private static final String K = Greffe.P + "client/", ASSETS = "assets/shinoda_murasama/", SHADER = ASSETS + "shaders/core/poing.fsh",
            SONS = ASSETS + "sounds.json", MIXINS = "shinoda_murasama.mixins.json", NIVEAU = "net/minecraft/client/multiplayer/ClientLevel",
            RAYON = "net/minecraft/world/level/ClipContext", MUR = "net/minecraft/world/phys/BlockHitResult";

    private final Jar vieux = new Jar(), neuf = new Jar();
    private final Journal journal = new Journal();

    // ------------------------------------------------------------------ outils

    private static ClassNode classe(String nom) {
        ClassNode c = new ClassNode();
        c.visit(V21, ACC_PUBLIC, nom, null, "java/lang/Object", null);
        methode(c, ACC_PUBLIC, "<init>", "()V", Code.objet(0), new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false), new InsnNode(RETURN));
        return c;
    }

    private static void methode(ClassNode c, int acces, String nom, String desc, AbstractInsnNode... code) {
        MethodNode m = new MethodNode(acces, nom, desc, null, null);
        m.instructions.add(Code.suite(code));
        c.methods.add(m);
    }

    /** Une classe « Styles » : un tableau de noms, puis ce que {@code suite} ajoute à la fin de l'initialisation. */
    private static ClassNode styles(int nombre, String prefixe, AbstractInsnNode... suite) {
        ClassNode c = classe(K + "Styles");
        c.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "NOMS", "[Ljava/lang/String;", null, null));
        List<AbstractInsnNode> l = new ArrayList<>(List.of(new IntInsnNode(BIPUSH, nombre), new TypeInsnNode(ANEWARRAY, "java/lang/String")));
        for (int i = 0; i < nombre; i++) l.addAll(List.of(new InsnNode(DUP), new IntInsnNode(BIPUSH, i), new LdcInsnNode(prefixe + i), new InsnNode(AASTORE)));
        l.add(new FieldInsnNode(PUTSTATIC, c.name, "NOMS", "[Ljava/lang/String;"));
        l.addAll(List.of(suite));
        l.add(new InsnNode(RETURN));
        methode(c, ACC_STATIC, "<clinit>", "()V", l.toArray(AbstractInsnNode[]::new));
        return c;
    }

    /** Une étape seule, comme si les classes étaient déjà copiées. */
    private void jouer(Consumer<GreffeClient> etape) {
        new GreffeClient(vieux) {
            @Override
            List<String> racines() { return List.of(); }

            @Override
            void greffer() {
                juken = 10;
                etape.accept(this);
            }
        }.appliquer(neuf, journal);
    }

    private Class<?> charger(String nom) throws Exception {
        return Class.forName(nom.replace('/', '.'), true, new ClassLoader(GreffeClientTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String n, boolean lier) throws ClassNotFoundException {
                byte[] b = neuf.entrees.get(n.replace('.', '/') + ".class");
                Class<?> deja = findLoadedClass(n);
                return deja != null ? deja : b != null ? defineClass(n, b, 0, b.length) : super.loadClass(n, lier);
            }
        });
    }

    private void erreur(String morceau) {
        assertTrue(journal.erreurs.stream().anyMatch(e -> e.contains(morceau)), () -> "« " + morceau + " » attendu dans " + journal.erreurs);
    }

    // ------------------------------------------------------------------ essais

    @Test
    void uneAutreLivraisonEstRefusee() {
        new GreffeClient(vieux).appliquer(neuf, journal);
        assertEquals(8, journal.erreurs.size());
        erreur("client/JukenFx : absente du jar des clans");
        assertTrue(neuf.entrees.isEmpty());
    }

    /** Le style 9 du second développeur devient le 10, et le style 9 du moteur garde sa place. */
    @Test
    void leStylePrendLePremierNumeroLibre() throws Exception {
        String copie = "([Ljava/lang/Object;I)[Ljava/lang/Object;", noms = "[Ljava/lang/String;";
        vieux.ranger(styles(9, "ancien ", new FieldInsnNode(GETSTATIC, K + "Styles", "NOMS", noms), new IntInsnNode(BIPUSH, 10),
                Code.statique("java/util/Arrays", "copyOf", copie), new TypeInsnNode(CHECKCAST, noms), new InsnNode(DUP), new IntInsnNode(BIPUSH, 9),
                new LdcInsnNode("greffé"), new InsnNode(AASTORE), new FieldInsnNode(PUTSTATIC, K + "Styles", "NOMS", noms)));
        neuf.ranger(styles(10, "neuf "));
        jouer(g -> g.queue("Styles", n -> n == 10 ? 11 : n == 9 ? 10 : n));
        assertEquals(List.of(), journal.erreurs);
        String[] l = (String[]) charger(K + "Styles").getField("NOMS").get(null);
        assertEquals(11, l.length);
        assertArrayEquals(new String[] {"neuf 0", "neuf 9", "greffé"}, new String[] {l[0], l[9], l[10]});
    }

    @Test
    void desAjoutsDeplacesSontSignales() {
        vieux.ranger(styles(9, "ancien "));
        neuf.ranger(styles(10, "neuf "));
        jouer(g -> g.queue("Styles", n -> n));
        erreur("ne sont plus à la fin de l'initialisation");
    }

    /** Le Juken d'un joueur le suit au numéro 10, une fois : le Kenjutsu lourd choisi ensuite reste au 9. */
    @Test
    void leJukenDUnJoueurChangeDeNumeroUneSeuleFois() throws Exception {
        String nom = K + "Reglages", type = "L" + nom + ";", table = "Ljava/util/Map;";
        ClassNode c = classe(nom);
        c.fields.add(new FieldNode(ACC_PUBLIC, "styleCombat", "I", null, null));
        c.fields.add(new FieldNode(ACC_PUBLIC, "barres", table, null, null));
        c.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "lu", type, null, null));
        LabelNode vide = new LabelNode();
        methode(c, ACC_PUBLIC | ACC_STATIC, "charger", "()" + type, new FieldInsnNode(GETSTATIC, nom, "lu", type), new JumpInsnNode(IFNULL, vide),
                new FieldInsnNode(GETSTATIC, nom, "lu", type), new InsnNode(ARETURN), vide, new FrameNode(F_NEW, 0, new Object[0], 0, new Object[0]),
                new TypeInsnNode(NEW, nom), new InsnNode(DUP), new MethodInsnNode(INVOKESPECIAL, nom, "<init>", "()V", false), new InsnNode(ARETURN));
        methode(c, ACC_PUBLIC | ACC_STATIC, "get", "()" + type, new FieldInsnNode(GETSTATIC, nom, "lu", type), new InsnNode(ARETURN));
        methode(c, ACC_PUBLIC | ACC_STATIC, "sauver", "()V", new InsnNode(RETURN));
        neuf.ranger(c);
        jouer(GreffeClient::reglages);
        assertEquals(List.of(), journal.erreurs);

        Class<?> r = charger(nom);
        Object joueur = r.getConstructor().newInstance();
        Map<String, List<String>> barres = new HashMap<>(Map.of("8", List.of("ken_lune"), "9", List.of("juken_64")));
        r.getField("styleCombat").setInt(joueur, 9);
        r.getField("barres").set(joueur, barres);
        r.getField("lu").set(null, joueur);
        r.getMethod("charger").invoke(null);
        assertEquals(10, r.getField("styleCombat").getInt(joueur));
        assertEquals(Map.of("8", List.of("ken_lune"), "10", List.of("juken_64")), barres);

        r.getField("styleCombat").setInt(joueur, 9);
        barres.put("9", List.of("ken_hfaille"));
        r.getMethod("charger").invoke(null);
        assertEquals(9, r.getField("styleCombat").getInt(joueur), "le Kenjutsu lourd, choisi depuis");
        assertEquals(List.of("ken_hfaille"), barres.get("9"));

        r.getField("jukenDeplace").setBoolean(joueur, false);
        r.getMethod("sauver").invoke(null);
        assertTrue(r.getField("jukenDeplace").getBoolean(joueur), "un fichier écrit par cette version porte toujours le repère");
    }

    /** Un effet que le second développeur n'a jamais vu demande aussi la sphère ; un mixin garde l'appel du jeu. */
    @Test
    void leTourbillonArreteLesEffetsNouveaux() throws Exception {
        String clip = "(L" + RAYON + ";)L" + MUR + ";", mur = "(L" + NIVEAU + ";L" + RAYON + ";)L" + MUR + ";";
        ClassNode niveau = classe(NIVEAU), pont = classe(K + "JukenPont");
        methode(niveau, ACC_PUBLIC, "clip", clip, new InsnNode(ACONST_NULL), new InsnNode(ARETURN));
        methode(pont, ACC_STATIC, "mur", mur, new TypeInsnNode(NEW, MUR), new InsnNode(DUP),
                new MethodInsnNode(INVOKESPECIAL, MUR, "<init>", "()V", false), new InsnNode(ARETURN));
        vieux.ranger(pont);
        for (ClassNode c : List.of(niveau, pont, classe(RAYON), classe(MUR))) neuf.ranger(c);
        for (String nom : List.of("EffetNouveau", "mixin/CameraMixin")) {
            ClassNode c = classe(K + nom);
            methode(c, ACC_PUBLIC | ACC_STATIC, "vise", mur, Code.objet(0), new VarInsnNode(ALOAD, 1),
                    new MethodInsnNode(INVOKEVIRTUAL, NIVEAU, "clip", clip, false), new InsnNode(ARETURN));
            neuf.ranger(c);
        }
        jouer(GreffeClient::effets);
        assertEquals(List.of(), journal.erreurs);
        for (String nom : List.of("EffetNouveau", "mixin/CameraMixin")) {
            Class<?> c = charger(K + nom), n = c.getClassLoader().loadClass(NIVEAU.replace('/', '.')), r = c.getClassLoader().loadClass(RAYON.replace('/', '.'));
            Object vu = c.getMethod("vise", n, r).invoke(null, n.getConstructor().newInstance(), null);
            assertEquals(nom.equals("EffetNouveau"), vu != null, nom);
        }
    }

    /** Un appel de l'ancien moteur que personne n'a remis arrête l'outil. */
    @Test
    void uneAccrocheOublieeEstUneErreur() {
        ClassNode clan = classe(K + "ClanFx"), avant = classe(K + "Techniques"), apres = classe(K + "Techniques");
        methode(clan, ACC_STATIC, "touches", "()V", new InsnNode(RETURN));
        methode(avant, ACC_STATIC, "tick", "()V", Code.statique(K + "ClanFx", "touches", "()V"), new InsnNode(RETURN));
        methode(apres, ACC_STATIC, "tick", "()V", new InsnNode(RETURN));
        vieux.ranger(clan);
        vieux.ranger(avant);
        neuf.ranger(clan);
        neuf.ranger(apres);
        jouer(GreffeClient::comparer);
        erreur("Techniques : appel « tick>ClanFx.touches »");
    }

    /** Un membre du moteur que la greffe appelle est ouvert, et seulement lui. */
    @Test
    void lesMembresAppelesSontOuverts() {
        ClassNode clan = classe(K + "ClanFx"), os = classe(K + "OsFx");
        methode(clan, ACC_STATIC, "dessine", "()V", Code.statique(K + "OsFx", "doux", "()V"), new InsnNode(RETURN));
        for (String nom : List.of("doux", "secret")) methode(os, ACC_PRIVATE | ACC_STATIC, nom, "()V", new InsnNode(RETURN));
        vieux.ranger(clan);
        neuf.ranger(clan);
        neuf.ranger(os);
        jouer(GreffeClient::acces);
        assertEquals(List.of(), journal.erreurs);
        assertEquals(ACC_STATIC, Code.methode(neuf.classe(K + "OsFx"), "doux").access);
        assertEquals(ACC_PRIVATE | ACC_STATIC, Code.methode(neuf.classe(K + "OsFx"), "secret").access);
    }

    private static String cas(int de, int a) {
        StringBuilder s = new StringBuilder();
        for (int i = de; i <= a; i++) s.append("vMode == ").append(i).append(" ? dessin").append(i).append("(vUv) : ");
        return s.toString();
    }

    private void shaders(String fonctionDuMoteur) {
        vieux.texte(SHADER, "vec4 eclat(vec2 q) { return vec4(0.0); }\n// ================= Juken\nvec4 dessin70(vec2 q) { return vec4(1.0); }\n"
                + "void main() {\n    vec4 f = " + cas(70, 80) + "vMode == 2 ? eclat(vUv) : vec4(0.0);\n}\n");
        neuf.texte(SHADER, "vec4 eclat(vec2 q) { return vec4(0.5); }\nvec4 " + fonctionDuMoteur + "(vec2 q) { return vec4(0.7); }\n"
                + "void main() {\n    vec4 f = vMode == 2 ? eclat(vUv) : vMode == 70 ? " + fonctionDuMoteur + "(vUv) : vec4(0.0);\n}\n");
    }

    @Test
    void lesDessinsDuShaderChangentDeNumero() {
        shaders("lance");
        jouer(GreffeClient::shader);
        assertEquals(List.of(), journal.erreurs);
        String s = neuf.texte(SHADER);
        assertTrue(s.contains("vec4 f = vMode == 100 ? dessin70(vUv) : "), s);
        assertTrue(s.contains("vMode == 110 ? dessin80(vUv) : vMode == 2 ? eclat(vUv) : vMode == 70 ? lance(vUv)"), s);
        assertTrue(s.contains("return vec4(0.5)") && !s.contains("return vec4(0.0)"), "les dessins du moteur restent les siens");
        assertTrue(s.indexOf("vec4 dessin70") < s.indexOf("void main()"));
    }

    @Test
    void unDessinDeMemeNomEstSignale() {
        shaders("dessin70");
        jouer(GreffeClient::shader);
        erreur("dessin70 existe des deux côtés");
    }

    /** Rien n'est remplacé : une ressource ou un son présents des deux côtés gardent la version du moteur. */
    @Test
    void lesRessourcesSeCompletent() {
        String icone = ASSETS + "textures/gui/technique/juken_64.png", son = ASSETS + "sounds/juken/paume.ogg";
        vieux.texte(icone, "ancienne");
        neuf.texte(icone, "nouvelle");
        vieux.texte(son, "paume");
        vieux.texte(SONS, "{\"coup\":{\"sounds\":[\"vieux\"]},\"juken.paume\":{\"sounds\":[\"shinoda_murasama:juken/paume\"]}}");
        neuf.texte(SONS, "{\"coup\":{\"sounds\":[\"neuf\"]}}");
        vieux.texte(MIXINS, "{\"client\":[\"CameraMixin\",\"RetireMixin\",\"SonDegatsMixin\"]}");
        neuf.texte(MIXINS, "{\"client\":[\"CameraMixin\"]}");
        jouer(GreffeClient::ressources);
        assertEquals(List.of(), journal.erreurs);
        assertEquals(List.of(), journal.alertes);
        assertEquals("nouvelle", neuf.texte(icone));
        assertEquals("paume", neuf.texte(son));
        assertTrue(neuf.texte(SONS).contains("neuf") && neuf.texte(SONS).contains("juken.paume") && !neuf.texte(SONS).contains("vieux"));
        assertTrue(neuf.texte(MIXINS).contains("SonDegatsMixin") && !neuf.texte(MIXINS).contains("RetireMixin"), "un mixin retiré par le moteur ne revient pas");
    }
}
