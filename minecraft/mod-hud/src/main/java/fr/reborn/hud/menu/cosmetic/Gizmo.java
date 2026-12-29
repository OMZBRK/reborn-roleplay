package fr.reborn.hud.menu.cosmetic;

import fr.reborn.hud.anchor.ProjectionMonde;
import fr.reborn.hud.cosmetic.AncrageReel;
import fr.reborn.hud.cosmetic.CosmeticTransform;
import fr.reborn.hud.cosmetic.PlacementCalcul;
import fr.reborn.hud.cosmetic.PlacementCalcul.Forme;
import fr.reborn.hud.cosmetic.PlacementCalcul.Vue;
import fr.reborn.hud.ui.DaKit;
import fr.reborn.hud.ui.LotTraits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Poignées de l'outil de placement, posées <b>sur l'objet tel qu'il est dessiné</b> ({@link AncrageReel}) : flèches le long
 * du corps (à droite, en haut, devant), anneaux autour des axes de l'objet, rond de taille, et l'objet lui-même, qu'on
 * attrape directement. Dessin, survol et glisser ; les calculs sont dans {@link PlacementCalcul}.
 */
final class Gizmo {

    enum Outil {
        DEPLACER("Déplacer"), TOURNER("Tourner"), TAILLE("Taille");

        final String nom;

        Outil(String nom) { this.nom = nom; }
    }

    /** Poignées : flèches 0 à 2, anneaux 3 à 5, puis rond de taille et objet. */
    static final int RIEN = -1, ANNEAU = 3, ROND = 6, OBJET = 7;
    /** Rayon où l'on prend toujours le point blanc du milieu, même caché derrière un autre objet. */
    static final float POINT = 5;
    /** À droite, en haut, devant ; mêmes couleurs pour les anneaux X, Y, Z. */
    static final int[] COULEURS = {0xFFE4604F, 0xFF8CBF5C, 0xFF5E9BE0};
    private static final int OMBRE = 0x9C120A0C, VIF = 0xFFFFF0C4;
    private static final float FLECHE = 46, RAYON = 42;
    private static final int POINTS = 72;

    private final Vue vue = new Vue();
    private final Matrix4f clip = new Matrix4f(), os = new Matrix4f();
    private final Vector3d camera = new Vector3d();
    private String id;
    private CosmeticTransform t;
    private Forme forme;
    private boolean pret;
    /** Centre visible de l'objet : dans le repère de l'os, dans le monde, à l'écran. */
    private Vector3f centre = new Vector3f();
    private final Vector3f monde = new Vector3f();
    private final Vector2f ecran = new Vector2f();
    /** Blocs par unité d'écran, à la distance de l'objet. */
    private float bloc;

    private int prise = RIEN;
    private float px, py;
    private CosmeticTransform depart;
    private Matrix3f rotDepart;
    private Vector3f centreDepart;
    private float tourne, dernier;
    /** Anneau vu par la tranche : on suit sa tangente à l'écran. */
    private Vector2f tangente;

    /** À appeler à chaque image, avant tout le reste. */
    void preparer(float w, float h, String id, CosmeticTransform t) {
        this.id = id;
        this.t = t;
        forme = id == null ? null : AncrageReel.forme(id, t.anchor);
        pret = ProjectionMonde.matrice(clip, camera) && forme != null && AncrageReel.os(id, t.anchor, camera, os);
        if (!pret) return;
        vue.regler(clip, w, h);
        placer();
    }

    private void placer() {
        centre = PlacementCalcul.centre(t, forme.centre);
        os.transformPosition(centre, monde);
        pret = vue.projeter(monde, ecran);
        if (pret) bloc = 1 / vue.parBloc(monde);
    }

    boolean pret() { return pret; }

    boolean enMain() { return prise != RIEN; }

    int prise() { return prise; }

    Vector2f ecran() { return ecran; }

    Vector3f centre() { return centre; }

    /* ================================================================ valeurs */

    /** Valeur montrée : pixels vers la droite, le haut, l'avant ; degrés ; pour cent. */
    float valeur(Outil o, int ligne) {
        return switch (o) {
            case DEPLACER -> -centre.get(ligne) * 16;
            case TOURNER -> ligne == 0 ? t.rotX : ligne == 1 ? t.rotY : t.rotZ;
            case TAILLE -> t.scale * 100;
        };
    }

