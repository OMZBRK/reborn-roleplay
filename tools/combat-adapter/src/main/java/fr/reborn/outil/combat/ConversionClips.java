package fr.reborn.outil.combat;

import com.google.gson.JsonObject;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;

/**
 * Réécrit au format direct les animations du mod faites pour le squelette d'Epic Fight, pour ne plus livrer ce squelette.
 * Le calcul est celui du mod : ses classes sont chargées depuis le jar en mémoire, rien n'est recopié ici. Seules les
 * positions finales passent dans le jar de sortie.
 */
final class ConversionClips {

    private static final int TRONC = 14, TETE = 7, MAIN = 53, POINTS = 70, DEPLACEMENT = 67, BRAS_D = 2, BRAS_G = 3;

    private final Class<?> clip, pose, direct, rig;
    private final Object cuiseur;
    private final int pas;
    private final Field[] resolu = new Field[2];
    /** Pire écart de rotation d'un membre entre l'original et sa réécriture, en degrés, et nombre de coudes repris. */
    double ecart;
    int images, coudes;

    /** @param squelette le {@code biped.json} d'Epic Fight, lu dans l'archive du jar d'entrée et jamais livré */
    ConversionClips(Jar jar, JsonObject squelette) throws ReflectiveOperationException {
        ClassLoader jeu = new ClassesDuJar(jar);
        String p = (Noms.C + "efn.").replace('/', '.');
        clip = jeu.loadClass(p + "BakedClip");
        pose = jeu.loadClass(p + "BakedClip$Pose");
        direct = jeu.loadClass(p + "ClipDirect");
        rig = jeu.loadClass((Noms.C + "anim.Rig").replace('/', '.'));
        Class<?> armature = jeu.loadClass(p + "EfArmature"), four = jeu.loadClass(p + "Baker");
        cuiseur = four.getConstructor(armature).newInstance(armature.getMethod("load", JsonObject.class).invoke(null, squelette));
        pas = clip.getField("STRIDE").getInt(null);
        resolu[0] = rig.getDeclaredField("q");
        resolu[1] = rig.getDeclaredField("t");
        for (Field f : resolu) f.setAccessible(true);
    }

    Clip convertir(String nom, JsonObject source) throws ReflectiveOperationException {
        Object cuit = cuiseur.getClass().getMethod("bake", String.class, JsonObject.class).invoke(cuiseur, nom, source);
        float[] d = (float[]) clip.getField("data").get(cuit);
        float[][] poses = new float[clip.getField("frames").getInt(cuit)][Clip.LIGNE];
        for (int i = 0; i < poses.length; i++) {
            int o = i * pas;
            System.arraycopy(d, o, poses[i], Clip.CORPS, 7);
            System.arraycopy(d, o + TRONC, poses[i], Clip.TRONC, 4);
            System.arraycopy(d, o + TETE, poses[i], Clip.TETE, 4);
            System.arraycopy(d, o + POINTS, poses[i], Clip.TAILLE, 33);
            System.arraycopy(d, o + DEPLACEMENT, poses[i], Clip.DEPLACEMENT, 3);
            main(poses[i], new Vector3f(d[o + MAIN + 4], d[o + MAIN + 5], d[o + MAIN + 6]));
        }
        Clip c = new Clip(clip.getField("vertical").getBoolean(cuit), poses);
        Object relu = lire(nom, c);
        for (int i = 0; i < poses.length; i++) {
            Quaternionf[] voulu = membres(cuit, i);
            if (Math.max(angle(voulu[BRAS_D], membres(relu, i)[BRAS_D]), angle(voulu[BRAS_G], membres(relu, i)[BRAS_G])) > 1) {
                coude(nom, c, i, voulu, BRAS_D, Clip.COUDE_D);
                coude(nom, c, i, voulu, BRAS_G, Clip.COUDE_G);
                coudes++;
            }
        }
        relu = lire(nom, c);
        for (int i = 0; i < poses.length; i++) {
            Quaternionf[] a = membres(cuit, i), b = membres(relu, i);
            for (int k = 0; k < a.length; k++) ecart = Math.max(ecart, angle(a[k], b[k]));
            images++;
        }
        return c;
    }

    /** Le mod tire la main droite vers la prise de l'arme quand elle en est proche ; au format direct, cette prise n'existe plus. */
    private static void main(float[] p, Vector3f prise) {
        Vector3f m = Clip.point(p, Clip.MAIN_D);
        float loin = m.distance(prise);
        Clip.poser(p, Clip.MAIN_D, m.lerp(prise, loin < 0.2f ? 1 : loin > 0.35f ? 0 : 1 - (loin - 0.2f) / 0.15f));
    }

