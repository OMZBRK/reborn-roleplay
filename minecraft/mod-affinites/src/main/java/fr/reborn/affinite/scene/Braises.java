package fr.reborn.affinite.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Les petites choses que le feu, le chakra et le vent laissent dans l'air. */
public final class Braises {

    public enum Sorte { ETINCELLE, FUMEE, SOUFFLE, CENDRE, GOUTTE, FEUILLE, GRAVIER }

    /** Au-delà, elles ne feraient pas un pixel. */
    private static final double LOIN = 32;
    private static final List<Grain> GRAINS = new ArrayList<>();
    private static long avant;

    private static final class Grain {
        Sorte sorte;
        double x, y, z, vx, vy, vz;
        /** Vers quoi il est attiré, ou nul. */
        Vec3 but;
        /** Le sol, où gouttes, graviers et feuilles s'arrêtent. */
        double sol = Double.NEGATIVE_INFINITY;
        float poids, trouble, taille, r, g, b, a, phase;
        long ne;
        int vie;
    }

    private Braises() {}

    /** Ce qui suit vient-il de l'élève devant cet écran, ou d'un autre ? */
    private static boolean moi;

    public static void pour(boolean soi) { moi = soi; }

    static boolean vide() { return GRAINS.isEmpty(); }

    /** {@code poids} négatif : il monte. {@code trouble} : force du remous qui le promène. */
    public static void jeter(Sorte s, Vec3 p, Vec3 v, float poids, float trouble, float taille, int col, float a, int vie, Vec3 but) { jeter(s, p, v, poids, trouble, taille, col, a, vie, but, Double.NEGATIVE_INFINITY); }

    public static void jeter(Sorte s, Vec3 p, Vec3 v, float poids, float trouble, float taille, int col, float a, int vie, Vec3 but, double sol) {
        int max = Qualite.plafond();
        // Les autres n'épuisent pas la réserve de l'élève devant son écran.
        if (GRAINS.size() >= (moi ? max : max / 2)) return;
        if (!moi && p.distanceToSqr(Minecraft.getInstance().gameRenderer.mainCamera().position()) > LOIN * LOIN) return;
        // Le souffle annonce la rafale : il ne se perd jamais.
        if (s != Sorte.SOUFFLE && Qualite.ambiance() < 1 && ThreadLocalRandom.current().nextFloat() > Qualite.ambiance()) return;
        Grain g = new Grain();
        g.sorte = s;
        g.x = p.x;
        g.y = p.y;
        g.z = p.z;
        g.vx = v.x;
        g.vy = v.y;
        g.vz = v.z;
        g.poids = poids;
        g.trouble = trouble;
        g.taille = taille;
        g.r = (col >> 16 & 255) / 255f;
        g.g = (col >> 8 & 255) / 255f;
        g.b = (col & 255) / 255f;
        g.a = a;
        g.vie = vie;
        g.but = but;
        g.sol = sol;
        g.ne = System.currentTimeMillis();
        g.phase = ThreadLocalRandom.current().nextFloat() * 100;
        GRAINS.add(g);
    }

    private static final int[] FEU = {0xFFD24A, 0xFF9A2E, 0xFF6A1C, 0xFFB43A};

