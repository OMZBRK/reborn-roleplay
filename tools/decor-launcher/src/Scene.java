import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Le monde prêt à être parcouru par des rayons : états cuits, teintes de biome, lampes, et le parcours de grille. */
final class Scene {
    final Monde monde;
    final Modeles modeles;
    final Modeles.Etat[] etats;
    final byte[] genre;
    final float[][] teintes; // par case de 4×4 blocs : 9 valeurs (herbe, feuillage, eau), par biome mélangé
    final int solY;          // hauteur de la plaine au-delà de la map
    float[] solCouleur = {0.055f, 0.100f, 0.030f};

    /** Lampe ponctuelle. */
    static final class Lampe { double x, y, z; float r, v, b; int bx, by, bz; float rayon; }
    final List<Lampe> lampes = new ArrayList<>();
    private Lampe[][] grille; // lampes proches, par case de 16×16×16
    private int gx0, gy0, gz0, gnx, gny, gnz;

    /** Un rayon et ce qu'il a touché. */
    static final class Rayon {
        double ox, oy, oz, dx, dy, dz;
        float cone0, cone;     // largeur du faisceau au départ et par bloc parcouru
        long graine;           // hasard propre au fil
        // résultat
        double t;
        int bx, by, bz, etat;
        float nx, ny, nz, r, v, b, emission;
        boolean eau, mince, plaine;

        float hasard() {
            graine ^= graine << 13; graine ^= graine >>> 7; graine ^= graine << 17;
            return (graine >>> 40) * 0x1p-24f;
        }
    }