    /** Bras tendu : le coude ne dit plus de quel côté il plie. Le pousser de quelques millimètres jusqu'à retrouver l'original. */
    private void coude(String nom, Clip c, int i, Quaternionf[] voulu, int bras, int ou) throws ReflectiveOperationException {
        Vector3f depart = Clip.point(c.poses()[i], ou), mieux = depart;
        double pire = angle(voulu[bras], membres(lire(nom, seule(c, i)), 0)[bras]);
        for (int essai = 1; essai <= 16 && pire > 0.5; essai++) {
            for (int sens = -1; sens <= 1; sens += 2) {
                Vector3f v = voulu[bras].transform(new Vector3f(0, 0, sens * 0.001f * essai)).add(depart);
                Clip.poser(c.poses()[i], ou, v);
                double a = angle(voulu[bras], membres(lire(nom, seule(c, i)), 0)[bras]);
                if (a < pire) {
                    pire = a;
                    mieux = v;
                }
            }
        }
        Clip.poser(c.poses()[i], ou, mieux);
    }

    private static Clip seule(Clip c, int i) { return new Clip(c.vertical(), new float[][] {c.poses()[i], c.poses()[i]}); }

    /** Relit un clip avec le vrai lecteur du mod : il refuse une image incomplète. */
    Object lire(String nom, Clip c) throws ReflectiveOperationException {
        return direct.getMethod("lire", String.class, JsonObject.class).invoke(null, nom, c.json());
    }

    /** Rotation des six membres affichés à une image : tête, tronc, bras droit, bras gauche, jambe droite, jambe gauche. */
    private Quaternionf[] membres(Object cuit, int image) throws ReflectiveOperationException {
        Object p = pose.getConstructor().newInstance(), r = rig.getConstructor().newInstance();
        clip.getMethod("sample", float.class, pose).invoke(cuit, image / (float) Clip.FPS, p);
        rig.getMethod("solve", pose).invoke(r, p);
        return (Quaternionf[]) resolu[0].get(r);
    }

    /** Vrai si toutes les poses d'un clip se résolvent en nombres finis et si aucun membre ne s'éloigne du corps. */
    String defaut(String nom, Clip c) throws ReflectiveOperationException {
        Object cuit = lire(nom, c);
        for (int i = 0; i < c.poses().length; i++) {
            Object p = pose.getConstructor().newInstance(), r = rig.getConstructor().newInstance();
            clip.getMethod("sample", float.class, pose).invoke(cuit, i / (float) Clip.FPS, p);
            rig.getMethod("solve", pose).invoke(r, p);
            for (Quaternionf q : (Quaternionf[]) resolu[0].get(r)) if (!q.isFinite()) return "rotation indéfinie, image " + i;
            for (Vector3f t : (Vector3f[]) resolu[1].get(r)) if (!t.isFinite() || t.length() > 6) return "membre à " + t.length() + " blocs, image " + i;
        }
        return null;
    }

    private static double angle(Quaternionf a, Quaternionf b) {
        return Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(new Quaternionf(a).normalize().dot(new Quaternionf(b).normalize())))));
    }

    /** Les classes du jar d'abord ; {@code EfnAssets} vient de l'outil, l'originale irait chercher les archives. */
    private static final class ClassesDuJar extends ClassLoader {
        private final Jar jar;

        ClassesDuJar(Jar jar) {
            super(ConversionClips.class.getClassLoader());
            this.jar = jar;
        }

        @Override
        protected Class<?> loadClass(String nom, boolean lier) throws ClassNotFoundException {
            if (!nom.startsWith(Noms.C.replace('/', '.'))) return super.loadClass(nom, lier);
            synchronized (getClassLoadingLock(nom)) {
                Class<?> c = findLoadedClass(nom);
                if (c != null) return c;
                String f = nom.replace('.', '/') + ".class";
                byte[] b = nom.endsWith(".EfnAssets") ? greffe(f) : jar.entrees.get(f);
                if (b == null) throw new ClassNotFoundException(nom);
                return defineClass(nom, b, 0, b.length);
            }
        }
    }

    /** Une classe écrite dans cet outil et livrée telle quelle dans le jar de sortie. */
    static byte[] greffe(String fichier) {
        try (InputStream in = ConversionClips.class.getResourceAsStream("/" + fichier)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