    /** Des étincelles qui s'échappent d'un feu. */
    public static void feu(Vec3 p, int n, double etale, double force, double monte) {
        var h = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = h.nextDouble(Math.PI * 2), v = force * h.nextDouble(0.2, 1);
            jeter(Sorte.ETINCELLE, p.add(h.nextDouble(-etale, etale), h.nextDouble(-etale, etale), h.nextDouble(-etale, etale)),
                new Vec3(Math.cos(a) * v, monte * h.nextDouble(0.4, 1.2), Math.sin(a) * v), -0.25f, 1.1f, h.nextFloat(0.011f, 0.026f), FEU[h.nextInt(FEU.length)], 1, h.nextInt(450, 1300), null);
        }
    }

    public static void fumee(Vec3 p, int n, float taille, int vie, float a) {
        var h = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            int c = h.nextInt(0x2C, 0x55);
            jeter(Sorte.FUMEE, p.add(h.nextDouble(-0.07, 0.07), h.nextDouble(-0.05, 0.08), h.nextDouble(-0.07, 0.07)), new Vec3(h.nextDouble(-0.12, 0.12), h.nextDouble(0.25, 0.6), h.nextDouble(-0.12, 0.12)),
                -0.15f, 0.5f, taille * h.nextFloat(0.7f, 1.3f), c << 16 | c << 8 | c + 6, a, (int) (vie * h.nextDouble(0.6, 1.2)), null);
        }
    }

    /** Des gouttes projetées de {@code p}, qui retombent sur {@code sol}. */
    public static void gouttes(Vec3 p, int n, double etale, double force, double monte, double sol) {
        var h = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = h.nextDouble(Math.PI * 2), v = force * h.nextDouble(0.2, 1);
            jeter(Sorte.GOUTTE, p.add(h.nextDouble(-etale, etale), h.nextDouble(-etale, etale), h.nextDouble(-etale, etale)), new Vec3(Math.cos(a) * v, monte * h.nextDouble(-0.2, 1.1), Math.sin(a) * v),
                6.5f, 0.2f, h.nextFloat(0.012f, 0.032f), EAU[h.nextInt(EAU.length)], 0.95f, h.nextInt(700, 1500), null, sol + 0.01);
        }
    }

    private static final int[] EAU = {0x4FC4EE, 0x2B8FD8, 0xA6ECFF, 0x7BD8F5}, TERRE = {0x7A5A38, 0x9A7444, 0x5E4528, 0xB08A58};

    /** De la terre arrachée : graviers et poussière. */
    public static void terre(Vec3 p, int n, double etale, double force, double monte, double sol) {
        var h = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = h.nextDouble(Math.PI * 2), v = force * h.nextDouble(0.2, 1);
            Vec3 d = p.add(Math.cos(a) * etale * h.nextDouble(), h.nextDouble(0, 0.04), Math.sin(a) * etale * h.nextDouble());
            if (i % 3 > 0) jeter(Sorte.GRAVIER, d, new Vec3(Math.cos(a) * v, monte * h.nextDouble(0.3, 1.1), Math.sin(a) * v), 6, 0, h.nextFloat(0.014f, 0.034f), TERRE[h.nextInt(TERRE.length)], 1, h.nextInt(600, 1300), null, sol + 0.015);
            else jeter(Sorte.FUMEE, d, new Vec3(Math.cos(a) * v * 0.6, 0.15 + monte * 0.12, Math.sin(a) * v * 0.6), 0, 0.3f, h.nextFloat(0.07f, 0.14f), 0x9A815F, 0.42f, h.nextInt(600, 1200), null);
        }
    }

    private static final int[] FEUILLES = {0x5FAF4A, 0x86C255, 0x3F8F4C, 0xC8B04A, 0xD98A3A};

    public static int feuillage(int i) { return FEUILLES[Math.floorMod(i, FEUILLES.length)]; }

    static void dessiner(Feu f, long now) {
        float dt = Math.min(0.05f, (now - avant) / 1000f);
        avant = now;
        GRAINS.removeIf(g -> now - g.ne >= g.vie);
        for (Grain g : GRAINS) {
            float s = (now - g.ne) / 1000f, u = (now - g.ne) / (float) g.vie;
            double k = Math.exp(-(g.sorte == Sorte.SOUFFLE ? 0.2 : 1.6) * dt);
            g.vx = g.vx * k + Math.sin(s * 5.1 + g.phase) * g.trouble * dt;
            g.vz = g.vz * k + Math.cos(s * 4.3 + g.phase * 1.7) * g.trouble * dt;
            g.vy = g.vy * k - g.poids * dt;
            if (g.but != null) {
                double ax = g.but.x - g.x, ay = g.but.y - g.y, az = g.but.z - g.z, l = Math.sqrt(ax * ax + ay * ay + az * az) + 0.05, force = 5.5 * dt / l * Math.min(1, 0.3 + u);
                g.vx += ax * force;
                g.vy += ay * force;
                g.vz += az * force;
                if (l < 0.14) g.ne = Math.min(g.ne, now - (long) (g.vie * 0.85));
            }
            g.x += g.vx * dt;
            g.y += g.vy * dt;
            g.z += g.vz * dt;
            if (g.y < g.sol) {
                // L'eau s'étale, le gravier rebondit, la feuille se pose.
                g.y = g.sol;
                g.vy = g.sorte == Sorte.GRAVIER ? -g.vy * 0.35 : 0;
                g.vx *= 0.6;
                g.vz *= 0.6;
                if (g.sorte == Sorte.GOUTTE) g.ne = Math.min(g.ne, now - (long) (g.vie * 0.8));
            }
            Vec3 p = new Vec3(g.x, g.y, g.z);
            float a = g.a * Math.min(1, u * 8) * (1 - u * u);
            switch (g.sorte) {
                // Une braise scintille et rougit en mourant.
                case ETINCELLE -> {
                    float vif = a * (0.75f + 0.25f * (float) Math.sin(now * 0.021 + g.phase * 9)), froid = Math.max(0, u - 0.4f) * 0.9f;
                    f.etincelle(p, g.taille * (1 - 0.45f * u), g.r * (1 - froid * 0.35f), g.g * (1 - froid), g.b * (1 - froid), vif);
                }
                case CENDRE -> f.fumee(p, g.taille, (int) g.phase, g.r, g.g, g.b, a, 0);
                case GOUTTE -> f.goutte(p, g.taille, g.r, g.g, g.b, g.a * Math.min(1, (1 - u) * 6));
                case GRAVIER -> f.fumee(p, g.taille, (int) g.phase, g.r, g.g, g.b, g.a * Math.min(1, (1 - u) * 5), 0);
                case FEUILLE -> {
                    boolean pose = g.y <= g.sol + 0.001;
                    var q = pose ? new org.joml.Quaternionf().rotateY(g.phase).rotateX(-1.5f) : new org.joml.Quaternionf().rotateY(g.phase + s * 2.1f).rotateX((float) Math.sin(s * 3 + g.phase) * 0.9f).rotateZ(s * 1.7f);
                    f.feuille(p.add(0, 0.01, 0), g.taille, q, (int) g.phase, g.r, g.g, g.b, g.a * Math.min(1, (1 - u) * 5), 0);
                }
                case FUMEE -> f.fumee(p, g.taille * (0.5f + 1.6f * (float) Math.sqrt(u)), (int) g.phase, g.r, g.g, g.b, a * 0.75f, u);
                case SOUFFLE -> f.souffle(p, new Vec3(g.vx, g.vy, g.vz), g.taille, 0.006f + g.taille * 0.018f, g.r, g.g, g.b, g.a * (float) Math.sin(Math.PI * u));
            }
        }
    }

    public static void vider() { GRAINS.clear(); }
}