    void regler(Outil o, int ligne, float v) {
        if (forme == null) return;
        centre = PlacementCalcul.centre(t, forme.centre);
        switch (o) {
            case DEPLACER -> centre.setComponent(ligne, -v / 16);
            case TOURNER -> {
                float a = (float) PlacementCalcul.tour(v);
                if (ligne == 0) t.rotX = a;
                else if (ligne == 1) t.rotY = a;
                else t.rotZ = a;
            }
            case TAILLE -> t.scale = PlacementCalcul.borneTaille(v / 100);
        }
        PlacementCalcul.poserCentre(t, forme.centre, centre);
    }

    static float pas(Outil o) { return o == Outil.DEPLACER ? 0.5f : 5; }

    static float pasFin(Outil o) { return o == Outil.DEPLACER ? 0.1f : 1; }

    /* ================================================================ survol */

    int survol(Outil o, float x, float y) {
        if (!pret) return RIEN;
        if (ecran.distance(x, y) < POINT) return OBJET;
        float mieux = 5;
        int r = RIEN;
        if (o == Outil.TAILLE) {
            if (Math.abs(ecran.distance(x, y) - RAYON) < 6) return ROND;
        } else for (int i = 0; i < 3; i++) {
            float d;
            if (o == Outil.DEPLACER) {
                float[] f = fleche(i);
                if (f == null) continue;
                d = PlacementCalcul.auSegment(x, y, f[0], f[1], f[2], f[3]);
            } else {
                d = Float.MAX_VALUE;
                float[] a = anneau(i, null);
                for (int k = 0; k < POINTS; k++) {
                    int j = (k + 1) % POINTS;
                    d = Math.min(d, PlacementCalcul.auSegment(x, y, a[2 * k], a[2 * k + 1], a[2 * j], a[2 * j + 1]));
                }
            }
            if (d < mieux) {
                mieux = d;
                r = o == Outil.DEPLACER ? i : ANNEAU + i;
            }
        }
        return r != RIEN ? r : PlacementCalcul.dedans(contour(id, t), x, y, 3) ? OBJET : RIEN;
    }

    /** Éloignement du milieu d'un objet porté. */
    float recul(String id, CosmeticTransform t) {
        Matrix4f m = new Matrix4f();
        Forme f = AncrageReel.forme(id, t.anchor);
        return f == null || !AncrageReel.os(id, t.anchor, camera, m) ? Float.MAX_VALUE : vue.recul(m.transformPosition(PlacementCalcul.centre(t, f.centre)));
    }

    /** Contour à l'écran d'un objet porté, celui en main ou un autre. */
    float[] contour(String id, CosmeticTransform t) {
        Matrix4f m = new Matrix4f();
        Forme f = AncrageReel.forme(id, t.anchor);
        if (f == null || !AncrageReel.os(id, t.anchor, camera, m)) return new float[0];
        m.mul(PlacementCalcul.matrice(t));
        float[] xy = new float[2 * f.points.length];
        Vector3f p = new Vector3f();
        Vector2f e = new Vector2f();
        int n = 0;
        for (Vector3f q : f.points) {
            if (!vue.projeter(m.transformPosition(q, p), e)) continue;
            xy[2 * n] = e.x;
            xy[2 * n++ + 1] = e.y;
        }
        return PlacementCalcul.contour(xy, n);
    }

    /** Sens des valeurs positives, dans le repère de l'os : sa droite, le haut, l'avant. */
    private static Vector3f sens(int i) { return new Vector3f().setComponent(i, -1); }

    private Vector3f versMonde(Vector3f dir) { return os.transformDirection(dir); }

    /** Flèche à l'écran (début, bout) ; null si elle vient droit vers l'œil. */
    private float[] fleche(int i) {
        Vector3f d = versMonde(sens(i)).normalize();
        Vector2f a = new Vector2f(), b = new Vector2f();
        if (!vue.projeter(new Vector3f(d).mul(9 * bloc).add(monde), a) || !vue.projeter(d.mul(FLECHE * bloc).add(monde), b)) return null;
        return a.distance(b) < 9 ? null : new float[]{a.x, a.y, b.x, b.y};
    }

