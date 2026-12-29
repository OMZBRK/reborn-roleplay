package fr.reborn.hud.cosmetic;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

/**
 * Calculs de l'outil de placement, <b>sans rien du jeu</b> (testés par {@code PlacementCalculTest}).
 *
 * <p>Repères : l'<b>os</b> (celui du modèle du joueur après {@code translateAndRotate} : x vers sa gauche, y vers le BAS,
 * z vers son dos), et le <b>monde</b> en axes monde, relatif à la caméra. Un point {@code p} de l'objet (après son propre
 * {@code display}) est dessiné en {@code os × (pos + R × taille × p)}, avec {@code R = Rx × Ry × Rz} : c'est l'ordre de
 * {@code CosmeticFeatureRenderer}, donc celui des placements déjà enregistrés.
 *
 * <p>On règle toujours le <b>centre visible</b> de l'objet, pas son origine : tourner ou agrandir le laisse en place.
 */
public final class PlacementCalcul {

    public static final float POS_MAX = 4f, TAILLE_MIN = 0.05f, TAILLE_MAX = 5f;
    public static final float PAS_POS = 0.5f / 16f, PAS_ANGLE = 5f, PAS_TAILLE = 0.05f;

    private PlacementCalcul() {}

    /* ================================================================ écran */

    /**
     * Caméra d'une image : matrice « monde relatif à la caméra → clip » et taille de l'écran dans l'unité voulue. Ne
     * suppose rien de la profondeur (inversée, infinie…) : seules les lignes x, y et w servent.
     */
    public static final class Vue {
        private final Vector4f lx = new Vector4f(), ly = new Vector4f(), lw = new Vector4f();
        private final Vector3f oeil = new Vector3f();
        private float l, h;

        public Vue regler(Matrix4fc clip, float largeur, float hauteur) {
            clip.getRow(0, lx);
            clip.getRow(1, ly);
            clip.getRow(3, lw);
            l = largeur;
            h = hauteur;
            // l'œil : là où x, y et w s'annulent ensemble
            Matrix3f m = new Matrix3f(lx.x, ly.x, lw.x, lx.y, ly.y, lw.y, lx.z, ly.z, lw.z);
            m.invert().transform(oeil.set(-lx.w, -ly.w, -lw.w));
            return this;
        }

        /** Distance le long de l'axe de la caméra. */
        public float recul(Vector3fc p) { return lw.x * p.x() + lw.y * p.y() + lw.z * p.z() + lw.w; }

        public boolean projeter(Vector3fc p, Vector2f out) {
            float w = recul(p);
            if (w < 0.05f) return false;
            float x = lx.x * p.x() + lx.y * p.y() + lx.z * p.z() + lx.w, y = ly.x * p.x() + ly.y * p.y() + ly.z * p.z() + ly.w;
            out.set((x / w * 0.5f + 0.5f) * l, (0.5f - y / w * 0.5f) * h);
            return true;
        }

        /** Unités d'écran par bloc, à la distance de p. */
        public float parBloc(Vector3fc p) {
            return (float) Math.sqrt(ly.x * ly.x + ly.y * ly.y + ly.z * ly.z) * h * 0.5f / Math.max(0.05f, recul(p));
        }

        /** Direction (unitaire, vers l'avant) du rayon qui passe par ce point de l'écran ; il part de {@link #oeil()}. */
        public Vector3f rayon(float sx, float sy, Vector3f out) {
            float nx = sx / l * 2f - 1f, ny = 1f - sy / h * 2f;
            Vector3f a = new Vector3f(lx.x - nx * lw.x, lx.y - nx * lw.y, lx.z - nx * lw.z);
            out.set(ly.x - ny * lw.x, ly.y - ny * lw.y, ly.z - ny * lw.z);
            a.cross(out, out).normalize();
            return out.x * lw.x + out.y * lw.y + out.z * lw.z < 0 ? out.negate() : out;
        }

        public Vector3fc oeil() { return oeil; }

