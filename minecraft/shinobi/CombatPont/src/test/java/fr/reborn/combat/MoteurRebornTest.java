package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import sun.reflect.ReflectionFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.MethodModel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MoteurRebornTest {

    /** Le service tel qu'il était avant la recharge maintenue (en ligne le 24/12). */
    interface AncienService {
        boolean recharger(org.bukkit.entity.Player p, boolean tenue);
    }

    /** Celui qui connaît la recharge et la garde, pas encore les emplacements de techniques. */
    interface SansEmplacements extends AncienService {
        double regenerer(org.bukkit.entity.Player p, double secondes);
        void garde(org.bukkit.entity.Player p, boolean levee);
        void geste(org.bukkit.entity.Player p, boolean enStyle, boolean enGeste);
    }

    /** Celui de la 1.72 : tout, sauf le stade du Sharingan. */
    interface SansDojutsu extends SansEmplacements {
        String refusTechnique(org.bukkit.entity.Player p, String id);
    }

    @Test
    void unShinobiCoreTropAncienFermeLeCombat() {
        assertTrue(MoteurReborn.complet(CombatService.class));
        assertFalse(MoteurReborn.complet(AncienService.class));
        assertFalse(MoteurReborn.complet(SansEmplacements.class));
        assertFalse(MoteurReborn.complet(SansDojutsu.class));
    }

    /**
     * Le pont, chargé à côté d'un ShinobiCore d'avant les emplacements : ni leurs méthodes, ni leurs types. La JVM vérifie
     * MoteurReborn d'un bloc avant sa première ligne : un seul type absent, et {@code complet} n'est jamais appelée.
     */
    private static final class AvantLesEmplacements extends ClassLoader {
        private static final String SERVICE = CombatService.class.getName();
        private static final Set<String> TYPES = Set.of(SERVICE + "$CatalogueCombat", SERVICE + "$TechniqueCombat"),
                METHODES = Set.of("catalogue", "refusTechnique", "lancee");

        AvantLesEmplacements() { super(MoteurRebornTest.class.getClassLoader()); }

        @Override
        protected Class<?> loadClass(String nom, boolean lier) throws ClassNotFoundException {
            if (TYPES.contains(nom)) throw new ClassNotFoundException(nom);
            if (!nom.startsWith("fr.reborn.combat.") && !nom.startsWith(SERVICE)) return super.loadClass(nom, lier);
            Class<?> deja = findLoadedClass(nom);
            if (deja != null) return deja;
            try (InputStream in = getResourceAsStream(nom.replace('.', '/') + ".class")) {
                byte[] b = in.readAllBytes();
                if (nom.equals(SERVICE)) {
                    ClassFile f = ClassFile.of();
                    b = f.transformClass(f.parse(b), ClassTransform.dropping(
                            e -> e instanceof MethodModel m && METHODES.contains(m.methodName().stringValue())));
                }
                return defineClass(nom, b, 0, b.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(nom, e);
            }
        }
    }

    @Test
    void faceAUnShinobiCoreDAvantLesEmplacements_leMessageSort_etLArretPasse() throws Exception {
        ClassLoader ancien = new AvantLesEmplacements();
        Class<?> plugin = ancien.loadClass(RebornCombat.class.getName()), combat = ancien.loadClass(Combat.class.getName());
        List<String> journal = new ArrayList<>();
        // un JavaPlugin ne se construit pas hors serveur : on le crée sans constructeur, avec seulement son journal
        Object p = ReflectionFactory.getReflectionFactory()
                .newConstructorForSerialization(plugin, Object.class.getDeclaredConstructor()).newInstance();
        Field logger = JavaPlugin.class.getDeclaredField("logger");
        logger.setAccessible(true);
        logger.set(p, journal(journal));

        Class<?> moteur = Class.forName(MoteurReborn.class.getName(), true, ancien);
        assertNotSame(MoteurReborn.class, moteur);
        Method demarrer = moteur.getDeclaredMethod("demarrer", plugin, combat), arreter = moteur.getDeclaredMethod("arreter");
        demarrer.setAccessible(true);
        arreter.setAccessible(true);
        demarrer.invoke(null, p, null);
        arreter.invoke(null);
        assertEquals(List.of("ShinobiCore ne fournit pas CombatService (version trop ancienne ?) : combat fermé."), journal);
    }

    private static Logger journal(List<String> lignes) {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { lignes.add(r.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        });
        return l;
    }
}
