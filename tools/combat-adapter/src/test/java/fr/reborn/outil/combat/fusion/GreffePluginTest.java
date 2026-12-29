package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Jar;
import fr.reborn.outil.combat.Journal;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La greffe jouée sur deux petits moteurs inventés, puis chaque accroche appelée pour de bon : la machine virtuelle vérifie tout. */
class GreffePluginTest {

    private static final String P = "fr/shinoda/murasama/";
    private static final String VIEUX_REGLAGES = "energie:\n  cout:\n    div_flux: 30\n    juken_64: 45               # Les 64 Poings\n    juken_lions: 75\n",
            REGLAGES = "energie:\n  passive: 1.5\n  cout:\n    div_flux: 25   # moins cher\n\n# Garde\ngarde:\n  cout: 14\n";

    @TempDir
    static Path dossier;
    private static Jar moteur, clans;
    private final Journal journal = new Journal();
    private final Jar monde = new Jar(), neuf = new Jar(), vieux = new Jar();
    private ClassLoader chargeur;
    private Object joueur, combat, etat, coup, jeu, rendu;

    // ------------------------------------------------------------------ outils

    @BeforeAll
    static void compiler() throws Exception {
        moteur = compiler("neuf", "monde", "commun", "moteur");
        clans = compiler("vieux", "monde", "commun", "clans");
    }

    /** Le jeu factice d'un côté, les deux livraisons de l'autre. */
    @BeforeEach
    void moteurs() {
        moteur.entrees.forEach((n, b) -> (n.startsWith(P) && !n.equals(P + "Dit.class") ? neuf : monde).entrees.put(n, b));
        clans.entrees.forEach((n, b) -> { if (!monde.a(n)) vieux.entrees.put(n, b); });
        neuf.texte("plugin.yml", "usage: /murasama <style|points|info>\n");
        neuf.texte("config.yml", REGLAGES);
        vieux.texte("config.yml", VIEUX_REGLAGES);
    }

