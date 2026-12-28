package fr.reborn.hud.lumiere;

import fr.reborn.hud.menu.character.scene.SceneCamera;
import fr.reborn.hud.meteo.MeteoClient;
import fr.reborn.hud.meteo.MeteoCourbes;
import fr.reborn.hud.ui.EcranOpaque;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Seule porte de {@code reborn-hud} vers le mod <b>Reborn Light</b> ({@code reborn-light} : ombres du soleil, lumière des
 * lampes, et aux niveaux Complète et Cinéma ciel, nuages, pluie, neige et eau ; docs/technique/LUMIERE.md). Le mod est livré à part et peut être absent : rien n'est compilé contre
 * lui, sa classe {@code LumiereReborn} est lue par son nom, comme {@code armes/ArmesLien} le fait pour le combat.
 *
 * <p>Sans le mod, sans cette classe ou après une erreur : une ligne au journal, {@link #present()} devient faux, la page
 * « Lumière » des Paramètres disparaît, et le jeu continue comme avant.
 *
 * <p>En lumière Normale, rien n'est calculé ni demandé au mod pendant le jeu. En Améliorée, à chaque tick, une seule chose
 * lui est dite : combien notre météo voile le soleil ({@link LumiereRegles#voile}) ; et une seule lui est demandée :
 * l'inclinaison du soleil, pour nos rayons ({@link #inclinaison()}).
 *
 * <p>En Complète et en Cinéma, le mod dessine la météo mais ne la choisit jamais : à chaque tick il reçoit la nôtre (type, force,
 * distance de vue), notre vent, et si une scène cache le monde ({@link #dire}). {@link #prendMeteo()} dit alors à
 * {@code reborn-hud} de retirer ses propres visuels.
 */
public final class LumiereLien {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/lumiere");

    public static final String MOD = "reborn-light";
    private static final String CLASSE = "com.reborn.light.LumiereReborn";
    /** Version de l'entente écrite dans les deux mods : une autre valeur, et on ne se parle pas. */
    private static final int PROTOCOLE = 2;

    public static final int NORMALE = 0, AMELIOREE = 1, COMPLETE = 2, CINEMA = 3;
    public static final String OMBRES = "ombres", LAMPES = "lampes", LUEUR = "lueur", NETTETE = "nettete";
    /** Niveaux Complète et Cinéma seulement. {@code FINESSE} : 0 automatique, 1 pleine, 2 qualité, 3 vitesse. */
    public static final String NUAGES = "nuages", EAU = "eau", VEGETATION = "vegetation", FINESSE = "finesse";
    /** Valeurs d'origine du mod (sa classe {@code Config}), rendues par « Réinitialiser la section ». */
    private static final Map<String, Integer> ORIGINE = Map.of(OMBRES, 1, LAMPES, 100, LUEUR, 100, NETTETE, 0,
        NUAGES, 1, EAU, 1, VEGETATION, 1, FINESSE, 0);

    /** Entre deux envois d'un curseur tenu à la souris (le mod écrit son fichier à chaque envoi). */
    private static final int TICKS_ENVOI = 4;

    private static final boolean INSTALLE = FabricLoader.getInstance().isModLoaded(MOD);

    private static Acces acces;
    private static boolean cherche;
    private static float inclinaison;
    private static boolean prendMeteo;
    /** Dernier choix lu dans le mod ({@link #niveau()}) : le tick n'a rien d'autre à regarder en Normale. -1 : pas encore lu. */
    private static int niveauConnu = -1;
    /** Réglages choisis à l'écran et pas encore envoyés. */
    private static final Map<String, Integer> ATTENTE = new LinkedHashMap<>();
    private static int repos;

    private LumiereLien() {}

    public static void init() {
        if (INSTALLE) ClientTickEvents.END_CLIENT_TICK.register(LumiereLien::tick);
    }

    private static void tick(Minecraft mc) {
        Acces a = acces();
        if (a == null) return;
        // relu hors de Normale seulement : le mod peut y repasser de lui-même (carte qui refuse, pannes répétées)
        int n = niveauConnu == NORMALE ? NORMALE : niveau();
        if (n < COMPLETE) prendMeteo = false;
        if (n != NORMALE) {
            try {
                if (n == AMELIOREE) {
                    float v = mc.level == null ? 0f : LumiereRegles.voile(MeteoClient.type(), MeteoClient.intensite());
                    a.voile.invokeExact(v);
                } else {
                    dire(a, mc);
                }
                float i = (float) a.inclinaison.invokeExact();
                inclinaison = i > -90f && i < 90f ? i : 0f;   // NaN compris
            } catch (Throwable t) {
                perdu("tick", t);
                return;
            }
        }
        if (repos > 0) repos--;
        else if (!ATTENTE.isEmpty()) envoyer();
    }

    /** Complète et Cinéma : la météo de ce tick, telle que le mod doit la dessiner, puis s'il s'en charge vraiment. */
    private static void dire(Acces a, Minecraft mc) throws Throwable {
        ClientLevel monde = mc.level;
        byte type = MeteoClient.CLAIR;
        float force = 0f, vue = 0f;
        if (monde != null) {
            type = MeteoClient.type();
            force = MeteoClient.intensite();
            if (type != MeteoClient.CLAIR && force > 0f) {
                vue = MeteoCourbes.fin(type, force, MeteoCourbes.AIR, mc.options.getEffectiveRenderDistance() * 16f);
            } else {
                // serveur sans notre météo (celui des constructeurs) : la pluie du monde, sinon on l'entendrait sans la voir
                force = monde.getRainLevel(1f);
                type = force > 0f ? MeteoClient.PLUIE : MeteoClient.CLAIR;
            }
        }
        a.meteo.invokeExact((int) type, force, vue);
        a.vent.invokeExact((float) MeteoClient.angleVent(), LumiereRegles.vent(type, force));
        boolean scene = SceneCamera.active();
        a.scene.invokeExact(scene);
        // monde caché (menu opaque, vide noir) : le mod peut dire qu'il ne dessine rien, mais ce n'est pas à notre météo de revenir
        if (monde == null) prendMeteo = false;
        else if (!scene && !EcranOpaque.mondeCache()) prendMeteo = (boolean) a.prendMeteo.invokeExact();
    }

    /* ================================================================ état */

    /** Le mod est dans le pack (il peut ne pas s'accorder avec nous : {@link #present()}). */
    public static boolean installe() { return INSTALLE; }

    /** Le mod est dans le pack et parle la même entente que nous. */
    public static boolean present() { return acces() != null; }

    /** Faux : la lumière améliorée ne peut pas tourner ici ({@link #raison()} dit pourquoi). */
    public static boolean disponible() {
        Acces a = acces();
        if (a == null) return false;
        try {
            return (boolean) a.disponible.invokeExact();
        } catch (Throwable t) {
            perdu("disponible", t);
            return false;
        }
    }

    /** Phrase courte à montrer au joueur, vide si tout va bien. */
    public static String raison() {
        Acces a = acces();
        if (a == null) return "";
        try {
            String r = (String) a.raison.invokeExact();
            return r == null ? "" : r;
        } catch (Throwable t) {
            perdu("raison", t);
            return "";
        }
    }

    /** Choix enregistré, de {@link #NORMALE} à {@link #CINEMA}. */
    public static int niveau() {
        Acces a = acces();
        if (a == null) return NORMALE;
        try {
            int n = (int) a.niveau.invokeExact();
            niveauConnu = n;
            if (n == NORMALE) inclinaison = 0f;
            return n;
        } catch (Throwable t) {
            perdu("niveau", t);
            return NORMALE;
        }
    }

    /** Le plus haut niveau que cette machine peut afficher ; {@link #raison()} ou la page « Lumière » dit pourquoi pas plus. */
    public static int niveauMax() {
        Acces a = acces();
        if (a == null) return NORMALE;
        try {
            return (int) a.niveauMax.invokeExact();
        } catch (Throwable t) {
            perdu("niveauMax", t);
            return NORMALE;
        }
    }

    /** Applique tout de suite et enregistre ; le terrain est refait (courte saccade). */
    public static void niveau(int n) {
        Acces a = acces();
        if (a == null) return;
        try {
            a.choisirNiveau.invokeExact(n);
        } catch (Throwable t) {
            perdu("niveau(int)", t);
            return;
        }
        niveau();   // ce que le mod a vraiment gardé
    }

    /** Le mod dessine vraiment, quel que soit son niveau. */
    public static boolean dessine() {
        Acces a = acces();
        if (a == null) return false;
        try {
            return (boolean) a.dessine.invokeExact();
        } catch (Throwable t) {
            perdu("dessine", t);
            return false;
        }
    }

    /** Degrés dont le soleil penche vers le sud, relus une fois par tick hors de Normale ; 0 si le mod ne dessine pas. */
    public static float inclinaison() { return inclinaison; }

    /**
     * Le mod dessine lui-même ciel, nuages et précipitations (Complète, Cinéma) : nos visuels de météo s'effacent, les sons et
     * le brouillard restent. Relu une fois par tick : s'il s'arrête (panne, pack de shaders, choix du joueur), ils reviennent au tick
     * suivant. Toujours faux en Normale et en Améliorée.
     */
    public static boolean prendMeteo() { return prendMeteo; }

    /** Un éclair décidé par notre météo : le mod en dessine un, ramifié, au loin. Le tonnerre reste à nous. */
    public static void eclair(float force) {
        Acces a = acces;
        if (a == null || !prendMeteo) return;
        try {
            a.eclair.invokeExact(force);
        } catch (Throwable t) {
            perdu("eclair", t);
        }
    }

    /**
     * Une scène remplace le monde par un vide noir, ou le rend ({@link SceneCamera}, redit à chaque tick). Dit sans attendre le
     * tick : sinon le ciel du mod passerait quelques images dans le noir, et manquerait quelques images au retour.
     */
    public static void scene(boolean cachee) {
        Acces a = acces;
        if (a == null || niveauConnu < COMPLETE) return;
        try {
            a.scene.invokeExact(cachee);
        } catch (Throwable t) {
            perdu("scene", t);
        }
    }

    /** Temps de carte graphique de la dernière image mesurée par le mod, 0 sans mesure (bancs). */
    public static long tempsCarteNanos() {
        Acces a = acces();
        if (a == null) return 0L;
        try {
            return (long) a.tempsCarte.invokeExact();
        } catch (Throwable t) {
            perdu("tempsCarteNanos", t);
            return 0L;
        }
    }

    /* ================================================================ réglages */

    /** Valeur d'un réglage ({@link #OMBRES}, {@link #LAMPES}, {@link #NUAGES}…) ; -1 s'il n'existe pas. */
    public static int reglage(String cle) {
        Integer v = ATTENTE.get(cle);
        if (v != null) return v;
        Acces a = acces();
        if (a == null) return -1;
        try {
            return (int) a.reglage.invokeExact(cle);
        } catch (Throwable t) {
            perdu("reglage", t);
            return -1;
        }
    }

    /**
     * Change un réglage. Un curseur tenu à la souris en envoie des dizaines : le premier part tout de suite, les suivants
     * au plus tous les {@value #TICKS_ENVOI} ticks, et le dernier part toujours.
     */
    public static void reglage(String cle, int v) {
        if (acces() == null) return;
        ATTENTE.put(cle, v);
        if (repos == 0) envoyer();
    }

    /** Lumière Normale, et les réglages comme à la livraison du mod. */
    public static void reinitialiser() {
        if (acces() == null) return;
        ATTENTE.putAll(ORIGINE);
        envoyer();
        niveau(NORMALE);
    }

    private static void envoyer() {
        Acces a = acces;
        repos = TICKS_ENVOI;
        try {
            if (a != null) {
                for (Map.Entry<String, Integer> e : ATTENTE.entrySet()) {
                    a.regler.invokeExact(e.getKey(), (int) e.getValue());
                }
            }
        } catch (Throwable t) {
            perdu("reglage(String, int)", t);
        }
        ATTENTE.clear();
    }

    /* ================================================================ lecture du mod */

    private static Acces acces() {
        if (cherche) return acces;
        cherche = true;
        if (!INSTALLE) return null;
        try {
            acces = new Acces();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOG.warn("Reborn Light est installé mais ne s'accorde pas avec ce reborn-hud ({}) : réglage « Lumière » caché.",
                e.toString());
        }
        return acces;
    }

    /** Une fois par partie : on n'appelle plus le mod, le réglage disparaît. */
    private static void perdu(String quoi, Throwable t) {
        if (acces == null) return;
        acces = null;
        inclinaison = 0f;
        prendMeteo = false;
        ATTENTE.clear();
        LOG.warn("Reborn Light : « {} » a échoué, réglage « Lumière » caché jusqu'au prochain démarrage.", quoi, t);
    }

    /** Les méthodes de {@code LumiereReborn}, trouvées une fois. */
    private static final class Acces {

        private static final MethodHandles.Lookup ICI = MethodHandles.lookup();

        final MethodHandle disponible, raison, niveau, niveauMax, choisirNiveau, dessine, prendMeteo, reglage, regler,
            inclinaison, voile, meteo, vent, eclair, scene, tempsCarte;

        Acces() throws ReflectiveOperationException {
            Class<?> c = Class.forName(CLASSE, true, LumiereLien.class.getClassLoader());
            Field f = c.getDeclaredField("PROTOCOLE");
            f.setAccessible(true);
            int p = f.getInt(null);
            if (p != PROTOCOLE) throw new NoSuchFieldException("entente n° " + p + ", attendue n° " + PROTOCOLE);
            disponible = methode(c, boolean.class, "disponible");
            raison = methode(c, String.class, "raison");
            niveau = methode(c, int.class, "niveau");
            niveauMax = methode(c, int.class, "niveauMax");
            choisirNiveau = methode(c, void.class, "niveau", int.class);
            dessine = methode(c, boolean.class, "dessine");
            prendMeteo = methode(c, boolean.class, "prendMeteo");
            reglage = methode(c, int.class, "reglage", String.class);
            regler = methode(c, void.class, "reglage", String.class, int.class);
            inclinaison = methode(c, float.class, "inclinaisonSoleil");
            voile = methode(c, void.class, "voile", float.class);
            meteo = methode(c, void.class, "meteo", int.class, float.class, float.class);
            vent = methode(c, void.class, "vent", float.class, float.class);
            eclair = methode(c, void.class, "eclair", float.class);
            scene = methode(c, void.class, "scene", boolean.class);
            tempsCarte = methode(c, long.class, "tempsCarteNanos");
        }

        /** Le type rendu est vérifié ici : {@code invokeExact} refuserait toute différence plus tard. */
        private static MethodHandle methode(Class<?> c, Class<?> rend, String nom, Class<?>... params)
                throws ReflectiveOperationException {
            Method m = c.getDeclaredMethod(nom, params);
            if (m.getReturnType() != rend) {
                throw new NoSuchMethodException(nom + " rend " + m.getReturnType() + ", attendu " + rend);
            }
            m.setAccessible(true);
            return ICI.unreflect(m);
        }
    }
}