    /** Anneau à l'écran ; {@code devant} (facultatif) : quels points sont de notre côté de l'objet. */
    private float[] anneau(int i, boolean[] devant) {
        Matrix3f r = rotDepart != null && prise >= ANNEAU && prise < ROND ? rotDepart : PlacementCalcul.rotation(t);
        Vector3f u = versMonde(r.getColumn((i + 1) % 3, new Vector3f())).normalize(RAYON * bloc),
            v = versMonde(r.getColumn((i + 2) % 3, new Vector3f())).normalize(RAYON * bloc), p = new Vector3f();
        float[] xy = new float[2 * POINTS];
        Vector2f e = new Vector2f();
        for (int k = 0; k < POINTS; k++) {
            double a = 2 * Math.PI * k / POINTS;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            p.set(u.x * c + v.x * s, u.y * c + v.y * s, u.z * c + v.z * s).add(monde);
            vue.projeter(p, e);
            xy[2 * k] = e.x;
            xy[2 * k + 1] = e.y;
            if (devant != null) devant[k] = vue.recul(p) <= vue.recul(monde) + 0.02f * RAYON * bloc;
        }
        return xy;
    }

    /* ================================================================ glisser */

    void prendre(int poignee, float x, float y) {
        prise = poignee;
        px = x;
        py = y;
        depart = t.copy();
        rotDepart = PlacementCalcul.rotation(t);
        centreDepart = new Vector3f(centre);
        tourne = 0;
        tangente = null;
        if (poignee >= ANNEAU && poignee < ROND) {
            dernier = angle(poignee - ANNEAU, x, y);
            if (Float.isNaN(dernier)) {
                Vector3f a = axe(poignee - ANNEAU), versNous = new Vector3f(vue.oeil()).sub(monde);
                Vector2f e = new Vector2f();
                vue.projeter(a.cross(versNous).normalize(bloc).add(monde), e);
                tangente = e.sub(ecran);
                if (tangente.length() > 1e-3f) tangente.normalize();
            }
        }
    }

    private Vector3f axe(int i) { return versMonde(rotDepart.getColumn(i, new Vector3f())).normalize(); }

    private float angle(int i, float x, float y) {
        return PlacementCalcul.surAnneau(vue, os.transformPosition(centreDepart, new Vector3f()), axe(i),
            versMonde(rotDepart.getColumn((i + 1) % 3, new Vector3f())).normalize(), x, y);
    }

    /** {@code libre} : sans accroche. */
    void tirer(float x, float y, boolean libre) {
        if (prise == RIEN || forme == null) return;
        Vector3f c = new Vector3f(centreDepart), p = os.transformPosition(centreDepart, new Vector3f());
        if (prise < ANNEAU) {
            Vector3f d = versMonde(sens(prise));
            float s = PlacementCalcul.surAxe(vue, p, d, x, y) - PlacementCalcul.surAxe(vue, p, d, px, py);
            if (Float.isNaN(s)) return;
            float v = c.get(prise) - Math.max(-8, Math.min(8, s));
            c.setComponent(prise, libre ? v : PlacementCalcul.accrocher(v, PlacementCalcul.PAS_POS));
            PlacementCalcul.poserCentre(t, forme.centre, c);
        } else if (prise < ROND) {
            int i = prise - ANNEAU;
            if (tangente != null) tourne = ((x - px) * tangente.x + (y - py) * tangente.y) / RAYON;
            else {
                float a = angle(i, x, y);
                if (Float.isNaN(a)) return;
                tourne += (float) Math.toRadians(PlacementCalcul.tour(Math.toDegrees(a - dernier)));
                dernier = a;
            }
            PlacementCalcul.tourner(t, rotDepart, i, (float) Math.toRadians(tourneDeg(libre)), forme.centre, c);
        } else if (prise == ROND) {
            float s = depart.scale * ecran.distance(x, y) / Math.max(4, ecran.distance(px, py));
            t.scale = PlacementCalcul.borneTaille(libre ? s : PlacementCalcul.accrocher(s, PlacementCalcul.PAS_TAILLE));
            PlacementCalcul.poserCentre(t, forme.centre, c);
        } else {
            Vector3f d = PlacementCalcul.dansLePlan(vue, p, x, y, new Vector3f()).sub(PlacementCalcul.dansLePlan(vue, p, px, py, new Vector3f()));
            c.add(os.invertAffine(new Matrix4f()).transformDirection(d));
            if (!libre) for (int i = 0; i < 3; i++) c.setComponent(i, PlacementCalcul.accrocher(c.get(i), PlacementCalcul.PAS_POS));
            PlacementCalcul.poserCentre(t, forme.centre, c);
        }
        placer();
    }

