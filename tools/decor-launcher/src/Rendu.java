import java.util.concurrent.atomic.AtomicInteger;

/** Calcul de l'image : chaque pixel lance plusieurs rayons (soleil, ciel, rebonds, lampes, brume), puis le grain est lissé. */
final class Rendu {
    final Scene scene;
    final Ciel ciel;
    final Camera cam;
    final int l, h, essais;
    // réglages
    int rebonds = 2;
    double precision = 0.0035, exposition = 1; // seuil d'arrêt du calcul d'un pixel, à l'exposition finale
    double brumeDensite, brumeHauteur, brumeBase, brumeOmbre, brumeOmbreBleu = 1; // la brume à l'ombre est plus sombre et plus froide
    float[] brumeTeinte = {1, 1, 1};
    float puissanceLampes = 1, porteeLampes = 60, eclatEmission = 6;
    float clartePlancher = 0;   // petite lumière de remplissage, pour garder du détail dans les ombres

    // images (lumière linéaire)
    final float[] couleur, matiere, indirect, normale, profondeur, masque;

    static final class Camera {
        double x, y, z;
        double[] avant, droite, haut;
        double tanV, tanH, decalX, decalY; // demi-champs et décentrement
        double ouverture, netteA;          // profondeur de champ
        int l, h;

        Camera(double[] pos, double[] cible, double champVertical, int l, int h, double decalX, double decalY) {
            x = pos[0]; y = pos[1]; z = pos[2];
            this.l = l; this.h = h; this.decalX = decalX; this.decalY = decalY;
            double ax = cible[0] - x, ay = cible[1] - y, az = cible[2] - z, n = Math.sqrt(ax * ax + ay * ay + az * az);
            avant = new double[] {ax / n, ay / n, az / n};
            double r = Math.sqrt(avant[0] * avant[0] + avant[2] * avant[2]);
            droite = new double[] {-avant[2] / r, 0, avant[0] / r};
            haut = new double[] {droite[1] * avant[2] - droite[2] * avant[1], droite[2] * avant[0] - droite[0] * avant[2], droite[0] * avant[1] - droite[1] * avant[0]};
            tanV = Math.tan(Math.toRadians(champVertical / 2));
            tanH = tanV * l / h;
        }

        /** Position en pixels d'un point du monde, ou null s'il est derrière. */
        double[] projeter(double px, double py, double pz) {
            double a = px - x, b = py - y, c = pz - z;
            double f = a * avant[0] + b * avant[1] + c * avant[2];
            if (f <= 0.01) return null;
            double u = (a * droite[0] + b * droite[1] + c * droite[2]) / f / tanH - decalX;
            double v = (a * haut[0] + b * haut[1] + c * haut[2]) / f / tanV - decalY;
            return new double[] {(u + 1) / 2 * l, (1 - v) / 2 * h, f};
        }
    }

    Rendu(Scene s, Ciel c, Camera cam, int essais) {
        scene = s; ciel = c; this.cam = cam; l = cam.l; h = cam.h; this.essais = essais;
        int n = l * h;
        couleur = new float[n * 3]; matiere = new float[n * 3]; indirect = new float[n * 3]; normale = new float[n * 3];
        profondeur = new float[n]; masque = new float[n];
    }

    void calculer(int fils) throws InterruptedException {
        AtomicInteger ligne = new AtomicInteger();
        long debut = System.nanoTime();
        Thread[] th = new Thread[fils];
        for (int k = 0; k < fils; k++) {
            th[k] = new Thread(() -> {
                Travail w = new Travail();
                while (true) {
                    int y = ligne.getAndIncrement();
                    if (y >= h) return;
                    for (int x = 0; x < l; x++) w.pixel(x, y);
                    if (y % Math.max(1, h / 10) == 0 && y > 0)
                        System.out.printf("  %d %% (%.0f s)%n", y * 100 / h, (System.nanoTime() - debut) / 1e9);
                }
            });
            th[k].setPriority(4);
            th[k].start();
        }
        for (Thread t : th) t.join();
        System.out.printf("  rayons : %.1f s (processeur : %.0f s)%n", (System.nanoTime() - debut) / 1e9, ProcessHandle.current().info().totalCpuDuration().map(d -> d.toMillis() / 1e3).orElse(0.0));
    }