    Scene(Monde m, Modeles mod, int solY) throws IOException {
        monde = m; modeles = mod; this.solY = solY;
        int n = m.etats.size();
        etats = new Modeles.Etat[n];
        genre = new byte[n];
        for (int i = 0; i < n; i++) { etats[i] = mod.etat(m.etats.get(i)); genre[i] = (byte) etats[i].genre; }
        mesurerVide();
        // teintes de biome adoucies (moyenne 5×5 cases)
        float[][] parBiome = new float[m.biomes.size()][];
        for (int i = 0; i < parBiome.length; i++) parBiome[i] = mod.biome(m.biomes.get(i));
        int w = m.nx * 4, h = m.nz * 4;
        teintes = new float[9][];
        boolean unSeul = parBiome.length == 1;
        for (int k = 0; k < 9; k++) {
            if (unSeul) { teintes[k] = new float[] {parBiome[0][k]}; continue; }
            teintes[k] = new float[w * h];
            for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
                float s = 0; int c = 0;
                for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                    int a = x + dx, b = z + dz;
                    if (a < 0 || b < 0 || a >= w || b >= h) continue;
                    s += parBiome[m.biomeSurface[b * w + a]][k]; c++;
                }
                teintes[k][z * w + x] = s / c;
            }
        }
    }

    float teinte(int k, int x, int z) {
        float[] t = teintes[k];
        if (t.length == 1) return t[0];
        int w = monde.nx * 4, a = (x >> 2) - monde.sx0 * 4, b = (z >> 2) - monde.sz0 * 4;
        if (a < 0 || b < 0 || a >= w || b >= monde.nz * 4) return t[0];
        return t[b * w + a];
    }

    // ------------------------------------------------------------------ lampes

    void chercherLampes(double cx, double cz, double rayon) {
        Monde m = monde;
        for (int sy = 0; sy < m.ny; sy++) for (int sz = 0; sz < m.nz; sz++) for (int sx = 0; sx < m.nx; sx++) {
            Monde.Section s = m.sections[(sy * m.nz + sz) * m.nx + sx];
            if (s == null || s.unique >= 0) continue;
            double ddx = (sx + m.sx0) * 16 + 8 - cx, ddz = (sz + m.sz0) * 16 + 8 - cz;
            if (ddx * ddx + ddz * ddz > rayon * rayon) continue;
            boolean utile = false;
            for (int e : s.palette) if (etats[e].lumiere > 0) utile = true;
            if (!utile) continue;
            for (int i = 0; i < 4096; i++) {
                Modeles.Etat e = etats[s.etat(i)];
                if (e.lumiere <= 0) continue;
                int x = (sx + m.sx0) * 16 + (i & 15), y = (sy + m.sy0) * 16 + (i >> 8), z = (sz + m.sz0) * 16 + (i >> 4 & 15);
                if (m.poses.contains(Monde.cle(x, y, z))) continue; // leur lumière est réglée dans la vue
                float p = e.lumiere / 15f;
                ajouterLampe(x + 0.5, y + 0.5, z + 0.5, e.couleurLumiere[0] * p, e.couleurLumiere[1] * p, e.couleurLumiere[2] * p, 0.3f);
            }
        }
    }

    void ajouterLampe(double x, double y, double z, float r, float v, float b, float rayon) {
        Lampe l = new Lampe();
        l.x = x; l.y = y; l.z = z; l.r = r; l.v = v; l.b = b; l.rayon = rayon;
        l.bx = (int) Math.floor(x); l.by = (int) Math.floor(y); l.bz = (int) Math.floor(z);
        lampes.add(l);
    }

    boolean libre(double x, double y, double z) {
        return genre[monde.etat((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z))] != Modeles.CUBE;
    }

    /** Vrai si le point est dans une pièce : de l'air, un sol tout près, un plafond pas trop haut, des murs des quatre côtés. */
    boolean dedans(double x, double y, double z) {
        if (!libre(x, y, z)) return false;
        Rayon r = new Rayon();
        r.graine = 7;
        double[][] d = {{0, -1, 0, 6}, {0, 1, 0, 9}, {1, 0, 0, 26}, {-1, 0, 0, 26}, {0, 0, 1, 26}, {0, 0, -1, 26}};
        for (double[] k : d) {
            r.ox = x; r.oy = y; r.oz = z; r.dx = k[0] + 1e-5; r.dy = k[1] + 1e-5; r.dz = k[2] + 1e-5;
            if (!tracer(r, k[3], true)) return false;
        }
        return true;
    }

    void rangerLampes(double portee) {
        if (lampes.isEmpty()) return;
        double x0 = 1e9, y0 = 1e9, z0 = 1e9, x1 = -1e9, y1 = -1e9, z1 = -1e9;
        for (Lampe l : lampes) {
            x0 = Math.min(x0, l.x); y0 = Math.min(y0, l.y); z0 = Math.min(z0, l.z);
            x1 = Math.max(x1, l.x); y1 = Math.max(y1, l.y); z1 = Math.max(z1, l.z);
        }
        gx0 = (int) Math.floor((x0 - portee) / 16); gy0 = (int) Math.floor((y0 - portee) / 16); gz0 = (int) Math.floor((z0 - portee) / 16);
        gnx = (int) Math.floor((x1 + portee) / 16) - gx0 + 1; gny = (int) Math.floor((y1 + portee) / 16) - gy0 + 1; gnz = (int) Math.floor((z1 + portee) / 16) - gz0 + 1;
        grille = new Lampe[gnx * gny * gnz][];
        List<Lampe> tas = new ArrayList<>();
        for (int y = 0; y < gny; y++) for (int z = 0; z < gnz; z++) for (int x = 0; x < gnx; x++) {
            tas.clear();
            double cx = (x + gx0) * 16 + 8, cy = (y + gy0) * 16 + 8, cz = (z + gz0) * 16 + 8;
            for (Lampe l : lampes) {
                double d = Math.sqrt((l.x - cx) * (l.x - cx) + (l.y - cy) * (l.y - cy) + (l.z - cz) * (l.z - cz));
                if (d < portee + 14) tas.add(l);
            }
            if (!tas.isEmpty()) grille[(y * gnz + z) * gnx + x] = tas.toArray(new Lampe[0]);
        }
    }

    Lampe[] lampesProches(double x, double y, double z) {
        if (grille == null) return null;
        int a = ((int) Math.floor(x) >> 4) - gx0, b = ((int) Math.floor(y) >> 4) - gy0, c = ((int) Math.floor(z) >> 4) - gz0;
        if (a < 0 || b < 0 || c < 0 || a >= gnx || b >= gny || c >= gnz) return null;
        return grille[(b * gnz + c) * gnx + a];
    }

    // ------------------------------------------------------------------ parcours

    private static final int[] OPPOSE = {1, 0, 3, 2, 5, 4};

    /**
     * Avance le rayon jusqu'au premier bloc touché avant tmax. En mode ombre, on ne cherche que « y a-t-il un obstacle ».
     * L'eau ne fait pas d'ombre. Renvoie faux si rien n'est touché (ciel).
     */
    boolean tracer(Rayon r, double tmax, boolean ombre) {
        final Monde m = monde;
        final double ox = r.ox, oy = r.oy, oz = r.oz, dx = r.dx, dy = r.dy, dz = r.dz;
        final double ix = 1 / dx, iy = 1 / dy, iz = 1 / dz;
        final int bx0 = m.sx0 * 16, bz0 = m.sz0 * 16, by0 = m.sy0 * 16, bx1 = bx0 + m.nx * 16, bz1 = bz0 + m.nz * 16, by1 = m.yMax;
        double t = 0;
        int axe = -1;
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        if (x < bx0 || x >= bx1 || y < by0 || y >= by1 || z < bz0 || z >= bz1) {
            // entrée dans la boîte du monde
            double t0 = 0, t1 = 1e30;
            for (int a = 0; a < 3; a++) {
                double o = a == 0 ? ox : a == 1 ? oy : oz, i = a == 0 ? ix : a == 1 ? iy : iz;
                double b0 = a == 0 ? bx0 : a == 1 ? by0 : bz0, b1 = a == 0 ? bx1 : a == 1 ? by1 : bz1;
                double ta = (b0 - o) * i, tb = (b1 - o) * i;
                if (ta > tb) { double q = ta; ta = tb; tb = q; }
                if (ta > t0) { t0 = ta; axe = a; }
                if (tb < t1) t1 = tb;
            }
            if (t0 >= t1 || t0 > tmax) return plaine(r, tmax, ombre);
            t = t0;
            x = Math.max(bx0, Math.min(bx1 - 1, (int) Math.floor(ox + dx * t)));
            y = Math.max(by0, Math.min(by1 - 1, (int) Math.floor(oy + dy * t)));
            z = Math.max(bz0, Math.min(bz1 - 1, (int) Math.floor(oz + dz * t)));
        }
        final byte[] vide = this.vide;
        final int gx = m.nx * 4, gy = videHaut;
        Monde.Section s = null;
        int sx = Integer.MIN_VALUE, sy = 0, sz = 0;
        for (int pas = 0; pas < 20000; pas++) {
            int d = vide[(((z - bz0) >> 2) * gx + ((x - bx0) >> 2)) * gy + ((y - by0) >> 2)];
            if (d == 0) {
                int cx = x >> 4, cy = y >> 4, cz = z >> 4;
                if (cx != sx || cy != sy || cz != sz) { s = m.sections[((cy - m.sy0) * m.nz + cz - m.sz0) * m.nx + cx - m.sx0]; sx = cx; sy = cy; sz = cz; }
                int i = (y & 15) << 8 | (z & 15) << 4 | (x & 15);
                int e = s.unique >= 0 ? s.unique : s.palette[s.petit != null ? s.petit[i] & 255 : s.grand[i] & 0xFFFF];
                int g = genre[e];
                if (g == Modeles.CUBE) {
                    if (axe >= 0) {
                        if (ombre) return true;
                        toucherCube(r, e, x, y, z, t, axe);
                        return true;
                    }
                } else if (g == Modeles.FACES) {
                    if (toucherFaces(r, e, x, y, z, tmax, ombre)) return true;
                } else if (g == Modeles.EAU && !ombre) {
                    if (toucherEau(r, e, x, y, z, tmax)) return true;
                }
                double tx = dx > 0 ? (x + 1 - ox) * ix : dx < 0 ? (x - ox) * ix : 1e30;
                double ty = dy > 0 ? (y + 1 - oy) * iy : dy < 0 ? (y - oy) * iy : 1e30;
                double tz = dz > 0 ? (z + 1 - oz) * iz : dz < 0 ? (z - oz) * iz : 1e30;
                if (tx <= ty && tx <= tz) { t = tx; axe = 0; x += dx > 0 ? 1 : -1; if (x < bx0 || x >= bx1) return plaine(r, tmax, ombre); }
                else if (ty <= tz) { t = ty; axe = 1; y += dy > 0 ? 1 : -1; if (y < by0 || y >= by1) return plaine(r, tmax, ombre); }
                else { t = tz; axe = 2; z += dz > 0 ? 1 : -1; if (z < bz0 || z >= bz1) return plaine(r, tmax, ombre); }
            } else {
                // tout est vide à moins de d cases de 4 blocs : on saute jusqu'au bord de cette boîte
                int k = (d - 1) << 2;
                int lx = (x & -4) - k, ly = (y & -4) - k, lz = (z & -4) - k, hx = lx + 2 * k + 4, hy = ly + 2 * k + 4, hz = lz + 2 * k + 4;
                double tx = dx > 0 ? (hx - ox) * ix : dx < 0 ? (lx - ox) * ix : 1e30;
                double ty = dy > 0 ? (hy - oy) * iy : dy < 0 ? (ly - oy) * iy : 1e30;
                double tz = dz > 0 ? (hz - oz) * iz : dz < 0 ? (lz - oz) * iz : 1e30;
                if (tx <= ty && tx <= tz) {
                    t = tx; axe = 0; x = dx > 0 ? hx : lx - 1;
                    y = borne(sol(oy + dy * t), ly, hy); z = borne(sol(oz + dz * t), lz, hz);
                } else if (ty <= tz) {
                    t = ty; axe = 1; y = dy > 0 ? hy : ly - 1;
                    x = borne(sol(ox + dx * t), lx, hx); z = borne(sol(oz + dz * t), lz, hz);
                } else {
                    t = tz; axe = 2; z = dz > 0 ? hz : lz - 1;
                    x = borne(sol(ox + dx * t), lx, hx); y = borne(sol(oy + dy * t), ly, hy);
                }
                if (x < bx0 || x >= bx1 || y < by0 || y >= by1 || z < bz0 || z >= bz1) return plaine(r, tmax, ombre);
            }
            if (t > tmax) return false;
        }
        return false;
    }

    private static int sol(double v) { int i = (int) v; return v < i ? i - 1 : i; }

    private static int borne(int v, int bas, int haut) { return v < bas ? bas : v >= haut ? haut - 1 : v; }

    /** Distance (en cases de 4 blocs) jusqu'à la matière la plus proche, 0 si la case en contient. */
    private byte[] vide;
    private int videHaut;

    private void mesurerVide() {
        Monde m = monde;
        final int gx = m.nx * 4, gy = Math.min(m.ny * 4, (m.yMax - m.sy0 * 16) / 4), gz = m.nz * 4, max = 30;
        // rangé par colonnes (y d'abord) : un rayon qui monte ou descend reste dans la même ligne de cache
        byte[] v = new byte[gx * gy * gz];
        videHaut = gy;
        java.util.Arrays.fill(v, (byte) max);
        for (int z = 0; z < m.nz; z++) for (int x = 0; x < m.nx; x++) for (int y = 0; y < gy; y++) {
            Monde.Section s = m.sections[((y >> 2) * m.nz + z) * m.nx + x];
            if (s == null) continue;
            long o = s.occupe >>> ((y & 3) << 4);
            for (int k = 0; k < 16; k++) if ((o >>> k & 1) != 0) v[((z * 4 + (k >> 2)) * gx + x * 4 + (k & 3)) * gy + y] = 0;
        }
        // distance « d'échiquier » : le pire des trois axes, propagée axe par axe
        java.util.stream.IntStream.range(0, gz).parallel().forEach(z -> {
            byte[] t = new byte[Math.max(gy, gx)], u = new byte[t.length];
            for (int x = 0; x < gx; x++) balayer(v, (z * gx + x) * gy, 1, gy);
            for (int y = 0; y < gy; y++) etendre(v, z * gx * gy + y, gy, gx, t, u);
        });
        java.util.stream.IntStream.range(0, gx).parallel().forEach(x -> {
            byte[] t = new byte[gz], u = new byte[gz];
            for (int y = 0; y < gy; y++) etendre(v, x * gy + y, gx * gy, gz, t, u);
        });
        vide = v;
    }

    private static void balayer(byte[] v, int o, int pas, int n) {
        int d = 30;
        for (int i = 0; i < n; i++) { int k = o + i * pas; d = Math.min(d + 1, v[k]); v[k] = (byte) d; }
        d = 30;
        for (int i = n - 1; i >= 0; i--) { int k = o + i * pas; d = Math.min(d + 1, v[k]); v[k] = (byte) d; }
    }

    /** Pour chaque case : min sur j de max(|i − j|, valeur(j)). */
    private static void etendre(byte[] v, int o, int pas, int n, byte[] t, byte[] r) {
        boolean rien = true;
        for (int i = 0; i < n; i++) { t[i] = v[o + i * pas]; if (t[i] < 30) rien = false; }
        if (rien) return;
        for (int i = 0; i < n; i++) {
            int b = t[i];
            for (int k = 1; k < b; k++) {
                if (i - k >= 0) b = Math.min(b, Math.max(k, t[i - k]));
                if (i + k < n) b = Math.min(b, Math.max(k, t[i + k]));
            }
            r[i] = (byte) b;
        }
        for (int i = 0; i < n; i++) v[o + i * pas] = r[i];
    }

    /** Au-delà de la map : une plaine lointaine, que la brume mange. */
    private boolean plaine(Rayon r, double tmax, boolean ombre) {
        if (ombre || r.dy >= -1e-6) return false;
        double t = (solY - r.oy) / r.dy;
        if (t <= 0 || t > tmax) return false;
        r.t = t; r.nx = 0; r.ny = 1; r.nz = 0; r.emission = 0; r.eau = false; r.mince = false; r.plaine = true;
        r.r = solCouleur[0]; r.v = solCouleur[1]; r.b = solCouleur[2]; r.etat = 0;
        return true;
    }

    private static int melange(int x, int y, int z) {
        long l = (x * 3129871L) ^ z * 116129781L ^ y;
        l = l * l * 42317861L + l * 11L;
        return (int) (l >> 16) & 0x7FFFFFFF;
    }

    private static int variante(Modeles.Etat e, int x, int y, int z) {
        if (e.poids.length == 1) return 0;
        float s = 0;
        for (float p : e.poids) s += p;
        float k = (melange(x, y, z) % 9973) / 9973f * s;
        for (int i = 0; i < e.poids.length; i++) { k -= e.poids[i]; if (k < 0) return i; }
        return e.poids.length - 1;
    }

    private void toucherCube(Rayon r, int num, int x, int y, int z, double t, int axe) {
        Modeles.Etat e = etats[num];
        int cote = axe == 0 ? (r.dx > 0 ? 4 : 5) : axe == 1 ? (r.dy > 0 ? 0 : 1) : (r.dz > 0 ? 2 : 3);
        float fx = (float) (r.ox + r.dx * t - x), fy = (float) (r.oy + r.dy * t - y), fz = (float) (r.oz + r.dz * t - z);
        r.t = t; r.bx = x; r.by = y; r.bz = z; r.etat = num;
        r.nx = cote == 4 ? -1 : cote == 5 ? 1 : 0; r.ny = cote == 0 ? -1 : cote == 1 ? 1 : 0; r.nz = cote == 2 ? -1 : cote == 3 ? 1 : 0;
        r.eau = false; r.mince = false; r.plaine = false;
        float cos = (float) Math.abs(axe == 0 ? r.dx : axe == 1 ? r.dy : r.dz);
        float large = (float) (r.cone0 + r.cone * t) / Math.max(0.12f, cos);
        Modeles.Face[] calques = e.cotes[variante(e, x, y, z)][cote];
        for (int k = 0; k < calques.length; k++) {
            Modeles.Face f = calques[k];
            float s = f.sx * fx + f.sy * fy + f.sz * fz + f.s0, q = f.tx * fx + f.ty * fy + f.tz * fz + f.t0;
            if (s < -1e-3f || s > 1.001f || q < -1e-3f || q > 1.001f) continue;
            if (couleur(r, e, f, s, q, large, k < calques.length - 1)) return;
        }
    }

    /** Lit la texture ; renvoie faux si le pixel est transparent. */
    private boolean couleur(Rayon r, Modeles.Etat e, Modeles.Face f, float s, float q, float large, boolean trous) {
        Texture tx = f.tex;
        float u = f.u0 + s * f.us + q * f.ut, v = f.v0 + s * f.vs + q * f.vt;
        float px = large * tx.cote * 0.75f;
        int n = 0;
        if (px > 1) {
            float l = 1.4427f * (float) Math.log(px);
            n = (int) l;
            if (r.hasard() < l - n) n++;
            if (n >= tx.rvb.length) n = tx.rvb.length - 1;
        }
        int c = tx.cote >> n;
        int a = (int) (u * c), b = (int) (v * c);
        if (u < 0) a = 0;
        if (v < 0) b = 0;
        if (a >= c) a = c - 1;
        if (b >= c) b = c - 1;
        int i = b * c + a;
        float al = tx.alpha[n][i];
        if (trous && al < 0.999f && r.hasard() >= al) return false;
        r.r = tx.rvb[n][i * 3]; r.v = tx.rvb[n][i * 3 + 1]; r.b = tx.rvb[n][i * 3 + 2];
        r.emission = Math.max(e.lumiere, f.emission) / 15f * e.eclat;
        if (f.teinte >= 0 && e.teinte != 0) {
            if (e.teinte == 4) { r.r *= e.couleurFixe[0]; r.v *= e.couleurFixe[1]; r.b *= e.couleurFixe[2]; }
            else {
                int k = (e.teinte - 1) * 3;
                r.r *= teinte(k, r.bx, r.bz); r.v *= teinte(k + 1, r.bx, r.bz); r.b *= teinte(k + 2, r.bx, r.bz);
            }
        }
        return true;
    }

    private boolean toucherFaces(Rayon r, int num, int x, int y, int z, double tmax, boolean ombre) {
        Modeles.Etat e = etats[num];
        double lx = r.ox - x, ly = r.oy - y, lz = r.oz - z;
        if (e.decale) {
            int h = melange(x, 0, z);
            lx -= ((h & 15) / 15f - 0.5f) * 0.3f; lz -= ((h >> 8 & 15) / 15f - 0.5f) * 0.3f;
        }
        Modeles.Face[] faces = e.variantes[variante(e, x, y, z)];
        double meilleur = tmax;
        boolean trouve = false;
        for (Modeles.Face f : faces) {
            double den = f.nx * r.dx + f.ny * r.dy + f.nz * r.dz;
            if (den > -1e-7 && den < 1e-7) continue;
            double t = (f.d - (f.nx * lx + f.ny * ly + f.nz * lz)) / den;
            if (t < 1e-4 || t > meilleur + 1e-5) continue;
            float hx = (float) (lx + r.dx * t), hy = (float) (ly + r.dy * t), hz = (float) (lz + r.dz * t);
            float s = f.sx * hx + f.sy * hy + f.sz * hz + f.s0;
            if (s < -1e-4f || s > 1.0001f) continue;
            float q = f.tx * hx + f.ty * hy + f.tz * hz + f.t0;
            if (q < -1e-4f || q > 1.0001f) continue;
            if (f.cote >= 0 && f.tex.translucide) { // vitres accolées : pas de face entre deux
                int c = f.cote;
                int v = monde.etat(x + (c == 4 ? -1 : c == 5 ? 1 : 0), y + (c == 0 ? -1 : c == 1 ? 1 : 0), z + (c == 2 ? -1 : c == 3 ? 1 : 0));
                if (v == num) continue;
            }
            r.bx = x; r.by = y; r.bz = z;
            if (f.tex.opaque && ombre) return true;
            float cos = (float) Math.abs(den);
            float large = (float) (r.cone0 + r.cone * t) / Math.max(0.12f, cos);
            if (!couleur(r, e, f, s, q, large, true)) continue;
            if (ombre) return true;
            meilleur = t; trouve = true;
            r.t = t; r.etat = num;
            float sg = den > 0 ? -1 : 1;
            r.nx = f.nx * sg; r.ny = f.ny * sg; r.nz = f.nz * sg;
            r.eau = false; r.plaine = false; r.mince = e.feuillage;
        }
        return trouve;
    }

    private boolean toucherEau(Rayon r, int num, int x, int y, int z, double tmax) {
        if (genre[monde.etat(x, y + 1, z)] == Modeles.EAU || r.dy >= 0) return false;
        double h = y + etats[num].hauteurEau;
        double t = (h - r.oy) / r.dy;
        if (t < 1e-4 || t > tmax) return false;
        double hx = r.ox + r.dx * t, hz = r.oz + r.dz * t;
        if (hx < x || hx > x + 1 || hz < z || hz > z + 1) return false;
        r.t = t; r.bx = x; r.by = y; r.bz = z; r.etat = num; r.nx = 0; r.ny = 1; r.nz = 0;
        r.eau = true; r.mince = false; r.plaine = false; r.emission = 0;
        r.r = teinte(6, x, z); r.v = teinte(7, x, z); r.b = teinte(8, x, z);
        return true;
    }
}
