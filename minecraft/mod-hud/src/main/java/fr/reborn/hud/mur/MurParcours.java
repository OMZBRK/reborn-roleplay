package fr.reborn.hud.mur;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Mur à mur</b> (22/12) : où un bond depuis une paroi doit atterrir, et par quel vol. Le joueur ne vise pas un point
 * au pixel : il donne une intention (son regard, ses touches) et le bond est réglé pour finir exactement collé à un mur
 * plein où le corps couché tient. Sans mur à portée, {@link #chercher} rend {@code null} et le bond reste libre.
 *
 * <p>Ordre des essais : le mur regardé franchement ; le mur d'en face, décalé dans le sens des touches (de moins en
 * moins loin si la place manque) ; un mur perpendiculaire devant soi. Le vol suit la loi du bond
 * ({@link MurClient#GRAVITE}) : après {@code T} ticks, le chemin vaut {@code v0 · S(T)} et la chute {@code G(T)} ; le plus
 * petit {@code T} dont la vitesse de départ est permise est retenu, et le corps debout est lu libre à chaque tick.
 */
final class MurParcours {

    /** Un vol réglé : la face d'arrivée, la position du corps debout collé à elle, la durée et la vitesse de départ. */
    record Vol(MurFace face, double x, double y, double z, int ticks, double vx, double vy, double vz) {}

    /** Portée de la recherche d'un mur (blocs). */
    private static final int PORTEE = 9;
    /** Vol le plus court (il se lit comme un saut) et le plus long. */
    private static final int TICKS_MIN = 7, TICKS_MAX = 18;
    /** Part de la direction vers l'air au moins : le serveur en exige 0,2. */
    private static final double AIR_MIN = 0.23;
    /** Regard : part vers l'air à partir de laquelle le mur regardé l'emporte. */
    private static final double REGARD_AIR = 0.35;
    private static final double[] ECHELLES = {1.0, 0.75, 0.5, 0.25, 0.0};
    private static final double[] AJUSTE = {0.0, -0.5, 0.5, -1.0, 1.0};
    /** Écart au mur de départ auquel un mur perpendiculaire est abordé. */
    private static final double[] LARGES = {1.6, 2.4};

    private MurParcours() {}

    /**
     * Le vol d'un bond parti debout de {@code (px, py, pz)}, face {@code f}.
     *
     * @param regard regard dans le monde (unitaire)
     * @param du     décalage voulu le long de la tangente (blocs), {@code dv} vers le haut
     * @param vmax   vitesse de départ au plus (blocs par tick)
     */
    static Vol chercher(Level level, LocalPlayer p, MurFace f, double px, double py, double pz, Vec3 regard,
                        double du, double dv, double vmax) {
        EntityDimensions debout = p.getDimensions(Pose.STANDING);
        Vec3 depart = new Vec3(px, py, pz);
        // le corps couché se pose ELAN plus haut que le corps debout qui touche le mur
        double y0 = py - MurClient.ELAN;
        if (regard.x * f.nx + regard.z * f.nz >= REGARD_AIR) {
            Vec3 de = new Vec3(px, py + MurClient.HAUTEUR / 2, pz);
            BlockHitResult vu = level.clip(new ClipContext(de, de.add(regard.scale(PORTEE + 3)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (vu.getType() == HitResult.Type.BLOCK && vu.getDirection().getAxis() != Direction.Axis.Y) {
                MurFace g = MurFace.deNormale(vu.getDirection().getStepX(), vu.getDirection().getStepZ());
                Vec3 h = vu.getLocation();
                int bloc = g.nx != 0 ? vu.getBlockPos().getX() : vu.getBlockPos().getZ();
                for (double a : AJUSTE) {
                    Vol v = essayer(level, p, debout, f, depart, g, bloc, g.surParoi(h.x, h.z),
                        h.y - MurClient.HAUTEUR / 2 - MurClient.ELAN + a, vmax);
                    if (v != null) return v;
                }
            }
        }
        MurFace face = MurFace.deNormale(-f.nx, -f.nz);
        double u0 = f.surParoi(px, pz), c0 = f.surNormale(px, pz);
        for (double e : ECHELLES) {
            double u = u0 + du * e * f.sensTangente(), y = y0 + (e == 0.0 ? 0.0 : dv * e);
            int bloc = premier(level, face, Mth.floor(c0), f.sens(), u, y);
            if (bloc == Integer.MIN_VALUE) continue;
            Vol v = essayer(level, p, debout, f, depart, face, bloc, u, y, vmax);
            if (v != null) return v;
        }
        if (Math.abs(du) > 0.5) {
            // un mur qui barre la route : sa normale vient vers nous, le long de la tangente
            int s = du * f.sensTangente() > 0 ? 1 : -1;
            MurFace g = f.nx != 0 ? MurFace.deNormale(0, -s) : MurFace.deNormale(-s, 0);
            for (double large : LARGES) {
                double c = c0 + f.sens() * large;
                int bloc = premier(level, g, Mth.floor(u0), s, c, y0 + dv * 0.5);
                if (bloc == Integer.MIN_VALUE) continue;
                Vol v = essayer(level, p, debout, f, depart, g, bloc, c, y0 + dv * 0.5, vmax);
                if (v != null) return v;
            }
        }
        return null;
    }

    /** Première couche de blocs pleine pour la face {@code g} en partant de {@code de} dans le sens {@code sens}. */
    private static int premier(Level level, MurFace g, int de, int sens, double u, double y) {
        int cu = Mth.floor(u), cy = Mth.floor(y + MurClient.ELAN + MurClient.HAUTEUR / 2);
        for (int i = 1; i <= PORTEE; i++) if (MurClient.plein(level, g, de + sens * i, cu, cy)) return de + sens * i;
        return Integer.MIN_VALUE;
    }

    /** Un atterrissage debout, collé à la couche {@code bloc} de la face {@code g} : la place, puis le vol le plus vif. */
    private static Vol essayer(Level level, LocalPlayer p, EntityDimensions debout, MurFace f, Vec3 depart, MurFace g,
                               int bloc, double u, double y, double vmax) {
        double yc = y + MurClient.ELAN;
        if (!MurClient.paroiPleine(level, g, bloc, u, yc)) return null;
        double paroi = g.sens() > 0 ? bloc + 1 : bloc;
        double colle = paroi + g.sens() * debout.width() / 2.0, tenu = paroi + g.sens() * MurClient.DISTANCE;
        if (!level.noCollision(p, MurClient.couchee(g, g.nx != 0 ? tenu : u, yc, g.nx != 0 ? u : tenu, MurClient.ARRIERE)
            .deflate(1.0e-4))) return null;
        double x = g.nx != 0 ? colle : u, z = g.nx != 0 ? u : colle;
        double s = 0.0, k = 1.0, chute = 0.0, vChute = 0.0;
        int essais = 0;
        for (int t = 1; t <= TICKS_MAX; t++) {
            s += k;
            k *= MurClient.TRAINEE_H;
            chute += vChute;
            vChute = (vChute + MurClient.GRAVITE) * MurClient.TRAINEE_V;
            if (t < TICKS_MIN) continue;
            double vx = (x - depart.x) / s, vy = (y - depart.y + chute) / s, vz = (z - depart.z) / s;
            double v = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (v > vmax) continue;
            if (vx * f.nx + vz * f.nz >= AIR_MIN * v && libre(level, p, debout, depart, vx, vy, vz, t)) {
                return new Vol(g, x, y, z, t, vx, vy, vz);
            }
            if (++essais >= 4) return null;   // un vol plus long monte plus : quelques arcs, pas davantage
        }
        return null;
    }

    private static boolean libre(Level level, LocalPlayer p, EntityDimensions debout, Vec3 d, double vx, double vy, double vz, int ticks) {
        double x = d.x, y = d.y, z = d.z;
        for (int i = 0; i < ticks; i++) {
            x += vx;
            y += vy;
            z += vz;
            if (!level.noCollision(p, debout.makeBoundingBox(x, y, z).deflate(1.0e-3))) return false;
            vx *= MurClient.TRAINEE_H;
            vy = (vy - MurClient.GRAVITE) * MurClient.TRAINEE_V;
            vz *= MurClient.TRAINEE_H;
        }
        return true;
    }
}