    private static int brasser(int x) {
        x ^= x >>> 16; x *= 0x7feb352d; x ^= x >>> 15; x *= 0x846ca68b; x ^= x >>> 16;
        return x;
    }

    private final class Travail {
        final Scene.Rayon r = new Scene.Rayon(), o = new Scene.Rayon();
        final float[] f = new float[3], f2 = new float[4], irr = new float[3], ind = new float[3];
        int graineX, graineY, graineP;
        final int masqueN = Integer.highestOneBit(Math.max(1, essais)) == essais ? essais - 1 : 0;
        double tu, tv; // dernier couple tiré

        /** Suite bien répartie de couples dans [0,1)² : R2 décalée par pixel, dans un ordre propre à chaque usage. */
        void couple(int i, int usage) {
            int g = brasser(graineP + usage * 0x9E3779B9);
            int k = masqueN > 0 ? (i ^ (g & masqueN)) : i;
            tu = k * 0.7548776662466927 + (g >>> 8) * 0x1p-24;
            tv = k * 0.5698402909980532 + (brasser(g) >>> 8) * 0x1p-24;
            tu -= Math.floor(tu); tv -= Math.floor(tv);
        }

        void pixel(int px, int py) {
            graineP = brasser(px * 73856093 ^ brasser(py * 19349663 + 17));
            r.graine = ((long) graineP << 32 | (px * 31L + py + 1)) | 1;
            o.graine = r.graine * 0x5DEECE66DL + 11 | 1;
            int id = py * l + px;
            double c0 = 0, c1 = 0, c2 = 0, a0 = 0, a1 = 0, a2 = 0, i0 = 0, i1 = 0, i2 = 0, n0 = 0, n1 = 0, n2 = 0, prof = 0, cielPart = 0;
            int faits = 0;
            double sl = 0, sl2 = 0;
            for (int e = 0; e < essais; e++) {
                if (e >= 16 && (e & 15) == 0) {
                    // on s'arrête plus tôt là où l'image est déjà nette (ciel, aplats)
                    double moy = sl / e, ecart = Math.sqrt(Math.max(0, sl2 / e - moy * moy) / e);
                    if (ecart < precision) break;
                }
                faits++;
                double avant = c0 + c1 + c2;
                couple(e, 0);
                // filtre en tente : bords doux sans flou
                double jx = tu < 0.5 ? Math.sqrt(2 * tu) - 1 : 1 - Math.sqrt(2 - 2 * tu), jy = tv < 0.5 ? Math.sqrt(2 * tv) - 1 : 1 - Math.sqrt(2 - 2 * tv);
                double u = ((px + 0.5 + jx * 0.75) / l * 2 - 1 + cam.decalX) * cam.tanH, v = (1 - (py + 0.5 + jy * 0.75) / h * 2 + cam.decalY) * cam.tanV;
                double dx = cam.avant[0] + cam.droite[0] * u + cam.haut[0] * v, dy = cam.avant[1] + cam.droite[1] * u + cam.haut[1] * v, dz = cam.avant[2] + cam.droite[2] * u + cam.haut[2] * v;
                r.ox = cam.x; r.oy = cam.y; r.oz = cam.z;
                if (cam.ouverture > 0) {
                    couple(e, 1);
                    double rr = Math.sqrt(tu) * cam.ouverture, an = tv * 2 * Math.PI, lx = rr * Math.cos(an), ly = rr * Math.sin(an);
                    double k = cam.netteA;
                    double ex = cam.droite[0] * lx + cam.haut[0] * ly, ey = cam.droite[1] * lx + cam.haut[1] * ly, ez = cam.droite[2] * lx + cam.haut[2] * ly;
                    r.ox += ex; r.oy += ey; r.oz += ez;
                    dx = dx * k - ex; dy = dy * k - ey; dz = dz * k - ez;
                }
                double n = 1 / Math.sqrt(dx * dx + dy * dy + dz * dz);
                r.dx = dx * n; r.dy = dy * n; r.dz = dz * n;
                r.cone0 = 0; r.cone = (float) (2 * cam.tanV / h);
                double p0 = 1, p1 = 1, p2 = 1; // ce qui reste du rayon
                boolean premier = true;
                double dist = 0;
                for (int ev = 0; ev < 5; ev++) {
                    boolean touche = scene.tracer(r, 9000, false);
                    double t = touche ? r.t : 9000;
                    double brume = 0;
                    if (touche) {
                        brume = 1 - Math.exp(-epaisseurBrume(r.oy, r.dy, t));
                        if (brume > 0.002) {
                            ciel.fond(r.dx, Math.max(r.dy, 0.015), r.dz, f);
                            double clair = 1, bleu = 1;
                            if (brumeOmbre > 0) {
                                couple(e, 2 + ev);
                                double ts = -Math.log(1 - tu * brume) / -Math.log(1 - brume) * t;
                                o.ox = r.ox + r.dx * ts; o.oy = r.oy + r.dy * ts; o.oz = r.oz + r.dz * ts;
                                versAstre(tv, r.hasard());
                                if (scene.tracer(o, 1500, true)) { clair = 1 - brumeOmbre; bleu = brumeOmbreBleu; }
                            }
                            c0 += p0 * brume * f[0] * brumeTeinte[0] * clair / bleu; c1 += p1 * brume * f[1] * brumeTeinte[1] * clair; c2 += p2 * brume * f[2] * brumeTeinte[2] * clair * bleu;
                            p0 *= 1 - brume; p1 *= 1 - brume; p2 *= 1 - brume;
                        }
                    }
                    if (premier) { prof += touche ? Math.min(t, 9000) : 9000; if (!touche) cielPart++; }
                    if (!touche) {
                        ciel.fond(r.dx, r.dy, r.dz, f);
                        ciel.astres(r.dx, r.dy, r.dz, f);
                        ciel.nuages(r.ox, r.oy, r.oz, r.dx, r.dy, r.dz, 1e9, r.hasard(), f2);
                        c0 += p0 * (f[0] * (1 - f2[3]) + f2[0]); c1 += p1 * (f[1] * (1 - f2[3]) + f2[1]); c2 += p2 * (f[2] * (1 - f2[3]) + f2[2]);
                        break;
                    }
                    dist += t;
                    double hx = r.ox + r.dx * t, hy = r.oy + r.dy * t, hz = r.oz + r.dz * t;
                    if (r.eau) {
                        // eau : reflet ou fond, au hasard selon l'angle
                        double on = 0.03 * Math.exp(-dist / 220);
                        double wx = on * (Math.sin(hx * 1.7 + hz * 0.9) + Math.sin(hx * 0.6 - hz * 2.3 + 1.7)), wz = on * (Math.sin(hz * 1.9 - hx * 0.7) + Math.sin(hx * 2.2 + hz * 0.5 + 0.6));
                        double wl = 1 / Math.sqrt(wx * wx + 1 + wz * wz);
                        double nx = wx * wl, ny = wl, nz = wz * wl, cs = -(r.dx * nx + r.dy * ny + r.dz * nz);
                        double fr = 0.02 + 0.98 * Math.pow(1 - Math.max(0, cs), 5);
                        double pr = Math.max(0.25, Math.min(0.9, fr));
                        if (premier) { n0 += 0; n1 += 1; n2 += 0; }
                        if (r.hasard() < pr) {
                            r.dx += 2 * cs * nx; r.dy = Math.abs(r.dy + 2 * cs * ny); r.dz += 2 * cs * nz;
                            r.ox = hx; r.oy = hy + 1e-3; r.oz = hz;
                            double k = fr / pr;
                            p0 *= k; p1 *= k; p2 *= k;
                        } else {
                            r.ox = hx; r.oy = hy - 1e-3; r.oz = hz;
                            double k = (1 - fr) / (1 - pr);
                            p0 *= k * (0.35 + 0.5 * r.r); p1 *= k * (0.35 + 0.6 * r.v); p2 *= k * (0.35 + 0.6 * r.b);
                        }
                        premier = false;
                        continue;
                    }
                    if (premier) { n0 += r.nx; n1 += r.ny; n2 += r.nz; }
                    premier = false;
                    double m0 = r.r, m1 = r.v, m2 = r.b;
                    if (r.emission > 0) {
                        double k = r.emission * eclatEmission;
                        c0 += p0 * k * m0; c1 += p1 * k * m1; c2 += p2 * k * m2;
                    }
                    boolean mince = r.mince, loin = r.plaine;
                    double nx = r.nx, ny = r.ny, nz = r.nz;
                    double sx = hx + nx * 2e-3, sy = hy + ny * 2e-3, sz = hz + nz * 2e-3;
                    couple(e, 8);
                    double su = tu, sv = tv;
                    couple(e, 9);
                    direct(sx, sy, sz, nx, ny, nz, mince, su, sv, tu, irr);
                    c0 += p0 * m0 * irr[0]; c1 += p1 * m1 * irr[1]; c2 += p2 * m2 * irr[2];
                    couple(e, 10);
                    if (loin) { ciel.fond(0, 1, 0, f); for (int k = 0; k < 3; k++) ind[k] = f[k] * ciel.ambiance[k]; }
                    else indirect(sx, sy, sz, nx, ny, nz, mince, tu, tv);
                    c0 += p0 * m0 * ind[0]; c1 += p1 * m1 * ind[1]; c2 += p2 * m2 * ind[2];
                    a0 += p0 * m0; a1 += p1 * m1; a2 += p2 * m2;
                    i0 += ind[0]; i1 += ind[1]; i2 += ind[2];
                    break;
                }
                double lu = (c0 + c1 + c2 - avant) / 3 * exposition;
                lu = lu / (lu + 0.35);
                sl += lu; sl2 += lu * lu;
            }
            double k = 1.0 / faits;
            couleur[id * 3] = (float) (c0 * k); couleur[id * 3 + 1] = (float) (c1 * k); couleur[id * 3 + 2] = (float) (c2 * k);
            matiere[id * 3] = (float) (a0 * k); matiere[id * 3 + 1] = (float) (a1 * k); matiere[id * 3 + 2] = (float) (a2 * k);
            double part = Math.max(1, faits - cielPart);
            indirect[id * 3] = (float) (i0 / part); indirect[id * 3 + 1] = (float) (i1 / part); indirect[id * 3 + 2] = (float) (i2 / part);
            normale[id * 3] = (float) (n0 * k); normale[id * 3 + 1] = (float) (n1 * k); normale[id * 3 + 2] = (float) (n2 * k);
            profondeur[id] = (float) (prof * k); masque[id] = (float) (cielPart * k);
        }