    private float tourneDeg(boolean libre) {
        float d = (float) Math.toDegrees(tourne);
        return libre ? d : PlacementCalcul.accrocher(d, PlacementCalcul.PAS_ANGLE);
    }

    /** Fin du geste ; rend le placement d'avant, pour « Annuler ». */
    CosmeticTransform lacher() {
        prise = RIEN;
        rotDepart = null;
        return depart;
    }

    /** Molette sur une poignée : un cran fin. */
    void affiner(int poignee, int crans) {
        if (forme == null) return;
        if (poignee < ANNEAU) regler(Outil.DEPLACER, poignee, valeur(Outil.DEPLACER, poignee) + crans * pasFin(Outil.DEPLACER));
        else if (poignee < ROND) PlacementCalcul.tourner(t, PlacementCalcul.rotation(t), poignee - ANNEAU, (float) Math.toRadians(crans), forme.centre, centre);
        else regler(Outil.TAILLE, 0, valeur(Outil.TAILLE, 0) + crans);
    }

    /** Ce que fait le geste en cours, pour la bulle près de la souris. */
    String bulle(boolean libre) {
        if (prise < ANNEAU) return RepositionScreen.nombre(valeur(Outil.DEPLACER, prise), 1) + " px";
        if (prise < ROND) return (tourne > 0 ? "+" : "") + RepositionScreen.nombre(tourneDeg(libre), 0) + "°";
        return prise == ROND ? RepositionScreen.nombre(t.scale * 100, 0) + " %" : null;
    }

    /** Banc : un point de la poignée, côté visible. */
    float[] milieu(int p) {
        if (p == ROND) return new float[]{ecran.x + RAYON, ecran.y};
        if (p == OBJET) return new float[]{ecran.x, ecran.y};
        if (p < ANNEAU) {
            float[] f = fleche(p);
            return f == null ? null : new float[]{(f[0] + f[2]) / 2, (f[1] + f[3]) / 2};
        }
        boolean[] devant = new boolean[POINTS];
        float[] xy = anneau(p - ANNEAU, devant);
        int k = 0;
        while (!devant[k] || !devant[(k + 9) % POINTS]) k++;
        k = (k + 4) % POINTS;
        return new float[]{xy[2 * k], xy[2 * k + 1]};
    }

    /* ================================================================ dessin */

    void dessiner(GuiGraphicsExtractor ctx, Outil o, int survol) {
        if (!pret) return;
        int vif = prise != RIEN ? prise : survol;
        LotTraits l = LotTraits.ouvrir(ctx);
        if (o == Outil.DEPLACER && prise != ROND) {
            // la plus lointaine d'abord
            Integer[] ordre = {0, 1, 2};
            java.util.Arrays.sort(ordre, (a, b) -> Float.compare(vue.recul(versMonde(sens(b))), vue.recul(versMonde(sens(a)))));
            for (int i : ordre) fleche(l, i, vif);
        } else if (o == Outil.TOURNER) {
            for (int i = 0; i < 3; i++) if (vif != ANNEAU + i) anneau(l, i, vif);
            if (vif >= ANNEAU && vif < ROND) anneau(l, vif - ANNEAU, vif);
        } else rond(l, vif);
        l.disque(ecran.x, ecran.y, 3.4f, OMBRE).disque(ecran.x, ecran.y, 2.4f, vif == OBJET ? VIF : DaKit.CREME);
        l.fermer();
    }

    private int couleur(int i, int poignee, int vif) {
        if (vif == poignee) return VIF;
        return prise != RIEN ? DaKit.alpha(COULEURS[i], 0.25f) : COULEURS[i];
    }

