package fr.reborn.outil.combat;

import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Des sources de test compilées en mémoire : un moteur, un pont, et un essai joué sur le jar tissé. */
final class MoteurFactice {

    private MoteurFactice() { }

    /** Chemin → source, d'après un fichier des ressources de test ; {@code echanges} : texte à remplacer, puis son remplaçant. */
    static Map<String, String> sources(String fichier, String... echanges) throws Exception {
        String tout;
        try (var in = MoteurFactice.class.getResourceAsStream("/" + fichier)) {
            tout = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        for (int i = 0; i < echanges.length; i += 2) {
            if (!tout.contains(echanges[i])) throw new IllegalArgumentException(fichier + " ne contient pas : " + echanges[i]);
            tout = tout.replace(echanges[i], echanges[i + 1]);
        }
        Map<String, String> l = new LinkedHashMap<>();
        for (String bloc : tout.substring(tout.indexOf("\n---- ")).split("\n---- ")) {
            if (!bloc.isBlank()) l.put(bloc.substring(0, bloc.indexOf('\n')).trim(), bloc.substring(bloc.indexOf('\n') + 1));
        }
        return l;
    }

    static Jar moteur(String... echanges) throws Exception { return compiler(sources("moteur-factice.txt", echanges)); }

    /** Le moteur tel que le pont le voit pour se compiler : les noms que le tissage crée, et un membre privé qu'il ouvre. */
    private static Map<String, String> patrons() throws Exception {
        return sources("moteur-factice.txt", "private static void montre", "static void montre", "    boolean coup(LivingEntity", """
                    boolean degatsMoteur(LivingEntity p, LivingEntity t, float montant) { return false; }
                    static boolean visableMoteur(LivingEntity p, LivingEntity t) { return false; }
                    void tickMoteur(LivingEntity e, PState s) { }
                    boolean coup(LivingEntity""");
    }

    static Jar pont(String... echanges) throws Exception {
        Map<String, String> l = patrons();
        l.putAll(sources("pont-factice.txt", echanges));
        return compiler(l);
    }

    /** Compile {@code corps} dans le paquet du moteur, le joue sur le jar tissé et rend ce que le pont a reçu, puis ce qu'il a ajouté. */
    @SuppressWarnings("unchecked")
    static List<String> jouer(Jar tisse, String corps) throws Exception {
        Map<String, String> l = patrons();
        l.putAll(sources("pont-factice.txt"));
        l.put("fr/reborn/combat/Essai.java", """
                package fr.reborn.combat;
                import org.bukkit.Location;
                import org.bukkit.entity.LivingEntity;
                import org.bukkit.entity.Player;
                import org.bukkit.event.entity.EntityDamageEvent;
                import java.util.List;
                public final class Essai {
                    static final Player joueur = new Player() { };
                    static final LivingEntity pnj = new LivingEntity() { };
                    public static List<String> jouer() {
                        RebornCombat pl = new RebornCombat();
                        pl.onEnable();
                        Combat c = pl.combat;
                        c.bete.pl = pl;
                        PState s = new PState();
                        Location ici = new Location();
                        ici.proches = List.of(pnj);
                        List<String> recu = MoteurReborn.RECU;
                        recu.clear();
                        %s
                        return recu;
                    }
                }
                """.formatted(corps));
        Jar essai = compiler(l);
        Map<String, byte[]> classes = new LinkedHashMap<>(tisse.entrees);
        essai.entrees.forEach((n, b) -> { if (n.startsWith("fr/reborn/combat/Essai")) classes.put(n, b); });
        return (List<String>) charger(classes).loadClass("fr.reborn.combat.Essai").getMethod("jouer").invoke(null);
    }

    /** Un chargeur ordinaire : la machine virtuelle vérifie tout le code tissé, images comprises. */
    static ClassLoader charger(Map<String, byte[]> classes) {
        return new ClassLoader(MoteurFactice.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String nom) throws ClassNotFoundException {
                byte[] b = classes.get(nom.replace('.', '/') + ".class");
                if (b == null) throw new ClassNotFoundException(nom);
                return defineClass(nom, b, 0, b.length);
            }
        };
    }

    static Jar compiler(Map<String, String> sources) throws Exception {
        List<JavaFileObject> l = new ArrayList<>();
        sources.forEach((n, s) -> l.add(new SimpleJavaFileObject(URI.create("memoire:///" + n), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean i) { return s; }
        }));
        Map<String, ByteArrayOutputStream> sorties = new LinkedHashMap<>();
        var javac = ToolProvider.getSystemJavaCompiler();
        var dit = new DiagnosticCollector<JavaFileObject>();
        try (JavaFileManager f = new ForwardingJavaFileManager<JavaFileManager>(javac.getStandardFileManager(dit, null, StandardCharsets.UTF_8)) {
            @Override
            public JavaFileObject getJavaFileForOutput(Location ou, String classe, JavaFileObject.Kind k, FileObject voisin) {
                return new SimpleJavaFileObject(URI.create("memoire:///" + classe.replace('.', '/') + k.extension), k) {
                    @Override
                    public OutputStream openOutputStream() {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        sorties.put(classe.replace('.', '/') + ".class", b);
                        return b;
                    }
                };
            }

            /** Rien du disque hors du JDK : les sources factices se suffisent. */
            @Override
            public Iterable<JavaFileObject> list(Location ou, String paquet, java.util.Set<JavaFileObject.Kind> k, boolean tout) throws java.io.IOException {
                return ou == StandardLocation.CLASS_PATH ? List.of() : super.list(ou, paquet, k, tout);
            }
        }) {
            boolean compile = javac.getTask(null, f, dit, List.of("-proc:none", "-g", "-parameters"), null, l).call();
            if (!compile) throw new IllegalArgumentException(dit.getDiagnostics().toString());
        }
        Jar j = new Jar();
        sorties.forEach((n, b) -> j.entrees.put(n, b.toByteArray()));
        return j;
    }
}
