package fr.reborn.affinite.aura;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * L'aura de chakra de TestReborn, telle quelle. C'est son propre code qui tourne ({@code client.Prestige}, celui de la
 * recharge du chakra) avec son shader, sa couleur choisie par le joueur ; ce pont ne fait que l'appeler.
 * Rien n'est copié ni imité : si TestReborn manque ou change, {@link #presente()} dit non et l'écran l'annonce.
 *
 * <p>Joint par réflexion, le mod n'offrant pas d'accès public. Deux noms de paquet : celui de TestReborn, et celui que
 * l'adaptateur du dépôt lui donne (reborn-combat, voir {@code mod-hud/armes/ArmesLien}).
 */
public final class AuraTestReborn {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-affinites/aura");
    private static final String[] PAQUETS = {"fr.shinoda.murasama.client.", "fr.reborn.combat.client."};
    private static boolean presente;
    private static Method soumets, mienne, rgb;
    private static Constructor<?> scene, manteau;
    private static Field manteaux, liste;

    static {
        for (String p : PAQUETS) if (joindre(p)) break;
        if (!presente) LOG.warn("aura de TestReborn introuvable : l'épreuve se jouera sans aura");
    }

    private AuraTestReborn() {}

    public static boolean presente() { return presente; }

    private static boolean joindre(String p) {
        try {
            Class.forName(p + "Prestige");
        } catch (ClassNotFoundException e) {
            return false;
        }
        try {
            Class<?> couleur = Class.forName(p + "DivergentCouleur");
            Class<?> i = int.class, f = float.class, d = double.class, b = boolean.class, l = long.class;
            Class<?> c = Class.forName(p + "Chakra"), g = Class.forName(p + "Chakra$Manteau"), z = Class.forName(p + "Arts$Scene");
            scene = z.getDeclaredConstructor(d, d, d, l);
            manteau = g.getDeclaredConstructor(f, f, f, f, f, f, f, f, i, i, b);
            manteaux = z.getDeclaredField("m");
            liste = c.getDeclaredField("l");
            for (AccessibleObject o : new AccessibleObject[]{scene, manteau, manteaux, liste}) o.setAccessible(true);
            soumets = ouvrir(c, "soumets", LevelRenderContext.class);
            mienne = ouvrir(couleur, "mienne");
            rgb = ouvrir(couleur, "rgb", i);
            presente = true;
            LOG.info("aura de TestReborn jointe ({})", p);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("TestReborn est là, mais son aura a changé de forme : {}", e.toString());
        }
        return true;
    }

    private static Method ouvrir(Class<?> c, String nom, Class<?>... args) throws NoSuchMethodException {
        Method m = c.getDeclaredMethod(nom, args);
        m.setAccessible(true);
        return m;
    }

    private static Object appeler(Method m, Object... args) {
        if (!presente) return null;
        try {
            return m.invoke(null, args);
        } catch (ReflectiveOperationException e) {
            presente = false;
            LOG.warn("l'aura de TestReborn a refusé un appel, abandonnée", e);
            return null;
        }
    }

    /** La couleur de chakra choisie par le joueur dans TestReborn ; un bleu neutre s'il est absent. */
    public static int couleur() {
        Object c = appeler(mienne);
        Object r = c == null ? null : appeler(rgb, c);
        return r instanceof Integer i ? i & 0xFFFFFF : 0x6BDEF5;
    }

    /**
     * Le manteau de la recharge du chakra autour d'un corps, avec son maillage et son shader, à la force que l'on veut : TestReborn ne
     * sait l'allumer lui-même qu'à pleine opacité. {@code flux} : l'horloge de ses veines, {@code pousse} : combien il est monté, {@code voile} : son opacité.
     */
    @SuppressWarnings("unchecked")
    public static void envelopper(LevelRenderContext ctx, Vec3 pieds, float taille, float flux, float fougue, float pousse, float voile, int teinte) {
        if (!presente) return;
        Vec3 o = ctx.levelState().cameraRenderState.pos;
        try {
            Object m = manteaux.get(scene.newInstance(o.x, o.y, o.z, System.currentTimeMillis()));
            ((List<Object>) liste.get(m)).add(manteau.newInstance((float) (pieds.x - o.x), (float) (pieds.y - o.y), (float) (pieds.z - o.z), taille, flux, fougue, pousse, voile, 0, teinte, false));
            soumets.invoke(m, ctx);
        } catch (ReflectiveOperationException | RuntimeException e) {
            presente = false;
            LOG.warn("l'aura de TestReborn a refusé un appel, abandonnée", e);
        }
    }
}