        /** Axes de l'écran dans le monde : 0 = droite, 1 = haut, 2 = vers l'avant. */
        public Vector3f axe(int i, Vector3f out) {
            Vector4f v = i == 0 ? lx : i == 1 ? ly : lw;
            return out.set(v.x, v.y, v.z).normalize();
        }
    }

    /**
     * Où en est, sur la droite {@code p + s × dir}, le point qui se voit au plus près de la souris. {@code NaN} si la
     * droite fuit droit devant la caméra (rien à suivre à l'écran).
     */
    public static float surAxe(Vue v, Vector3fc p, Vector3fc dir, float sx, float sy) {
        float aw = v.recul(p), bw = v.recul(dir) - v.lw.w;
        // coordonnées d'écran multipliées par w : linéaires en s
        float ax = homogene(v.lx, p, 1, aw, v.l, 1), ay = homogene(v.ly, p, 1, aw, v.h, -1);
        float bx = homogene(v.lx, dir, 0, bw, v.l, 1), by = homogene(v.ly, dir, 0, bw, v.h, -1);
        float ux = (bx * aw - ax * bw) / (aw * aw), uy = (by * aw - ay * bw) / (aw * aw);
        float n = (float) Math.sqrt(ux * ux + uy * uy);
        if (aw < 0.05f || n < 1e-3f) return Float.NaN;
        ux /= n;
        uy /= n;
        float den = (bx - sx * bw) * ux + (by - sy * bw) * uy;
        return Math.abs(den) < 1e-6f ? Float.NaN : -((ax - sx * aw) * ux + (ay - sy * aw) * uy) / den;
    }

    private static float homogene(Vector4f ligne, Vector3fc p, int un, float w, float taille, int sens) {
        float c = ligne.x * p.x() + ligne.y * p.y() + ligne.z * p.z() + ligne.w * un;
        return (sens * c * 0.5f + w * 0.5f) * taille;
    }

    /** Point sous la souris dans le plan de la caméra qui passe par {@code p}. */
    public static Vector3f dansLePlan(Vue v, Vector3fc p, float sx, float sy, Vector3f out) {
        v.rayon(sx, sy, out);
        float parPas = v.recul(out) - v.lw.w;
        return out.mul(v.recul(p) / parPas).add(v.oeil);
    }

    /**
     * Angle (radians) de la souris autour de l'axe, mesuré de {@code u} vers {@code axe × u}, dans le plan de l'anneau.
     * {@code NaN} si l'anneau est vu presque par la tranche : suivre alors sa tangente à l'écran.
     */
    public static float surAnneau(Vue v, Vector3fc centre, Vector3fc axe, Vector3fc u, float sx, float sy) {
        Vector3f d = v.rayon(sx, sy, new Vector3f());
        float face = d.dot(axe);
        if (Math.abs(face) < 0.2f) return Float.NaN;
        Vector3f r = new Vector3f(centre).sub(v.oeil);
        d.mul(r.dot(axe) / face).sub(r);
        return (float) Math.atan2(d.dot(axe.cross(u, new Vector3f())), d.dot(u));
    }

    /* ================================================================ objet */

    public static Matrix3f rotation(CosmeticTransform t) {
        return new Matrix3f().rotationXYZ((float) Math.toRadians(t.rotX), (float) Math.toRadians(t.rotY), (float) Math.toRadians(t.rotZ));
    }

    /** Repère de l'os → repère de l'objet. */
    public static Matrix4f matrice(CosmeticTransform t) {
        return new Matrix4f().translation(t.posX, t.posY, t.posZ).mul(new Matrix4f().set(rotation(t))).scale(t.scale);
    }

    /** Centre visible dans le repère de l'os ({@code c} = centre dans le repère de l'objet). */
    public static Vector3f centre(CosmeticTransform t, Vector3fc c) {
        return rotation(t).transform(new Vector3f(c)).mul(t.scale).add(t.posX, t.posY, t.posZ);
    }