    /** Les sources du fichier de test qui commencent par un de ces dossiers. */
    private static Jar compiler(String nom, String... parties) throws Exception {
        String tout;
        try (var in = GreffePluginTest.class.getResourceAsStream("/clans-factices.txt")) { tout = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
        Path sources = dossier.resolve(nom + "-src"), classes = Files.createDirectories(dossier.resolve(nom));
        List<String> args = new ArrayList<>(List.of("-proc:none", "-nowarn", "-encoding", "UTF-8", "-cp", classes.toString(), "-d", classes.toString()));
        for (String bloc : tout.split("\n---- ")) {
            String chemin = bloc.substring(0, bloc.indexOf('\n'));
            if (Arrays.stream(parties).noneMatch(p -> chemin.startsWith(p + "/"))) continue;
            Path f = sources.resolve(chemin.substring(chemin.indexOf('/') + 1));
            Files.createDirectories(f.getParent());
            Files.writeString(f, bloc.substring(bloc.indexOf('\n') + 1));
            args.add(f.toString());
        }
        ByteArrayOutputStream dit = new ByteArrayOutputStream();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, dit, args.toArray(String[]::new)), dit::toString);
        Jar j = new Jar();
        try (var l = Files.walk(classes)) {
            for (Path f : l.filter(Files::isRegularFile).sorted().toList()) j.entrees.put(classes.relativize(f).toString().replace('\\', '/'), Files.readAllBytes(f));
        }
        return j;
    }

    private void greffer() throws Exception {
        new GreffePlugin(vieux).appliquer(neuf, journal);
        assertEquals(List.of(), journal.erreurs);
        chargeur = chargeur();
        for (String n : neuf.classes()) classe(n.substring(P.length())).getDeclaredMethods();   // oblige la vérification de chaque classe
        joueur = Proxy.newProxyInstance(chargeur, new Class<?>[] {chargeur.loadClass("org.bukkit.entity.Player")},
                (o, m, a) -> m.isDefault() ? InvocationHandler.invokeDefault(o, m, a) : null);
        combat = nouveau("Combat");
        etat = nouveau("PState");
        coup = classe("Move").getConstructor(String.class).newInstance("ken_x1");
        jeu = nouveau("ShinodaMurasama");
    }

    private ClassLoader chargeur() {
        return new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String n) throws ClassNotFoundException {
                String f = n.replace('.', '/') + ".class";
                byte[] b = neuf.entrees.getOrDefault(f, monde.entrees.get(f));
                if (b == null) throw new ClassNotFoundException(n);
                return defineClass(n, b, 0, b.length);
            }
        };
    }

    private Class<?> classe(String nom) throws Exception { return Class.forName(nom.contains(".") ? nom : "fr.shinoda.murasama." + nom, true, chargeur); }

    private Object nouveau(String nom) throws Exception { return classe(nom).getConstructor().newInstance(); }

    @SuppressWarnings("unchecked")
    private <T extends Collection<String>> T dit(String champ) throws Exception { return (T) classe("Dit").getField(champ).get(null); }

    /** Appelle « Classe.methode » quand {@code oui} (séparés par des espaces) répondent oui, et rend ce qui s'est dit. */
    private String jouer(String ou, String oui, Object... args) throws Exception {
        String[] n = ou.split("\\.");
        Method m = Arrays.stream(classe(n[0]).getDeclaredMethods()).filter(x -> x.getName().equals(n[1]) && x.getParameterCount() == args.length).findFirst().orElseThrow();
        m.setAccessible(true);
        dit("L").clear();
        dit("OUI").clear();
        dit("OUI").addAll(List.of(oui.split(" ")));
        rendu = m.invoke(n[0].equals("Combat") ? combat : n[0].equals("ShinodaMurasama") ? jeu : n[0].equals("Arts") ? lire(combat, "arts") : null, args);
        return String.join(" ", dit("L"));
    }

    private static Object lire(Object o, String champ) throws Exception {
        var f = o.getClass().getDeclaredField(champ);
        f.setAccessible(true);
        return f.get(o);
    }

    // ------------------------------------------------------------------ essais

    @Test
    void uneAutreLivraisonEstRefusee() {
        new GreffePlugin(new Jar()).appliquer(neuf, journal);
        assertEquals(5, journal.erreurs.size());
        assertTrue(journal.erreurs.getFirst().contains("Hakke : absente du jar des clans"));
    }

    @Test
    void leJukenPrendLePremierNumeroLibre() throws Exception {
        greffer();
        var noms = classe("Weapon").getDeclaredField("NOMS");
        noms.setAccessible(true);
        assertArrayEquals(new String[] {"8", "Kenjutsu lourd", "Juken"}, Arrays.copyOfRange((String[]) noms.get(null), 8, 11));
        assertEquals("Juken.modele", jouer("Weapon.modele", "", 10));
        assertEquals("moteur.modele 9", jouer("Weapon.modele", "", 9));
        jouer("Weapon.styleParNom", "", "juken");
        assertEquals(10, rendu);
        assertEquals("Uchiha.entree byakugan", jouer("Combat.onInput", "", joueur, new byte[] {10}));
        assertEquals("Uchiha.entree armure", jouer("Combat.onInput", "", joueur, new byte[] {9}));
        assertEquals("Uchiha.entree", jouer("Combat.onInput", "", joueur, new byte[] {11}));
        jouer("Uchiha.style", "Weapon.holdingJuken", joueur);
        assertEquals(10, rendu);
        jouer("Uchiha.style", "Weapon.holdingLourd Weapon.holdingKen", joueur);
        assertEquals(9, rendu);
        jouer("Weapon.init", "", (Object) null);
        assertEquals("marque NamespacedKey[a=shinodamurasama, b=juken] shinoda_murasama:juken", jouer("Weapon.createJuken", ""));
    }

    @Test
    void lesTouchesPassentDAbordParLesClans() throws Exception {
        greffer();
        assertEquals("Uchiha.entree", jouer("Combat.onInput", "Uchiha.entree", joueur, new byte[] {4}));
        assertEquals("Juken.inputX moteur.clicGauche", jouer("Combat.clicGauche", "", joueur, etat, 0));
        assertEquals("Juken.inputX", jouer("Combat.clicGauche", "Juken.inputX", joueur, etat, 0));
        assertEquals("Juken.fireY", jouer("Combat.lanceR", "Juken.fireY", joueur, etat, 0));
        assertEquals("Uchiha.technique Hakke.arrete moteur.technique", jouer("Combat.technique", "", joueur, etat, "x"));
        assertEquals("Uchiha.technique", jouer("Combat.technique", "Uchiha.technique", joueur, etat, "x"));
        assertEquals("Uchiha.technique Hakke.arrete", jouer("Combat.technique", "Hakke.arrete", joueur, etat, "x"));
        jouer("Combat.breakerOf", "Weapon.holdingJuken", joueur);
        assertEquals("charge", rendu);
        jouer("Combat.blackFlashOf", "Weapon.holdingJuken", joueur);
        assertEquals("bf_juken", rendu);
        jouer("Combat.taijutsu", "Weapon.holdingJuken Weapon.holdingFists", joueur);
        assertEquals(false, rendu);
        assertEquals("Juken.anticipe Tomoe.suite", jouer("Combat.annonceSuite", "Juken.anticipe", joueur, etat));
        assertEquals(Map.of("course", "juken"), lire(combat, "SPRINT_R"));
        assertEquals(Map.of("lourd", "juken"), lire(combat, "R_KIND"));
    }

    @Test
    void unCoupEstRemplaceAvantDEtrePaye() throws Exception {
        greffer();
        assertEquals("Tomoe.remplace moteur.paie ken_x1 Tomoe.anim", jouer("Combat.start", "", joueur, etat, coup, "", 1F));
        assertEquals("Uchiha.tick Hakke.tick moteur.tickFighter Tomoe.avance moteur.arts Uchiha.pas moteur.tickMove", jouer("Combat.tickFighter", "", joueur, etat));
        assertEquals("Uchiha.frappe moteur.doHits Pnj.stun 5 3 Hakke.intouchable Uchiha.jutsuEnCours moteur.stun Juken.son Juken.son",
                jouer("Combat.doHits", "", joueur, etat, coup, 3));
        assertEquals("Uchiha.frappe", jouer("Combat.doHits", "Uchiha.frappe", joueur, etat, coup, 3));
        assertEquals("Uchiha.jutsu", jouer("Combat.jutsu", "Uchiha.jutsu", coup));
        jouer("Combat.finSignes", "Uchiha.jutsu", coup);
        assertEquals(42, rendu);
        assertEquals("Juken.ascension moteur.ascension", jouer("Combat.ascension", "", coup));
    }

    @Test
    void lEsquiveEtLaGardeSuiventLesTomoe() throws Exception {
        greffer();
        assertEquals("Tomoe.bloque Tomoe.esquive", jouer("Combat.dodge", "Tomoe.bloque", joueur, etat, 1, false));
        assertEquals("Tomoe.bloque Tomoe.esquive", jouer("Combat.dodge", "", joueur, null, 1, false));
        assertEquals("Tomoe.bloque moteur.retenue Tomoe.esquive", jouer("Combat.dodge", "", joueur, etat, 1, true));
        assertEquals("Tomoe.bloque Tomoe.animEsquive Tomoe.trainee Tomoe.esquive", jouer("Combat.dodge", "", joueur, etat, 1, false));
        assertEquals("Uchiha.captif", jouer("Combat.guard", "Uchiha.captif", joueur, etat, true));
        assertEquals("Uchiha.captif Hakke.captif", jouer("Combat.guard", "Hakke.captif", joueur, etat, true));
        assertEquals("Uchiha.captif Hakke.captif moteur.guard false", jouer("Combat.guard", "Uchiha.captif Hakke.captif", joueur, etat, false));
        assertEquals("Hakke.intouchable", jouer("Combat.stun", "Hakke.intouchable", joueur, 1, true));
        assertEquals("Hakke.intouchable Uchiha.jutsuEnCours", jouer("Combat.stun", "Uchiha.jutsuEnCours", joueur, 1, true));
        assertEquals("Hakke.intouchable moteur.freeze", jouer("Combat.freeze", "", joueur, 1));
        jouer("Combat.stunned", "Uchiha.captif", joueur);
        assertEquals(true, rendu);
        assertEquals("Hakke.oublier moteur.release", jouer("Combat.release", "", joueur, etat));
        assertEquals("Hakke.oublier Uchiha.adieu moteur.cleanup", jouer("Combat.cleanup", "", joueur));
        assertEquals("Uchiha.avantDegats Hakke.pare moteur.onDamage", jouer("Combat.onDamage", "", classe("org.bukkit.event.entity.EntityDamageEvent").getConstructor().newInstance()));
        assertEquals("Uchiha.avantDegats Hakke.pare", jouer("Combat.onDamage", "Hakke.pare", (Object) null));
        Object recul = classe("io.papermc.paper.event.entity.EntityKnockbackEvent").getConstructor().newInstance();
        assertEquals("Hakke.ancree", jouer("Combat.onKnockback", "Hakke.ancree", recul));
        assertEquals(true, lire(recul, "annule"));
    }

    /** La sphère arrête tous les rayons du moteur, même dans une technique que le second développeur n'a jamais vue ; jamais le sol. */
    @Test
    void leTourbillonArreteTousLesRayons() throws Exception {
        greffer();
        Object ici = classe("org.bukkit.Location").getConstructor().newInstance();
        assertEquals("Hakke.rayon", jouer("Arts.neuf", "", joueur));
        assertEquals("Hakke.visee", jouer("Arts.neuve", "", joueur));
        assertEquals("jeu.rayon", jouer("Envol.sol", "", joueur));
        assertEquals("Hakke.part Hakke.rayonSol", jouer("Combat.chemin", "", ici, null, 1.0, false));
        assertEquals("Hakke.rayonMuet Hakke.masque", jouer("Combat.degage", "", ici, null));
        assertEquals("Hakke.rayonMuet Hakke.masque", jouer("Combat.souffleZone", "", ici));
        assertEquals("Hakke.rayonMuet", jouer("Combat.contact", "", ici));
        assertEquals("Hakke.coupe moteur.murs", jouer("Arts.coupe", "", ici, null));
        assertEquals("Hakke.coupe", jouer("Arts.coupe", "Hakke.coupe", ici, null));
        assertEquals("moteur.murs", jouer("Arts.mure", "", ici, null));
    }

    @Test
    void lesNouvellesTechniquesGardentLeurEtourdissement() throws Exception {
        greffer();
        for (String m : List.of("astre", "etau", "eclats", "dards")) assertEquals("sans", jouer("Arts." + m, "", joueur), m);
        assertEquals("sans sans", jouer("Arts.jugement", "", joueur));
        assertEquals("moteur.etourdit", jouer("Arts.nouvelle", "", joueur));
        for (String m : List.of("lanceAiguilles", "lanceColosse", "lanceSteles", "lanceMachoire", "rayonRaiton", "eclateOrbe")) assertEquals("sans", jouer("Combat." + m, "", joueur), m);
        assertEquals("sans", jouer("Combat.foudroie", "", joueur, 1, 1F));
        assertEquals("retient", jouer("Combat.lanceCloche", "", joueur));
        assertTrue(jouer("Combat.lanceNeuve", "", joueur).endsWith("moteur.stun"));
    }

    @Test
    void lesClansReconnaissentLeNouveauMoteur() throws Exception {
        greffer();
        jouer("Envol.jutsu", "", "clan_uchiha_boule");
        assertEquals(true, rendu);
        jouer("Tomoe.style", "", coup);
        assertEquals(true, rendu);
        for (String[] t : new String[][] {{"ken_neuve", "false"}, {"ken_neuv", "true"}, {"katon_boule", "true"}, {"clan_sienne", "true"}}) {
            jouer("Tomoe.style", "", classe("Move").getConstructor(String.class).newInstance(t[0]));
            assertEquals(Boolean.valueOf(t[1]), rendu, t[0]);
        }
        Object foudre = classe("Move").getConstructor(String.class).newInstance("kaminari_sphere");
        var move = etat.getClass().getDeclaredField("move");
        move.setAccessible(true);
        move.set(etat, foudre);
        assertEquals("nature raiton_sphere", jouer("Hakke.retient", "", combat, joueur, etat));
    }

    @Test
    void portesEtCommandes() throws Exception {
        greffer();
        assertEquals("Juken.est Juken.part", jouer("Os.part", "Juken.est", joueur, coup, 1));
        assertEquals("Juken.est Os.part", jouer("Os.part", "", joueur, coup, 1));
        assertEquals("Hakke.regle Hakke.cibles", jouer("Os.cibles", "Hakke.regle", combat, joueur, null, null, coup, 1));
        assertEquals("Juken.est Juken.impact 1.5 4", jouer("Os.impact", "Juken.est", combat, joueur, 1.5F, 9F, 4, true, true, true, coup));
        assertEquals("moteur.reglages Hakke.couts Uchiha.couts", jouer("ShinodaMurasama.loadSettings", ""));
        assertEquals("Tomoe.commande", jouer("ShinodaMurasama.onCommand", "Tomoe.commande", null, null, null, new String[] {"a"}));
        assertTrue(jouer("ShinodaMurasama.onCommand", "", null, null, null, new String[] {"a"}).startsWith("Tomoe.commande moteur.commande traduit"));
        assertTrue(dit("L").toString().contains("<shikotsumyaku|juken|aucun>"));
        jouer("ShinodaMurasama.onTabComplete", "", null, null, null, new String[] {"a"});
        assertEquals(List.of("juken", "tomoe"), rendu);
        jouer("Combat.pitchJutsu", "", joueur);
        assertEquals(7F, rendu);
        assertTrue(neuf.texte("plugin.yml").contains("<style|tomoe <1-3>|cauchemar|points|info>"));
    }

    @Test
    void lesListesDuMoteurSeTerminentParLesClans() throws Exception {
        greffer();
        assertEquals(List.of("moteur.techniques", "style 10", "Hakke.competences", "Uchiha.competences"), initialiser("Techniques"));
        assertEquals(List.of("moteur.coups", "Juken.coups", "Uchiha.coups"), initialiser("Move"));
    }

    private List<String> initialiser(String nom) throws Exception {
        chargeur = chargeur();
        classe(nom);
        return List.copyOf(dit("L"));
    }

    // ------------------------------------------------------------------ prix et oublis

    @Test
    void lesPrixSAjoutentSansToucherAuReste() {
        String avec = new GreffePlugin(vieux) { { j = journal; } }.prix(VIEUX_REGLAGES, REGLAGES);
        assertEquals(List.of(), journal.erreurs);
        assertTrue(avec.contains("    div_flux: 25   # moins cher\n    juken_64: 45               # Les 64 Poings\n    juken_lions: 75\n\n# Garde\n"), avec);
        assertFalse(avec.contains("div_flux: 30"));
    }

    /** Le second développeur livre une nouvelle version, avec un appel de plus vers ses classes. */
    @Test
    void uneAccrocheInconnueEstUneErreur() {
        ClassNode c = vieux.classe(P + "Combat");
        MethodNode m = new MethodNode(Opcodes.ACC_STATIC, "nouveau", "()V", null, null);
        for (int i = 0; i < 2; i++) m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, P + "Juken", "coups", "()V", false));
        m.instructions.add(new InsnNode(Opcodes.RETURN));
        c.methods.add(m);
        vieux.ranger(c);
        new GreffePlugin(vieux).appliquer(neuf, journal);
        assertEquals(List.of("Juken.coups : appelé 2 fois par l'ancien moteur, 1 par le nouveau ; accroche à ajouter à la greffe"), journal.erreurs);
    }

    @Test
    void uneAccrochePerdueEstUneErreur() throws Exception {
        String source = "fr/shinoda/murasama/Combat.class";
        byte[] moteur = neuf.entrees.get(source);
        neuf.entrees.put(source, new String(moteur, StandardCharsets.ISO_8859_1).replace("clicGauche", "clicDroite").getBytes(StandardCharsets.ISO_8859_1));
        byte[] hakke = vieux.entrees.get("fr/shinoda/murasama/Hakke.class");
        vieux.entrees.put("fr/shinoda/murasama/Hakke.class", new String(hakke, StandardCharsets.ISO_8859_1).replace("intouchable", "intouchably").getBytes(StandardCharsets.ISO_8859_1));
        new GreffePlugin(vieux).appliquer(neuf, journal);
        assertTrue(journal.erreurs.stream().anyMatch(e -> e.contains("Combat.clicGauche") && e.contains("introuvable")), journal.erreurs::toString);
        assertTrue(journal.erreurs.stream().anyMatch(e -> e.contains("Hakke.intouchable") && e.contains("absente du jar des clans")), journal.erreurs::toString);
        assertEquals(2, journal.erreurs.size(), journal.erreurs::toString);
    }
}
