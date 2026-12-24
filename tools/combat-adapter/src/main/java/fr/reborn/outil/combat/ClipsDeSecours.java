package fr.reborn.outil.combat;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * PROVISOIRE. Dix-huit animations communes à tous les styles (esquives, doubles sauts, garde, marche, coup reçu) viennent
 * d'Epic Fight ou de Nightfall. En attendant qu'elles soient refaites, celles-ci les remplacent sous le même nom : elles ne
 * partent que d'animations faites pour le mod et de calculs écrits ici. Aucune n'est tirée d'un fichier tiers.
 */
final class ClipsDeSecours {

    /** Nom demandé par le serveur ou le mod → fichier. Quand une vraie animation arrive, sa ligne disparaît. */
    static final Map<String, String> NOMS = new LinkedHashMap<>();

    static {
        NOMS.put("dodge/hf_murasama_dodge_f", "esquive_avant");
        NOMS.put("dodge/hf_murasama_dodge_f_air", "esquive_air");
        NOMS.put("dodge/hf_murasama_dodge_b", "esquive_arriere");
        NOMS.put("living/hf_murasama_jump_second", "saut_droite");
        NOMS.put("saut/droite", "saut_droite");
        NOMS.put("saut/gauche", "saut_gauche");
        for (String cote : new String[] {"", "_d", "_g"}) {
            NOMS.put("saut/avant" + cote, "saut_avant");
            NOMS.put("saut/arriere" + cote, "saut_arriere");
        }
        NOMS.put("living/hf_murasama_idle_air", "en_air");
        NOMS.put("dual/nf_dual_walk", "marche");
        NOMS.put("dual/nf_dual_run", "course");
        NOMS.put("ef/skill/guard_dualsword", "garde_poings");
        NOMS.put("ef/skill/guard_dualsword_hit", "garde_poings_touche");
        NOMS.put("ef/combat/hit_long", "coup_recu");
    }

    private static final int[] HAUT = {Clip.COUDE_D, Clip.MAIN_D, Clip.COUDE_G, Clip.MAIN_G, Clip.EPAULE_D, Clip.EPAULE_G},
            POINTS = {Clip.TAILLE, Clip.COUDE_D, Clip.MAIN_D, Clip.COUDE_G, Clip.MAIN_G, Clip.GENOU_D, Clip.PIED_D, Clip.GENOU_G,
                    Clip.PIED_G, Clip.EPAULE_D, Clip.EPAULE_G};
    private static final int[][] PAIRES = {{Clip.COUDE_D, Clip.COUDE_G}, {Clip.MAIN_D, Clip.MAIN_G}, {Clip.GENOU_D, Clip.GENOU_G},
            {Clip.PIED_D, Clip.PIED_G}, {Clip.EPAULE_D, Clip.EPAULE_G}};
    private static final float TAILLE = 0.75f, HANCHE = 0.119f, OS = 0.35f;

    private ClipsDeSecours() { }

    /** @param propres une animation du mod par son nom, au format direct */
    static Map<String, Clip> creer(Function<String, Clip> propres) {
        Clip garde = propres.apply("poing/repos"), glissade = propres.apply("jambes/glissade"), salto = propres.apply("jambes/salto"),
                vrille = propres.apply("auth/tanto_air_vrille"), saltoAir = propres.apply("auth/tanto_air_salto");
        Map<String, Clip> l = new LinkedHashMap<>();
        l.put("esquive_avant", deplacer(glissade, -4.5f, 0.55f));
        l.put("esquive_air", deplacer(vrille, -6.5f, 0.55f));
        l.put("esquive_arriere", deplacer(arriere(salto), 4.2f, 0.72f));
        l.put("saut_droite", deplacer(vrille, 0, 1));
        l.put("saut_gauche", miroir(l.get("saut_droite")));
        l.put("saut_avant", deplacer(saltoAir, 0, 1));
        l.put("saut_arriere", deplacer(inverser(saltoAir), 0, 1));
        float[] enAir = propres.apply("jambes/plongeant").poses()[0].clone();
        l.put("en_air", new Clip(false, new float[][] {enAir, enAir}));
        l.put("marche", foulee(garde, 0.75f, 0.27f, 0.13f, -20, -4, 0.03f, 0.05f));
        l.put("course", foulee(garde, 0.55f, 0.42f, 0.30f, -8, -13, 0.05f, 0.11f));
        l.put("garde_poings", images(garde.poses().length, i -> poings(garde.poses()[i], 0)));
        l.put("garde_poings_touche", images(22, i -> poings(garde.poses()[0], recul(i / 21f))));
        l.put("coup_recu", images(56, i -> sonne(garde.poses()[0], i / 60f)));
        return l;
    }