    /** Pose l'objet pour que son centre visible soit en {@code centre} (repère de l'os). */
    public static void poserCentre(CosmeticTransform t, Vector3fc c, Vector3fc centre) {
        Vector3f d = rotation(t).transform(new Vector3f(c)).mul(t.scale);
        t.posX = borne(centre.x() - d.x);
        t.posY = borne(centre.y() - d.y);
        t.posZ = borne(centre.z() - d.z);
    }

    private static float borne(float v) { return Math.max(-POS_MAX, Math.min(POS_MAX, v)); }

    public static float borneTaille(float v) { return Math.max(TAILLE_MIN, Math.min(TAILLE_MAX, v)); }

    /** Tourne l'objet de {@code angle} radians autour de son axe {@code axe} (0 x, 1 y, 2 z), à partir de {@code depart}. */
    public static void tourner(CosmeticTransform t, Matrix3f depart, int axe, float angle, Vector3fc c, Vector3fc centre) {
        Matrix3f r = new Matrix3f(depart);
        if (axe == 0) r.rotateX(angle);
        else if (axe == 1) r.rotateY(angle);
        else r.rotateZ(angle);
        orienter(t, r, c, centre);
    }

    /** Donne cette orientation à l'objet, centre visible gardé. */
    public static void orienter(CosmeticTransform t, Matrix3f r, Vector3fc c, Vector3fc centre) {
        float[] a = angles(r, t.rotX, t.rotY, t.rotZ);
        t.rotX = a[0];
        t.rotY = a[1];
        t.rotZ = a[2];
        poserCentre(t, c, centre);
    }

    /**
     * Angles X → Y → Z (degrés, entre −180 et 180) d'une rotation, au plus près des précédents : une même rotation
     * s'écrit de deux façons, on garde celle qui ne fait pas sauter les valeurs. Y à ±90° (blocage de cardan) : X et Z
     * tournent autour du même axe, X reste où il était.
     */
    public static float[] angles(Matrix3f r, float avantX, float avantY, float avantZ) {
        // JOML : mCL = colonne C, ligne L
        double sy = r.m20, cy = Math.hypot(r.m00, r.m10);
        double y = Math.toDegrees(Math.atan2(sy, cy)), x, z;
        if (cy < 1e-4) {
            x = avantX;
            double somme = Math.toDegrees(Math.atan2(r.m01, r.m11));
            z = sy > 0 ? somme - x : somme + x;
        } else {
            x = Math.toDegrees(Math.atan2(-r.m21, r.m22));
            z = Math.toDegrees(Math.atan2(-r.m10, r.m00));
            double ecart = ecart(x, avantX) + ecart(y, avantY) + ecart(z, avantZ);
            double autre = ecart(x + 180, avantX) + ecart(180 - y, avantY) + ecart(z + 180, avantZ);
            if (autre < ecart - 1e-3) {
                x += 180;
                y = 180 - y;
                z += 180;
            }
        }
        return new float[]{propre(x), propre(y), propre(z)};
    }

    private static double ecart(double a, double b) { return Math.abs(tour(a - b)); }

    /** Ramène un angle entre −180 (exclu) et 180. */
    public static double tour(double deg) {
        double d = deg % 360;
        return d > 180 ? d - 360 : d <= -180 ? d + 360 : d;
    }

    private static float propre(double deg) {
        double d = tour(Math.round(deg * 100) / 100.0);
        return (float) (d == 0 ? 0 : d);
    }

    /** Accroche douce : colle au cran quand on en est près, avance sans saut entre deux crans. */
    public static float accrocher(float v, float pas) {
        float cran = Math.round(v / pas), reste = v / pas - cran;
        return (cran + (Math.abs(reste) <= 0.25f ? 0 : 2 * reste - Math.signum(reste) * 0.5f)) * pas;
    }

    /** Cran suivant ({@code sens} 1) ou précédent (−1) : depuis 3,27 par pas de 0,5, « + » donne 3,5. */
    public static float cran(float v, float pas, int sens) {
        double n = v / pas;
        return (float) ((sens > 0 ? Math.floor(n + 1e-3) + 1 : Math.ceil(n - 1e-3) - 1) * pas);
    }

    /* ================================================================ attraper l'objet */

