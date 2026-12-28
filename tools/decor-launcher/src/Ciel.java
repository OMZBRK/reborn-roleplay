import java.util.List;
import java.util.Map;

/** Le ciel peint : dégradé réglable, soleil ou lune, étoiles carrées, nuages en blocs éclairés. */
final class Ciel {
    final double[] astre;       // direction du soleil ou de la lune (celle qui éclaire)
    private final double[] lueur; // côté le plus clair du ciel : celui de l'astre, sauf réglage « ciel_cap »
    final float[] eclat;        // couleur × puissance de l'astre
    final double tailleAstre;   // rayon angulaire pour des ombres douces
    private final double[][] coteAstre, coteOppose; // {hauteur en degrés, r, v, b}
    private final double etalement;
    private final float[] halo; private final double haloForce, haloSerre;
    final float[] ambiance = new float[3]; // force et teinte du ciel sur la scène
    // étoiles et lune visible
    private final double etoiles;
    private final double[] lune; private final double luneRayon; private final float luneEclat;
    // nuages
    private final boolean nuages;
    private double nBase, nCell, nHaut; private int nCouches, nTaille; private byte[] nGrille; private int nx0, nz0;
    private float[] nJour, nOmbre; private double nDensite, nFondu, nDessous; private double[] nAstre; private float[] nEclat;

    Ciel(Map<String, Object> j, double camX, double camZ) {
        astre = direction(Json.nombres(j.get("astre")));
        lueur = j.get("ciel_cap") == null ? astre : direction(new double[] {Json.nombre(j.get("ciel_cap"), 0), 5});
        float[] c = couleur(j.get("astre_couleur"));
        float p = (float) Json.nombre(j.get("astre_puissance"), 4);
        eclat = new float[] {c[0] * p, c[1] * p, c[2] * p};
        tailleAstre = Math.toRadians(Json.nombre(j.get("astre_taille"), 0.6));
        coteAstre = degrade(j.get("ciel_cote_astre"));
        coteOppose = degrade(j.get("ciel_cote_oppose"));
        etalement = Json.nombre(j.get("ciel_etalement"), 1.5);
        halo = couleur(j.getOrDefault("halo_couleur", "#ffd9a0"));
        haloForce = Json.nombre(j.get("halo_force"), 0);
        haloSerre = Json.nombre(j.get("halo_serre"), 40);
        double[] at = j.get("ciel_ambiance_teinte") == null ? new double[] {1, 1, 1} : Json.nombres(j.get("ciel_ambiance_teinte"));
        for (int k = 0; k < 3; k++) ambiance[k] = (float) (Json.nombre(j.get("ciel_ambiance"), 1) * at[k]);
        etoiles = Json.nombre(j.get("etoiles"), 0);
        if (j.get("lune") != null) {
            Map<String, Object> l = Json.objet(j.get("lune"));
            lune = direction(Json.nombres(l.get("place")));
            luneRayon = Math.toRadians(Json.nombre(l.get("rayon"), 3));
            luneEclat = (float) Json.nombre(l.get("eclat"), 1.2);
        } else { lune = null; luneRayon = 0; luneEclat = 0; }
        ombresNuages(j.get("ombres_nuages"));
        nuages = j.get("nuages") != null;
        if (nuages) {
            Map<String, Object> n = Json.objet(j.get("nuages"));
            nBase = Json.nombre(n.get("altitude"), 200); nCell = Json.nombre(n.get("case"), 12); nHaut = Json.nombre(n.get("couche"), 6);
            nCouches = (int) Json.nombre(n.get("couches"), 7);
            nJour = couleur(n.getOrDefault("couleur", "#ffffff")); nOmbre = couleur(n.getOrDefault("ombre", "#8090b0"));
            float po = (float) Json.nombre(n.get("ombre_puissance"), 0.5);
            for (int k = 0; k < 3; k++) nOmbre[k] *= po;
            nDensite = Json.nombre(n.get("densite"), 0.05); nFondu = Json.nombre(n.get("fondu"), 3500);
            // le soleil des nuages peut être plus bas que celui du sol : au couchant, il les éclaire par en dessous
            nAstre = n.get("astre") == null ? astre : direction(Json.nombres(n.get("astre")));
            nDessous = Json.nombre(n.get("dessous"), 0);
            nEclat = eclat.clone();
            if (n.get("lumiere") != null) {
                float[] q = couleur(n.get("lumiere"));
                float f = (float) Json.nombre(n.get("lumiere_puissance"), 3);
                for (int k = 0; k < 3; k++) nEclat[k] = q[k] * f;
            }
            fabriquerNuages(n, camX, camZ);
        }
    }