    private void fleche(LotTraits l, int i, int vif) {
        float[] f = fleche(i);
        if (f == null) return;
        int col = couleur(i, i, vif);
        float dx = f[2] - f[0], dy = f[3] - f[1], n = (float) Math.hypot(dx, dy), a = Math.min(1, (n - 9) / 10);
        dx /= n;
        dy /= n;
        col = DaKit.alpha(col, a);
        int om = DaKit.alpha(OMBRE, a * (prise == RIEN || vif == i ? 1 : 0.3f));
        if (prise == i) l.trait(f[0] - dx * 400, f[1] - dy * 400, f[2] + dx * 400, f[3] + dy * 400, 0.6f, DaKit.alpha(VIF, 0.4f));
        float tx = f[2], ty = f[3], bx = tx - dx * 10, by = ty - dy * 10;
        l.trait(f[0], f[1], bx, by, 4f, om).polygone(new float[]{tx + dx * 2, ty + dy * 2, bx - dx - dy * 6, by - dy + dx * 6, bx - dx + dy * 6, by - dy - dx * 6}, om);
        l.trait(f[0], f[1], bx, by, 2.2f, col).polygone(new float[]{tx, ty, bx - dy * 4.6f, by + dx * 4.6f, bx + dy * 4.6f, by - dx * 4.6f}, col);
    }

    private void anneau(LotTraits l, int i, int vif) {
        boolean[] devant = new boolean[POINTS];
        float[] xy = anneau(i, devant);
        int col = couleur(i, ANNEAU + i, vif);
        int[] c = new int[POINTS], om = new int[POINTS];
        for (int k = 0; k < POINTS; k++) {
            c[k] = devant[k] ? col : DaKit.alpha(col, 0.28f);
            om[k] = devant[k] && prise == RIEN ? OMBRE : 0;
        }
        l.courbe(xy, POINTS, true, 4f, om).courbe(xy, POINTS, true, vif == ANNEAU + i ? 2.8f : 2.2f, c);
        if (prise == ANNEAU + i && tangente == null) {
            Vector3f u = versMonde(rotDepart.getColumn((i + 1) % 3, new Vector3f())).normalize(),
                v = versMonde(rotDepart.getColumn((i + 2) % 3, new Vector3f())).normalize();
            for (float a : new float[]{dernier - tourne, dernier}) {
                Vector2f e = new Vector2f();
                vue.projeter(new Vector3f(u).mul((float) Math.cos(a)).add(new Vector3f(v).mul((float) Math.sin(a))).mul(RAYON * bloc).add(monde), e);
                l.trait(ecran.x, ecran.y, e.x, e.y, 1.2f, a == dernier ? VIF : DaKit.alpha(VIF, 0.45f));
            }
        }
    }

    private void rond(LotTraits l, int vif) {
        int col = vif == ROND ? VIF : DaKit.OR;
        float r = prise == ROND ? RAYON * t.scale / depart.scale : RAYON;
        float[] xy = new float[2 * POINTS];
        int[] c = new int[POINTS], om = new int[POINTS];
        for (int k = 0; k < POINTS; k++) {
            double a = 2 * Math.PI * k / POINTS;
            xy[2 * k] = ecran.x + r * (float) Math.cos(a);
            xy[2 * k + 1] = ecran.y + r * (float) Math.sin(a);
            c[k] = col;
            om[k] = OMBRE;
        }
        l.courbe(xy, POINTS, true, 4f, om).courbe(xy, POINTS, true, 2.2f, c);
        for (int k = 0; k < 4; k++) {
            double a = Math.PI / 4 + Math.PI / 2 * k;
            float x = ecran.x + r * (float) Math.cos(a), y = ecran.y + r * (float) Math.sin(a);
            l.polygone(new float[]{x - 4, y - 4, x + 4, y - 4, x + 4, y + 4, x - 4, y + 4}, OMBRE)
                .polygone(new float[]{x - 3, y - 3, x + 3, y - 3, x + 3, y + 3, x - 3, y + 3}, col);
        }
    }

    /** Entoure un autre objet porté, survolé. */
    static void entourer(GuiGraphicsExtractor ctx, float[] contour, int col) {
        int n = contour.length / 2;
        if (n < 3) return;
        int[] c = new int[n], om = new int[n];
        java.util.Arrays.fill(c, col);
        java.util.Arrays.fill(om, OMBRE);
        LotTraits.ouvrir(ctx).courbe(contour, n, true, 3f, om).courbe(contour, n, true, 1.4f, c).fermer();
    }
}