        double epaisseurBrume(double y0, double dy, double t) {
            if (brumeDensite <= 0) return 0;
            double H = brumeHauteur, a = Math.exp(-Math.max(-60, y0 - brumeBase) / H), q = dy * t / H;
            double m = Math.abs(q) < 1e-4 ? 1 : (1 - Math.exp(-q)) / q;
            return Math.min(30, brumeDensite * t * a * m);
        }

        /** Oriente le rayon « o » vers l'astre, avec un petit écart (ombres douces). */
        void versAstre(double u, double v) {
            double[] a = ciel.astre;
            double ph = 2 * Math.PI * u, rr = Math.sqrt(v) * Math.tan(ciel.tailleAstre);
            double lh = Math.sqrt(a[0] * a[0] + a[2] * a[2]) + 1e-9, tx = -a[2] / lh, tz = a[0] / lh;
            double bx = -tz * a[1], by = tz * a[0] - tx * a[2], bz = tx * a[1];
            double ca = rr * Math.cos(ph), sa = rr * Math.sin(ph);
            double x = a[0] + tx * ca + bx * sa, y = a[1] + by * sa, z = a[2] + tz * ca + bz * sa, n = 1 / Math.sqrt(x * x + y * y + z * z);
            o.dx = x * n; o.dy = y * n; o.dz = z * n; o.cone0 = 0.02f; o.cone = 0.004f;
        }