    /** {azimut, hauteur} en degrés ; azimut 0 = nord, 90 = est, 180 = sud, 270 = ouest. */
    static double[] direction(double[] ah) {
        double a = Math.toRadians(ah[0]), h = Math.toRadians(ah[1]);
        return new double[] {Math.sin(a) * Math.cos(h), Math.sin(h), -Math.cos(a) * Math.cos(h)};
    }

    static float[] couleur(Object o) { return Modeles.hexa(Integer.parseInt(((String) o).substring(1), 16)); }

    /** Liste de [hauteur°, "#couleur", puissance]. */
    private static double[][] degrade(Object o) {
        List<Object> l = Json.liste(o);
        double[][] r = new double[l.size()][];
        for (int i = 0; i < r.length; i++) {
            List<Object> e = Json.liste(l.get(i));
            float[] c = couleur(e.get(1));
            double p = e.size() > 2 ? (Double) e.get(2) : 1;
            r[i] = new double[] {(Double) e.get(0), c[0] * p, c[1] * p, c[2] * p};
        }
        return r;
    }

    private static double lire(double[][] g, double h, int k) {
        int n = g.length;
        if (h <= g[0][0]) return g[0][k];
        if (h >= g[n - 1][0]) return g[n - 1][k];
        int i = 0;
        while (h > g[i + 1][0]) i++;
        // courbe d'Hermite monotone : pas de bande visible aux points du dégradé
        double w = g[i + 1][0] - g[i][0], t = (h - g[i][0]) / w;
        double d = (g[i + 1][k] - g[i][k]) / w;
        double d0 = i == 0 ? d : (g[i][k] - g[i - 1][k]) / (g[i][0] - g[i - 1][0]);
        double d1 = i + 2 >= n ? d : (g[i + 2][k] - g[i + 1][k]) / (g[i + 2][0] - g[i + 1][0]);
        double m0 = d0 * d <= 0 ? 0 : 2 * d0 * d / (d0 + d), m1 = d1 * d <= 0 ? 0 : 2 * d1 * d / (d1 + d);
        double t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * g[i][k] + (t3 - 2 * t2 + t) * w * m0 + (3 * t2 - 2 * t3) * g[i + 1][k] + (t3 - t2) * w * m1;
    }

    /** Lumière du ciel nu dans une direction (sans astre, étoiles ni nuages). */
    void fond(double dx, double dy, double dz, float[] s) {
        if (table == null) preparer();
        double q = (Math.max(-1, Math.min(1, dy)) + 1) / 2 * (FINESSE - 1);
        int i = Math.min(FINESSE - 2, (int) q);
        float w = (float) (q - i);
        double lh = Math.sqrt(dx * dx + dz * dz), la = Math.sqrt(lueur[0] * lueur[0] + lueur[2] * lueur[2]);
        double cos = lh < 1e-6 || la < 1e-6 ? 0 : (dx * lueur[0] + dz * lueur[2]) / (lh * la);
        double f = Math.pow((cos + 1) / 2, etalement);
        double g = haloForce == 0 ? 0 : haloForce * Math.exp((dx * lueur[0] + dy * lueur[1] + dz * lueur[2] - 1) * haloSerre);
        for (int k = 0; k < 3; k++) {
            float a = table[i * 6 + k] * (1 - w) + table[i * 6 + 6 + k] * w, b = table[i * 6 + 3 + k] * (1 - w) + table[i * 6 + 9 + k] * w;
            s[k] = (float) (a * (1 - f) + b * f + halo[k] * g);
        }
    }

    private static final int FINESSE = 8192;
    private float[] table; // dégradés calculés d'avance : côté opposé puis côté de l'astre, selon dy

