package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/** La caméra de l'exercice : devant lui, de trois quarts. Chaque étape a son plan, et l'on glisse de l'un à l'autre. */
public final class CameraAffinite {

    public static final CameraAffinite INSTANCE = new CameraAffinite();

    /** Tour autour de lui (degrés depuis sa face), distance, hauteur de l'œil, hauteur visée, glissement du cadre vers la droite, champ. */
    private record Plan(double tour, double loin, double haut, double vise, double cote, double champ) {}

    private boolean active;
    private Eleve moi;
    private final double[] v = new double[6];
    private Vec3 pos = Vec3.ZERO, depart;
    private double entree;
    private long derniere, choc;
    private float force;
    private CameraType ancien = CameraType.FIRST_PERSON;

    private CameraAffinite() {}

    public boolean active() { return active; }

    public void ouvrir(Minecraft mc, Eleve e) {
        moi = e;
        if (active) return;
        ancien = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        depart = null;
        entree = 1;
        derniere = System.currentTimeMillis();
        System.arraycopy(liste(plan(derniere)), 0, v, 0, 6);
        active = true;
    }

    public void fermer(Minecraft mc) {
        if (!active) return;
        active = false;
        mc.options.setCameraType(ancien);
    }

    /** Une petite secousse. */
    public void choc(float f) {
        force = f;
        choc = System.currentTimeMillis();
    }

    private Plan plan(long now) {
        double lent = Math.sin((now - moi.phaseLe) / 4200.0);
        return switch (moi.phase) {
            case CHAKRA -> new Plan(20 + 14 * lent, 3.5, 1.30, 1.02, 0, 46);
            case PARCHEMIN -> new Plan(16, 3.3, 1.35, 0.62, 0, 46);
            case MUDRAS -> new Plan(10 + 4 * lent, 3.2, 1.45, 0.78, 0, 46);
            case EPREUVE -> moi.nature != null ? switch (moi.element) {
                case "suiton" -> new Plan(12 + 3 * lent, 2.55, 1.50, 1.20, 0, 42);
                case "raiton" -> new Plan(10 + 6 * lent, 2.95, 1.45, 1.18, 0, 44);
                default -> new Plan(7 + 3 * lent, 3.95, 1.55, 1.24, 0, 45);
            } : moi.finLe > 0 && moi.finOk ? new Plan(26, 2.7, 1.15, 1.30, 0, 46) : new Plan(24 + 5 * lent, 2.45, 1.62, 1.18, 0, 42);
            case BILAN -> moi.ok && moi.avant == fr.reborn.affinite.Regles.Phase.EPREUVE && (moi.element.equals("doton") || moi.element.equals("futon")) ? new Plan(16, 3.7, 1.5, 1.08, 0.85, 45) : new Plan(18, 2.75, 1.35, 1.10, 0.62, 44);
        };
    }

    private static double[] liste(Plan p) { return new double[]{p.tour, p.loin, p.haut, p.vise, p.cote, p.champ}; }

    public void image(Vec3 oeil, float partiel) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        double s = Math.min(0.1, (now - derniere) / 1000.0), k = 1 - Math.exp(-2.6 * s);
        derniere = now;
        double[] p = liste(plan(now));
        for (int i = 0; i < v.length; i++) v[i] += (p[i] - v[i]) * k;
        entree *= Math.exp(-3.2 * s);
        double a = Math.toRadians(v[0]);
        Vec3 d = moi.avant().scale(Math.cos(a)).add(moi.droite().scale(Math.sin(a)));
        Vec3 de = moi.place.add(0, 1.3, 0), la = moi.place.add(d.scale(v[1])).add(0, v[2], 0);
        var h = mc.level.clip(new ClipContext(de, la, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (h.getType() == HitResult.Type.BLOCK) la = h.getLocation().add(de.subtract(la).normalize().scale(0.2));
        if (depart == null) depart = oeil;
        pos = entree > 0.01 ? la.lerp(depart, Eleve.doux((float) entree)) : la;
    }

    public Vec3 position() { return pos; }

    /** Quelqu'un se tient-il entre la caméra et l'élève ? On ne le dessine pas, le temps de l'exercice, sur ce seul écran. */
    public boolean gene(Entity e) {
        if (!active || e.getUUID().equals(moi.id)) return false;
        // Tout ce qui frôle l'axe de l'image, sauf juste à côté de lui.
        var b = e.getBoundingBox().inflate(0.95, 0.4, 0.95);
        Vec3 but = moi.place.add(0, 1.2, 0);
        return b.contains(pos) || b.clip(pos, but.add(pos.subtract(but).normalize().scale(1.1))).isPresent();
    }

    /** Où ce point du monde tombe dans l'image : x et y de -1 à 1, y vers le haut. */
    public double[] projeter(Vec3 p) {
        Vec3 f = vers(), r = f.cross(new Vec3(0, 1, 0)).normalize(), h = r.cross(f), d = p.subtract(pos);
        double z = Math.max(0.05, d.dot(f)) * Math.tan(Math.toRadians(fov()) / 2);
        return new double[]{d.dot(r) / (z * large()), d.dot(h) / z};
    }

    /** Le point du plan de l'épreuve sous ce point de l'image. */
    public double[] viser(double x, double y) {
        Vec3 f = vers(), r = f.cross(new Vec3(0, 1, 0)).normalize(), h = r.cross(f), n = moi.avant();
        double q = Math.tan(Math.toRadians(fov()) / 2);
        Vec3 d = f.add(r.scale(x * q * large())).add(h.scale(y * q)), o = moi.plan(0, 0);
        double k = d.dot(n);
        Vec3 p = pos.add(d.scale(Math.abs(k) < 1e-3 ? 1 : o.subtract(pos).dot(n) / k)).subtract(o);
        return new double[]{-p.dot(moi.droite()), p.y};
    }

    private static double large() {
        var w = Minecraft.getInstance().getWindow();
        return w.getWidth() / (double) Math.max(1, w.getHeight());
    }

    private Vec3 vers() {
        Vec3 d = moi.place.add(0, v[3], 0).subtract(pos).normalize(), c = d.cross(new Vec3(0, 1, 0)).normalize();
        double k = Math.max(0, 1 - (System.currentTimeMillis() - choc) / 320.0);
        return d.add(c.scale(v[4] / v[1])).add(0, Math.sin(k * 17) * k * k * force * 0.012, 0).normalize();
    }

    public float lacet() {
        Vec3 d = vers();
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    public float tangage() { return (float) -Math.toDegrees(Math.asin(Math.clamp(vers().y, -1, 1))); }

    public float fov() {
        double k = Math.max(0, 1 - (System.currentTimeMillis() - choc) / 320.0);
        return (float) (v[5] - k * k * force * 1.1);
    }

    public Quaternionf orientation() {
        Vec3 f = vers(), r = f.cross(new Vec3(0, 1, 0)).normalize(), h = r.cross(f);
        return new Quaternionf().setFromNormalized(new Matrix3f(r.toVector3f(), h.toVector3f(), f.scale(-1).toVector3f()));
    }
}