        void direct(double x, double y, double z, double nx, double ny, double nz, boolean mince, double u, double v, double w, float[] s) {
            s[0] = s[1] = s[2] = 0;
            versAstre(u, v);
            double cos = nx * o.dx + ny * o.dy + nz * o.dz;
            if (mince) cos = cos > 0 ? 0.30 + 0.5 * cos : 0.30 - 0.25 * cos;
            if (cos > 0) {
                o.ox = x; o.oy = y; o.oz = z;
                if (!scene.tracer(o, 2500, true)) { cos *= ciel.passage(x, y, z); s[0] = (float) (ciel.eclat[0] * cos); s[1] = (float) (ciel.eclat[1] * cos); s[2] = (float) (ciel.eclat[2] * cos); }
            }
            Scene.Lampe[] ls = puissanceLampes > 0 ? scene.lampesProches(x, y, z) : null;
            if (ls == null) return;
            // une lampe tirée au sort selon sa force ici
            double total = 0, choisi = 0;
            Scene.Lampe li = null;
            for (Scene.Lampe q : ls) {
                double p = force(q, x, y, z, nx, ny, nz, mince);
                if (p <= 0) continue;
                total += p;
                double seuil = p / total;
                if (w < seuil) { li = q; choisi = p; w /= seuil; } else w = (w - seuil) / (1 - seuil);
            }
            if (li == null) return;
            double e = li.rayon;
            double lx = li.x + (o.hasard() - 0.5) * 2 * e - x, ly = li.y + (o.hasard() - 0.5) * 2 * e - y, lz = li.z + (o.hasard() - 0.5) * 2 * e - z;
            double d = Math.sqrt(lx * lx + ly * ly + lz * lz);
            o.ox = x; o.oy = y; o.oz = z; o.dx = lx / d; o.dy = ly / d; o.dz = lz / d; o.cone0 = 0.02f; o.cone = 0.002f;
            double avant = Math.max(0.05, d - 0.95);
            if (d > 1.2 && scene.tracer(o, avant, true)) return;
            double k = total * puissanceLampes;
            s[0] += (float) (li.r * k); s[1] += (float) (li.v * k); s[2] += (float) (li.b * k);
        }