    private synchronized void preparer() {
        if (table != null) return;
        float[] t = new float[FINESSE * 6];
        for (int i = 0; i < FINESSE; i++) {
            double h = Math.toDegrees(Math.asin(i * 2.0 / (FINESSE - 1) - 1));
            for (int k = 0; k < 3; k++) { t[i * 6 + k] = (float) lire(coteOppose, h, k + 1); t[i * 6 + 3 + k] = (float) lire(coteAstre, h, k + 1); }
        }
        table = t;
    }

    private static double hachage(int a, int b, int c) {
        int h = a * 374761393 + b * 668265263 + c * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Étoiles et lune visibles, ajoutées au fond pour les rayons de la caméra. */
    void astres(double dx, double dy, double dz, float[] s) {
        if (etoiles > 0 && dy > 0) {
            // grille cubique : de petits carrés, comme dans le jeu
            double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz), m = Math.max(ax, Math.max(ay, az));
            int face = m == ax ? (dx > 0 ? 0 : 1) : m == ay ? 2 : (dz > 0 ? 4 : 5);
            double u = m == ax ? dz / ax : dx / m, v = m == ay ? dz / ay : dy / m;
            double g = 150;
            int iu = (int) Math.floor(u * g), iv = (int) Math.floor(v * g);
            double q = hachage(iu, iv, face);
            if (q < 0.030) {
                double cx = 0.25 + 0.5 * hachage(iu, iv, face + 11), cy = 0.25 + 0.5 * hachage(iu, iv, face + 23);
                double e = Math.pow(hachage(iu, iv, face + 37), 5);
                double demi = 0.06 + 0.11 * e;
                if (Math.abs(u * g - iu - cx) < demi && Math.abs(v * g - iv - cy) < demi) {
                    double b = etoiles * (0.25 + 2.2 * e) * Math.min(1, dy * 5);
                    double t = hachage(iu, iv, face + 51);
                    s[0] += b * (0.80 + 0.25 * t); s[1] += b * 0.90; s[2] += b * (1.12 - 0.22 * t);
                }
            }
        }
        if (lune != null) {
            double c = dx * lune[0] + dy * lune[1] + dz * lune[2];
            if (c > 0) {
                double a = Math.acos(Math.min(1, c));
                s[0] += 0.055 * luneEclat * Math.exp(-a / luneRayon * 0.9); s[1] += 0.065 * luneEclat * Math.exp(-a / luneRayon * 0.9); s[2] += 0.095 * luneEclat * Math.exp(-a / luneRayon * 0.9);
                // repère de la lune, dessinée en gros pixels
                double[] d = {-lune[2], 0, lune[0]};
                double l = Math.sqrt(d[0] * d[0] + d[2] * d[2]);
                double rx = d[0] / l, rz = d[2] / l;
                double ux = -rz * lune[1], uy = rz * lune[0] - rx * lune[2], uz = rx * lune[1];
                double u = (dx * rx + dz * rz) / c / Math.tan(luneRayon), v = (dx * ux + dy * uy + dz * uz) / c / Math.tan(luneRayon);
                if (Math.abs(u) < 1.1 && Math.abs(v) < 1.1) {
                    int n = 20;
                    int iu = (int) Math.floor((u + 1) / 2 * n), iv = (int) Math.floor((v + 1) / 2 * n);
                    double pu = (iu + 0.5) / n * 2 - 1, pv = (iv + 0.5) / n * 2 - 1;
                    if (pu * pu + pv * pv < 1.0) {
                        double mer = bruit(iu * 0.21 + 3.1, iv * 0.21 + 7.7, 5) * 0.65 + bruit(iu * 0.47, iv * 0.47, 9) * 0.35;
                        double e = mer > 0.56 ? 0.62 : mer > 0.48 ? 0.80 : 1.0;
                        e *= 0.90 + 0.14 * hachage(iu, iv, 77);
                        if (pu * pu + pv * pv > 0.80) e *= 0.90;
                        s[0] = (float) (luneEclat * e * 0.98); s[1] = (float) (luneEclat * e * 0.96); s[2] = (float) (luneEclat * e * 0.90);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ nuages

    private static double bruit(double x, double y, int g) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        double a = hachage(ix, iy, g), b = hachage(ix + 1, iy, g), c = hachage(ix, iy + 1, g), d = hachage(ix + 1, iy + 1, g);
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }

    // Ombres de nuages au sol : {force, taille en blocs, graine, x, z, rayon d'une éclaircie}
    private double[] ombres;

    void ombresNuages(Object o) {
        if (o == null) return;
        Map<String, Object> m = Json.objet(o);
        double[] e = m.get("eclaircie") == null ? new double[] {0, 0, 0} : Json.nombres(m.get("eclaircie"));
        ombres = new double[] {Json.nombre(m.get("force"), 0.6), Json.nombre(m.get("taille"), 400), Json.nombre(m.get("graine"), 1), e[0], e[1], e[2], Json.nombre(m.get("part"), 0.5)};
    }

    /** Part de soleil qui passe entre les nuages pour un point du monde. */
    double passage(double x, double y, double z) {
        if (ombres == null) return 1;
        double k = (y + 20) / Math.max(0.05, astre[1]);
        x -= astre[0] * k; z -= astre[2] * k;
        double u = x / ombres[1], v = z / ombres[1];
        int g = (int) ombres[2];
        double b = bruit(u, v, g) * 0.6 + bruit(u * 2.3 + 4, v * 2.3, g + 1) * 0.28 + bruit(u * 5.1, v * 5.1 + 8, g + 2) * 0.12;
        double s = Math.max(0, Math.min(1, (b - (1 - ombres[6])) / 0.12 + 0.5));
        s = s * s * (3 - 2 * s);
        if (ombres[5] > 0) {
            double d = Math.sqrt((x - ombres[3]) * (x - ombres[3]) + (z - ombres[4]) * (z - ombres[4])) / ombres[5];
            double c = Math.max(0, Math.min(1, (d - 0.75) / 0.6));
            s *= c * c * (3 - 2 * c);
        }
        return 1 - ombres[0] * s;
    }

    private void fabriquerNuages(Map<String, Object> n, double camX, double camZ) {
        nTaille = 1200;
        nx0 = (int) Math.floor(camX / nCell) - nTaille / 2; nz0 = (int) Math.floor(camZ / nCell) - nTaille / 2;
        nGrille = new byte[nTaille * nTaille]; // 4 bits : première couche pleine, 4 bits : dernière + 1
        double quantite = Json.nombre(n.get("quantite"), 0.45), ech = Json.nombre(n.get("echelle"), 26), etire = Json.nombre(n.get("etirement"), 1.8);
        int g = (int) Json.nombre(n.get("graine"), 1);
        double[] dec = n.get("decalage") == null ? new double[] {0, 0} : Json.nombres(n.get("decalage"));
        for (int z = 0; z < nTaille; z++) for (int x = 0; x < nTaille; x++) {
            double u = (x + nx0 + dec[0]) / (ech * etire), v = (z + nz0 + dec[1]) / ech;
            double b = bruit(u, v, g) * 0.50 + bruit(u * 2.1 + 9, v * 2.1, g + 1) * 0.26 + bruit(u * 4.6, v * 4.6 + 5, g + 2) * 0.15 + bruit(u * 9.7, v * 9.7, g + 3) * 0.09;
            double e = (b - (1 - quantite)) / 0.17; // 0 au bord, 1 au cœur
            if (e <= 0) continue;
            int milieu = Math.max(1, nCouches / 4);
            int haut = milieu + 1 + (int) Math.min(nCouches - milieu - 1, Math.pow(e, 0.8) * (nCouches - milieu));
            int bas = milieu - (int) Math.min(milieu, e * 1.6);
            nGrille[z * nTaille + x] = (byte) (bas << 4 | Math.min(15, haut));
        }
    }

    private boolean plein(int x, int y, int z) {
        x -= nx0; z -= nz0;
        if (x < 0 || z < 0 || x >= nTaille || z >= nTaille) return false;
        int g = nGrille[z * nTaille + x] & 255;
        return g != 0 && y >= g >> 4 && y < (g & 15);
    }

    /** Longueur traversée dans les nuages depuis un point vers l'astre (bornée). */
    private double epaisseurVersAstre(double x, double y, double z) {
        double l = 0, pas = nCell * 0.45;
        for (int i = 0; i < 26; i++) {
            x += nAstre[0] * pas; y += nAstre[1] * pas; z += nAstre[2] * pas;
            double h = y / nHaut;
            if (h < 0 || h >= nCouches) break;
            if (plein((int) Math.floor(x / nCell), (int) h, (int) Math.floor(z / nCell))) l += pas;
        }
        return l;
    }

    /**
     * Nuages devant un rayon de caméra : s reçoit couleur (prémultipliée) et s[3] l'opacité.
     * tmax : distance du premier obstacle (les nuages derrière la falaise sont cachés).
     */
    void nuages(double ox, double oy, double oz, double dx, double dy, double dz, double tmax, float alea, float[] s) {
        s[0] = s[1] = s[2] = s[3] = 0;
        if (!nuages || Math.abs(dy) < 1e-4) return;
        oy -= nBase;
        double h = nCouches * nHaut, ta = -oy / dy, tb = (h - oy) / dy;
        double t0 = Math.max(0, Math.min(ta, tb)), t1 = Math.min(tmax, Math.max(ta, tb));
        if (t1 <= t0 || t0 > nFondu * 4) return;
        t1 = Math.min(t1, nFondu * 4);
        double ix = 1 / dx, iy = 1 / dy, iz = 1 / dz;
        double t = t0 + 1e-6;
        int x = (int) Math.floor((ox + dx * t) / nCell), y = (int) Math.floor((oy + dy * t) / nHaut), z = (int) Math.floor((oz + dz * t) / nCell);
        y = Math.max(0, Math.min(nCouches - 1, y));
        int axe = 1;
        double trans = 1;
        float[] f = new float[3];
        for (int pas = 0; pas < 3000 && t < t1 && trans > 0.02; pas++) {
            double tx = dx > 0 ? ((x + 1) * nCell - ox) * ix : dx < 0 ? (x * nCell - ox) * ix : 1e30;
            double ty = dy > 0 ? ((y + 1) * nHaut - oy) * iy : (y * nHaut - oy) * iy;
            double tz = dz > 0 ? ((z + 1) * nCell - oz) * iz : dz < 0 ? (z * nCell - oz) * iz : 1e30;
            double tn = Math.min(t1, Math.min(tx, Math.min(ty, tz)));
            if (plein(x, y, z)) {
                double a = 1 - Math.exp(-(tn - t) * nDensite - (trans == 1 ? 0.35 : 0));
                double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
                double nl = axe == 0 ? -Math.signum(dx) * nAstre[0] : axe == 1 ? (dy > 0 ? nDessous - nAstre[1] : nAstre[1]) : -Math.signum(dz) * nAstre[2];
                double ep = epaisseurVersAstre(px + dx * alea * 2, py + dy * alea * 2, pz + dz * alea * 2);
                double soleil = Math.exp(-ep * 0.022) * (0.30 + 0.70 * Math.max(0, nl)) + 0.14 * Math.exp(-ep * 0.007);
                double c = dx * astre[0] + dy * astre[1] + dz * astre[2];
                double lisere = Math.pow(Math.max(0, c), 10) * 1.6 * Math.exp(-ep * 0.03);
                double hauteur = Math.max(0, Math.min(1, (py / h)));
                double ombre = (0.62 + 0.38 * hauteur) * (axe == 1 ? (dy > 0 ? 0.86 : 1.12) : 1);
                double voile = Math.exp(-t / nFondu);
                fond(dx, Math.max(0.01, dy), dz, f);
                a *= Math.min(1, voile * 1.6);
                for (int k = 0; k < 3; k++) {
                    double coul = nJour[k] * (nEclat[k] * (soleil + lisere) * 0.30) + nOmbre[k] * ombre;
                    s[k] += (float) (trans * a * (coul * voile + f[k] * (1 - voile)));
                }
                trans *= 1 - a;
                s[3] = (float) (1 - trans);
            }
            t = tn;
            if (tx <= ty && tx <= tz) { axe = 0; x += dx > 0 ? 1 : -1; }
            else if (ty <= tz) { axe = 1; y += dy > 0 ? 1 : -1; if (y < 0 || y >= nCouches) break; }
            else { axe = 2; z += dz > 0 ? 1 : -1; }
        }
        s[3] = (float) (1 - trans);
    }
}