    private static Clip images(int n, IntFunction<float[]> image) {
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) p[i] = image.apply(i);
        return new Clip(false, p);
    }

    /** Mêmes poses, déplacement écrit ici : {@code distance} blocs en {@code duree} s, vif puis amorti. Négatif : devant. */
    static Clip deplacer(Clip c, float distance, float duree) {
        return images(c.poses().length, i -> {
            float[] p = c.poses()[i].clone();
            float reste = 1 - Math.min(1, i / (float) Clip.FPS / duree);
            Clip.poser(p, Clip.DEPLACEMENT, new Vector3f(0, 0, distance * (1 - (float) Math.pow(reste, 1.7))));
            return p;
        });
    }

    static Clip inverser(Clip c) { return images(c.poses().length, i -> c.poses()[c.poses().length - 1 - i].clone()); }

    /**
     * Le salto avant joué à l'envers : départ immédiat en l'air, réception debout à 0,58 s (le mod coupe là), puis tenue
     * jusqu'à la fin du déplacement. La hauteur du saut passe dans la pose : le joueur, lui, reste au sol.
     */
    private static Clip arriere(Clip salto) {
        return images(46, i -> {
            float t = i / 60f;
            float[] p = Clip.meler(salto.a(0.58f - Math.min(t, 0.5f)), salto.a(0), Math.max(0, Math.min(1, (t - 0.5f) / 0.083f)));
            p[Clip.PLACE + 1] += Math.max(0, p[Clip.DEPLACEMENT + 1]);
            return p;
        });
    }

    /** Gauche et droite échangées. */
    static Clip miroir(Clip c) {
        return images(c.poses().length, i -> {
            float[] a = c.poses()[i], p = a.clone();
            for (int[] d : PAIRES) for (int k = 0; k < 3; k++) {
                p[d[0] + k] = a[d[1] + k];
                p[d[1] + k] = a[d[0] + k];
            }
            for (int k : POINTS) p[k] = -p[k];
            p[Clip.PLACE] = -p[Clip.PLACE];
            p[Clip.DEPLACEMENT] = -p[Clip.DEPLACEMENT];
            for (int k : new int[] {Clip.CORPS, Clip.TRONC, Clip.TETE}) {
                p[k + 1] = -p[k + 1];
                p[k + 2] = -p[k + 2];
            }
            return p;
        });
    }

    /**
     * Un pas complet sur place, bras de la garde des Poings. Chaque pied recule au sol une moitié du temps, puis revient
     * levé. {@code lacet} et {@code avant} en degrés : corps de biais, buste penché. La dernière image est la première.
     */
    private static Clip foulee(Clip garde, float duree, float pas, float leve, float lacet, float avant, float rebond, float bras) {
        int n = Math.round(duree * Clip.FPS);
        float[] base = garde.poses()[0];
        Quaternionf corps = new Quaternionf().rotateX((float) Math.toRadians(avant)).rotateY((float) Math.toRadians(lacet));
        return images(n + 1, i -> {
            float phase = (i % n) / (float) n;
            float[] p = base.clone();
            Vector3f taille = new Vector3f(0, TAILLE - 0.05f + rebond * (float) Math.cos(4 * Math.PI * phase), 0);
            Vector3f place = new Vector3f(taille).sub(corps.transform(Clip.point(base, Clip.TAILLE)));
            Clip.poser(p, Clip.CORPS, corps);
            Clip.poser(p, Clip.PLACE, place);
            jambe(p, corps, place, taille, phase, HANCHE, pas, leve, Clip.GENOU_D, Clip.PIED_D);
            jambe(p, corps, place, taille, (phase + 0.5f) % 1, -HANCHE, pas, leve, Clip.GENOU_G, Clip.PIED_G);
            float balance = bras * (float) Math.cos(2 * Math.PI * phase);
            for (int k : new int[] {Clip.COUDE_D, Clip.MAIN_D}) p[k + 2] += balance;
            for (int k : new int[] {Clip.COUDE_G, Clip.MAIN_G}) p[k + 2] -= balance;
            return p;
        });
    }

    private static void jambe(float[] p, Quaternionf corps, Vector3f place, Vector3f taille, float phase, float cote, float pas,
                              float leve, int genou, int pied) {
        boolean sol = phase < 0.5f;
        float u = sol ? phase * 2 : phase * 2 - 1, retour = u * u * (3 - 2 * u);
        Vector3f bas = new Vector3f(cote * 1.35f, 0.1f + (sol ? 0 : leve * (float) Math.sin(Math.PI * Math.pow(u, 0.7))),
                sol ? -pas + 2 * pas * u : pas - 2 * pas * retour);
        Vector3f hanche = new Vector3f(cote, taille.y - 0.05f, 0), axe = new Vector3f(bas).sub(hanche);
        if (axe.length() > 2 * OS * 0.995f) bas = new Vector3f(hanche).add(axe.normalize(2 * OS * 0.995f));
        Vector3f milieu = new Vector3f(hanche).lerp(bas, 0.5f), dir = new Vector3f(bas).sub(hanche).normalize();
        Vector3f devant = new Vector3f(0, 0, -1).sub(new Vector3f(dir).mul(-dir.z)).normalize();
        float demi = hanche.distance(bas) / 2;
        Vector3f plie = milieu.add(devant.mul((float) Math.sqrt(Math.max(0, OS * OS - demi * demi))));
        Clip.poser(p, genou, dans(corps, place, plie));
        Clip.poser(p, pied, dans(corps, place, bas));
    }

    /** Point du monde → repère du corps, celui des onze points. */
    private static Vector3f dans(Quaternionf corps, Vector3f place, Vector3f monde) {
        return new Quaternionf(corps).conjugate().transform(new Vector3f(monde).sub(place));
    }

    /** Les deux poings devant le visage, avant-bras dressés. {@code choc} de 0 à 1 : le coup repousse le haut du corps. */
    private static float[] poings(float[] base, float choc) {
        float[] p = base.clone();
        Quaternionf corps = Clip.rotation(p, Clip.CORPS);
        Vector3f place = Clip.point(p, Clip.PLACE);
        float z = 0.13f * choc;
        Clip.poser(p, Clip.MAIN_D, dans(corps, place, new Vector3f(0.13f, 1.52f, -0.30f + z)));
        Clip.poser(p, Clip.MAIN_G, dans(corps, place, new Vector3f(-0.06f, 1.56f, -0.52f + z)));
        Clip.poser(p, Clip.COUDE_D, dans(corps, place, new Vector3f(0.27f, 1.20f, -0.08f + z)));
        Clip.poser(p, Clip.COUDE_G, dans(corps, place, new Vector3f(-0.17f, 1.22f, -0.50f + z)));
        return pencher(p, 14 * choc);
    }

    private static float recul(float u) { return (float) (Math.sin(Math.PI * Math.pow(u, 0.45))); }

    /** Coup reçu : le buste part en arrière, retombe en avant bras pendants, puis se redresse. */
    private static float[] sonne(float[] base, float t) {
        float[] p = base.clone();
        float bras = douce(t / 0.18f) * (1 - douce((t - 0.62f) / 0.3f));
        for (int[] cote : new int[][] {{Clip.EPAULE_D, Clip.COUDE_D, Clip.MAIN_D}, {Clip.EPAULE_G, Clip.COUDE_G, Clip.MAIN_G}}) {
            Vector3f epaule = Clip.point(p, cote[0]);
            Clip.poser(p, cote[1], Clip.point(p, cote[1]).lerp(new Vector3f(epaule).add(0, -0.23f, 0.03f), bras));
            Clip.poser(p, cote[2], Clip.point(p, cote[2]).lerp(new Vector3f(epaule).add(0, -0.50f, -0.06f), bras));
        }
        float angle = 20 * douce(t / 0.1f) - 48 * douce((t - 0.1f) / 0.22f) + 28 * douce((t - 0.6f) / 0.32f);
        return pencher(p, angle);
    }

    private static float douce(float u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    /** Tourne tout le haut du corps autour de la taille ; positif : en arrière. */
    private static float[] pencher(float[] p, float degres) {
        Quaternionf q = new Quaternionf().rotateX((float) Math.toRadians(degres));
        Vector3f taille = Clip.point(p, Clip.TAILLE);
        for (int k : HAUT) Clip.poser(p, k, q.transform(Clip.point(p, k).sub(taille)).add(taille));
        Clip.poser(p, Clip.TRONC, new Quaternionf(q).mul(Clip.rotation(p, Clip.TRONC)));
        Clip.poser(p, Clip.TETE, new Quaternionf(q).mul(Clip.rotation(p, Clip.TETE)));
        return p;
    }
}