    /** Contour (enveloppe convexe) de {@code n} points d'écran x, y ; dans l'ordre. */
    public static float[] contour(float[] xy, int n) {
        Integer[] o = new Integer[n];
        for (int i = 0; i < n; i++) o[i] = i;
        java.util.Arrays.sort(o, (a, b) -> xy[2 * a] != xy[2 * b] ? Float.compare(xy[2 * a], xy[2 * b]) : Float.compare(xy[2 * a + 1], xy[2 * b + 1]));
        int[] h = new int[2 * n + 1];
        int k = 0;
        for (int passe = 0; passe < 2; passe++) {
            int bas = k;
            for (int i = 0; i < n; i++) {
                int q = o[passe == 0 ? i : n - 1 - i];
                while (k >= bas + 2 && croix(xy, h[k - 2], h[k - 1], q) <= 0) k--;
                h[k++] = q;
            }
            k--;   // le dernier point ouvre l'autre moitié
        }
        float[] r = new float[2 * Math.max(0, k)];
        for (int i = 0; i < k; i++) {
            r[2 * i] = xy[2 * h[i]];
            r[2 * i + 1] = xy[2 * h[i] + 1];
        }
        return r;
    }

    private static float croix(float[] p, int a, int b, int c) {
        return (p[2 * b] - p[2 * a]) * (p[2 * c + 1] - p[2 * a + 1]) - (p[2 * b + 1] - p[2 * a + 1]) * (p[2 * c] - p[2 * a]);
    }