        double force(Scene.Lampe q, double x, double y, double z, double nx, double ny, double nz, boolean mince) {
            double lx = q.x - x, ly = q.y - y, lz = q.z - z, d2 = lx * lx + ly * ly + lz * lz;
            if (d2 > porteeLampes * porteeLampes) return 0;
            double d = Math.sqrt(d2) + 1e-6, cos = (lx * nx + ly * ny + lz * nz) / d;
            if (mince) cos = 0.4 + 0.3 * Math.abs(cos);
            if (cos <= 0) return 0;
            double fen = 1 - d2 / (porteeLampes * porteeLampes);
            return cos * fen * fen / (d2 + 1.2);
        }

        void indirect(double x, double y, double z, double nx, double ny, double nz, boolean mince, double u, double v) {
            double t0 = 1, t1 = 1, t2 = 1;
            ind[0] = ind[1] = ind[2] = clartePlancher;
            for (int b = 0; b < rebonds; b++) {
                double sz = 1;
                if (mince && r.hasard() < 0.45) sz = -1;
                double rr = Math.sqrt(u), an = 2 * Math.PI * v, ca = rr * Math.cos(an), sa = rr * Math.sin(an), cz = Math.sqrt(Math.max(0, 1 - u)) * sz;
                double tx, ty, tz;
                if (Math.abs(ny) > 0.9) { tx = 1; ty = 0; tz = 0; } else { double q = 1 / Math.sqrt(nx * nx + nz * nz); tx = nz * q; ty = 0; tz = -nx * q; }
                double k = tx * nx + ty * ny + tz * nz;
                tx -= k * nx; ty -= k * ny; tz -= k * nz;
                k = 1 / Math.sqrt(tx * tx + ty * ty + tz * tz);
                tx *= k; ty *= k; tz *= k;
                double bx = ny * tz - nz * ty, by = nz * tx - nx * tz, bz = nx * ty - ny * tx;
                r.dx = tx * ca + bx * sa + nx * cz; r.dy = ty * ca + by * sa + ny * cz; r.dz = tz * ca + bz * sa + nz * cz;
                r.ox = x; r.oy = y; r.oz = z;
                if (sz < 0) { r.ox -= nx * 4e-3; r.oy -= ny * 4e-3; r.oz -= nz * 4e-3; }
                r.cone0 = 0.02f; r.cone = 0.25f;
                if (!scene.tracer(r, 700, false)) {
                    ciel.fond(r.dx, r.dy, r.dz, f);
                    ind[0] += (float) (t0 * f[0] * ciel.ambiance[0]); ind[1] += (float) (t1 * f[1] * ciel.ambiance[1]); ind[2] += (float) (t2 * f[2] * ciel.ambiance[2]);
                    return;
                }
                if (r.eau) { r.r = 0.03f; r.v = 0.06f; r.b = 0.09f; }
                t0 *= r.r; t1 *= r.v; t2 *= r.b;
                nx = r.nx; ny = r.ny; nz = r.nz;
                x = r.ox + r.dx * r.t + nx * 2e-3; y = r.oy + r.dy * r.t + ny * 2e-3; z = r.oz + r.dz * r.t + nz * 2e-3;
                mince = r.mince;
                direct(x, y, z, nx, ny, nz, mince, r.hasard(), r.hasard(), r.hasard(), irr);
                ind[0] += (float) (t0 * irr[0]); ind[1] += (float) (t1 * irr[1]); ind[2] += (float) (t2 * irr[2]);
                u = r.hasard(); v = r.hasard();
            }
        }
    }

    // ------------------------------------------------------------------ lissage du grain

    /** Lisse seulement la lumière indirecte, sans toucher aux textures, aux ombres du soleil ni aux arêtes. */
    void lisser(int fils, int passes) throws InterruptedException {
        float[] a = indirect.clone(), b = new float[a.length];
        final float[] noyau = {3 / 8f, 1 / 4f, 1 / 16f};
        for (int p = 0; p < passes; p++) {
            final int pas = 1 << p;
            final float[] src = a, dst = b;
            AtomicInteger ligne = new AtomicInteger();
            Thread[] th = new Thread[fils];
            for (int k = 0; k < fils; k++) {
                th[k] = new Thread(() -> {
                    for (int y; (y = ligne.getAndIncrement()) < h; ) for (int x = 0; x < l; x++) {
                        int i = y * l + x, i3 = i * 3;
                        if (masque[i] > 0.999f) { dst[i3] = src[i3]; dst[i3 + 1] = src[i3 + 1]; dst[i3 + 2] = src[i3 + 2]; continue; }
                        float z = profondeur[i], n0 = normale[i3], n1 = normale[i3 + 1], n2 = normale[i3 + 2];
                        float lum = src[i3] + src[i3 + 1] + src[i3 + 2];
                        float s0 = 0, s1 = 0, s2 = 0, sp = 0;
                        for (int dy = -2; dy <= 2; dy++) {
                            int yy = y + dy * pas;
                            if (yy < 0 || yy >= h) continue;
                            for (int dx = -2; dx <= 2; dx++) {
                                int xx = x + dx * pas;
                                if (xx < 0 || xx >= l) continue;
                                int j = yy * l + xx, j3 = j * 3;
                                float dn = Math.abs(normale[j3] - n0) + Math.abs(normale[j3 + 1] - n1) + Math.abs(normale[j3 + 2] - n2);
                                if (dn > 0.35f) continue;
                                float dz = Math.abs(profondeur[j] - z) / (z * 0.004f * pas + 0.05f);
                                float dl = Math.abs(src[j3] + src[j3 + 1] + src[j3 + 2] - lum) / (lum * 0.35f / pas + 0.01f);
                                float w = noyau[Math.abs(dx)] * noyau[Math.abs(dy)] * (1 - dn / 0.35f) / (1 + dz * dz) / (1 + dl * dl);
                                s0 += w * src[j3]; s1 += w * src[j3 + 1]; s2 += w * src[j3 + 2]; sp += w;
                            }
                        }
                        if (sp > 0) { dst[i3] = s0 / sp; dst[i3 + 1] = s1 / sp; dst[i3 + 2] = s2 / sp; }
                        else { dst[i3] = src[i3]; dst[i3 + 1] = src[i3 + 1]; dst[i3 + 2] = src[i3 + 2]; }
                    }
                });
                th[k].setPriority(4);
                th[k].start();
            }
            for (Thread t : th) t.join();
            float[] q = a; a = b; b = q;
        }
        for (int i = 0; i < couleur.length; i++) couleur[i] = Math.max(0, couleur[i] + matiere[i] * (a[i] - indirect[i]));
    }
}