    /** Le point est dans le contour, ou à moins de {@code marge}. */
    public static boolean dedans(float[] contour, float x, float y, float marge) {
        int n = contour.length / 2;
        boolean dans = n > 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = contour[2 * i], ay = contour[2 * i + 1], bx = contour[2 * j], by = contour[2 * j + 1];
            if (auSegment(x, y, ax, ay, bx, by) <= marge) return true;
            if ((bx - ax) * (y - ay) - (by - ay) * (x - ax) < 0) dans = false;
        }
        return dans;
    }

    public static float aire(float[] contour) {
        float a = 0;
        for (int i = 0, n = contour.length / 2; i < n; i++) {
            int j = (i + 1) % n;
            a += contour[2 * i] * contour[2 * j + 1] - contour[2 * j] * contour[2 * i + 1];
        }
        return Math.abs(a) / 2;
    }

    /** Distance d'un point à un segment. */
    public static float auSegment(float x, float y, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy;
        float s = l < 1e-6f ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l));
        return (float) Math.hypot(x - ax - s * dx, y - ay - s * dy);
    }

    /* ================================================================ changer d'os, changer de display */

    /**
     * L'objet passe d'un os à l'autre sans bouger à l'écran. {@code avant} et {@code apres} : les mêmes points de l'objet
     * sous le {@code display} d'avant et sous celui d'après (la tête n'utilise pas le même que le corps).
     */
    public static void changerOs(CosmeticTransform t, Matrix4fc osAvant, Matrix4fc osApres, Forme avant, Forme apres) {
        Matrix4f passage = osApres.invertAffine(new Matrix4f()).mul(osAvant);
        Vector3f centre = passage.transformPosition(PlacementCalcul.centre(t, avant.centre));
        Matrix3f a = passage.get3x3(new Matrix3f()).mul(rotation(t)).scale(t.scale);
        if (avant != apres) {
            Matrix3f d = avant.vers(apres);
            if (d != null) a.mul(d.invert());
        }
        t.scale = borneTaille(Math.round(Math.cbrt(Math.abs(a.determinant())) * 1e4) / 1e4f);
        orienter(t, droite(a), apres.centre, centre);
    }

    /** Rotation la plus simple tirée d'une matrice (colonnes redressées une à une). */
    static Matrix3f droite(Matrix3f a) {
        Vector3f x = a.getColumn(0, new Vector3f()).normalize(), y = a.getColumn(1, new Vector3f());
        y.sub(new Vector3f(x).mul(x.dot(y))).normalize();
        return new Matrix3f(x, y, new Vector3f(x).cross(y));
    }

    /* ================================================================ symétrie */

    /**
     * Même place de l'autre côté du corps. Un modèle ne se dessine pas en miroir : on le tourne pour que le reflet se
     * confonde avec lui-même, le long de l'axe où il ressemble le plus à son reflet (l'épaisseur d'une lame, la largeur
     * d'un masque).
     */
    public static void symetrie(CosmeticTransform t, Forme f) {
        Vector3f n = f.axeSymetrie(), milieu = f.milieu(n), centre = centre(t, milieu);
        centre.x = -centre.x;
        Matrix3f r = rotation(t);
        Matrix3f reflet = new Matrix3f(1 - 2 * n.x * n.x, -2 * n.x * n.y, -2 * n.x * n.z,
            -2 * n.x * n.y, 1 - 2 * n.y * n.y, -2 * n.y * n.z,
            -2 * n.x * n.z, -2 * n.y * n.z, 1 - 2 * n.z * n.z);
        t.anchor = switch (t.anchor) {
            case RIGHT_HAND -> CosmeticTransform.Anchor.LEFT_HAND;
            case LEFT_HAND -> CosmeticTransform.Anchor.RIGHT_HAND;
            case RIGHT_ARM -> CosmeticTransform.Anchor.LEFT_ARM;
            case LEFT_ARM -> CosmeticTransform.Anchor.RIGHT_ARM;
            default -> t.anchor;
        };
        orienter(t, new Matrix3f().scaling(-1, 1, 1).mul(r).mul(reflet), milieu, centre);
    }

    /* ================================================================ forme de l'objet */

    /** Points de l'objet (sommets de son modèle, sous un {@code display} donné) et ce qu'on en déduit. */
    public static final class Forme {
        public final Vector3f[] points;
        /** Milieu de l'objet, mesuré le long de ses propres axes : c'est là que se pose le gizmo. */
        public final Vector3f centre = new Vector3f();
        /** Axes principaux (0 long, 1 large, 2 épais), et étendue le long de chacun. */
        public final Vector3f[] axes;
        public final float[] etendue = new float[3];
        private Vector3f symetrie;

        public Forme(Vector3f[] points) {
            this.points = points;
            centre.set(moyenne(points));
            axes = principaux(covariance(points, centre));
            for (Vector3f a : axes) centre.set(milieu(a));
            for (int i = 0; i < 3; i++) etendue[i] = etendue(axes[i]);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) if (etendue[j] < etendue[j + 1]) {
                float e = etendue[j];
                etendue[j] = etendue[j + 1];
                etendue[j + 1] = e;
                Vector3f v = axes[j];
                axes[j] = axes[j + 1];
                axes[j + 1] = v;
            }
        }

        public float etendue(Vector3fc axe) {
            float[] b = bornes(axe);
            return b[1] - b[0];
        }

        /** Le centre, ramené au milieu de l'objet le long de cet axe. */
        Vector3f milieu(Vector3fc axe) {
            float[] b = bornes(axe);
            return new Vector3f(axe).mul((b[0] + b[1]) / 2).add(centre);
        }

        /** Du plus loin derrière au plus loin devant le centre, le long de l'axe. */
        private float[] bornes(Vector3fc axe) {
            float lo = Float.POSITIVE_INFINITY, hi = Float.NEGATIVE_INFINITY;
            for (Vector3f p : points) {
                float d = (p.x - centre.x) * axe.x() + (p.y - centre.y) * axe.y() + (p.z - centre.z) * axe.z();
                lo = Math.min(lo, d);
                hi = Math.max(hi, d);
            }
            return lo > hi ? new float[2] : new float[]{lo, hi};
        }

        /** Partie linéaire du passage de cette forme à la même sous un autre {@code display} ; null si l'objet est plat. */
        public Matrix3f vers(Forme autre) {
            if (autre.points.length != points.length || points.length < 4) return null;
            Vector3f m = moyenne(points), n = moyenne(autre.points);
            Matrix3f c = new Matrix3f().zero(), k = new Matrix3f().zero();
            for (int i = 0; i < points.length; i++) {
                Vector3f p = new Vector3f(points[i]).sub(m), q = new Vector3f(autre.points[i]).sub(n);
                ajouter(c, p, p);
                ajouter(k, q, p);
            }
            float trace = c.m00 + c.m11 + c.m22;
            if (Math.abs(c.determinant()) < 1e-7f * trace * trace * trace) return null;
            return k.mul(c.invert());
        }

        /** Axe le long duquel l'objet ressemble le plus à son reflet ; à égalité, sa gauche-droite. */
        public Vector3f axeSymetrie() {
            if (symetrie != null) return symetrie;
            Vector3f[] essais = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), axes[2], axes[1], axes[0]};
            float mieux = Float.MAX_VALUE;
            for (Vector3f a : essais) {
                float e = dissemblance(a);
                if (e < mieux * 0.95f - 1e-5f) {
                    mieux = e;
                    symetrie = a;
                }
            }
            return symetrie = symetrie == null ? essais[0] : symetrie;
        }

        private float dissemblance(Vector3f n) {
            int pas = Math.max(1, points.length / 300);
            Vector3f milieu = milieu(n);
            float total = 0;
            for (int i = 0; i < points.length; i += pas) {
                Vector3f p = new Vector3f(points[i]).sub(milieu);
                p.sub(new Vector3f(n).mul(2 * p.dot(n))).add(milieu);
                float d = Float.MAX_VALUE;
                for (int j = 0; j < points.length; j += pas) d = Math.min(d, p.distanceSquared(points[j]));
                total += (float) Math.sqrt(d);
            }
            return total / Math.max(1, points.length / pas);
        }
    }

    private static Vector3f moyenne(Vector3f[] pts) {
        Vector3f m = new Vector3f();
        for (Vector3f p : pts) m.add(p);
        return pts.length == 0 ? m : m.div(pts.length);
    }

    private static Matrix3f covariance(Vector3f[] pts, Vector3f c) {
        Matrix3f m = new Matrix3f().zero();
        for (Vector3f p : pts) {
            Vector3f d = new Vector3f(p).sub(c);
            ajouter(m, d, d);
        }
        return m;
    }

    /** m += a × bᵀ */
    private static void ajouter(Matrix3f m, Vector3f a, Vector3f b) {
        m.m00 += a.x * b.x; m.m01 += a.y * b.x; m.m02 += a.z * b.x;
        m.m10 += a.x * b.y; m.m11 += a.y * b.y; m.m12 += a.z * b.y;
        m.m20 += a.x * b.z; m.m21 += a.y * b.z; m.m22 += a.z * b.z;
    }

    /** Vecteurs propres d'une matrice symétrique (rotations de Jacobi). */
    private static Vector3f[] principaux(Matrix3f s) {
        double[][] a = {{s.m00, s.m10, s.m20}, {s.m10, s.m11, s.m21}, {s.m20, s.m21, s.m22}};
        double[][] v = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        for (int tour = 0; tour < 12; tour++) {
            for (int p = 0; p < 2; p++) for (int q = p + 1; q < 3; q++) {
                if (Math.abs(a[p][q]) < 1e-12) continue;
                double th = 0.5 * Math.atan2(2 * a[p][q], a[q][q] - a[p][p]), c = Math.cos(th), sn = Math.sin(th);
                for (int k = 0; k < 3; k++) {
                    double x = a[k][p], y = a[k][q];
                    a[k][p] = c * x - sn * y;
                    a[k][q] = sn * x + c * y;
                }
                for (int k = 0; k < 3; k++) {
                    double x = a[p][k], y = a[q][k];
                    a[p][k] = c * x - sn * y;
                    a[q][k] = sn * x + c * y;
                    x = v[k][p];
                    y = v[k][q];
                    v[k][p] = c * x - sn * y;
                    v[k][q] = sn * x + c * y;
                }
            }
        }
        Vector3f[] r = new Vector3f[3];
        for (int i = 0; i < 3; i++) r[i] = new Vector3f((float) v[0][i], (float) v[1][i], (float) v[2][i]).normalize();
        return r;
    }
}
