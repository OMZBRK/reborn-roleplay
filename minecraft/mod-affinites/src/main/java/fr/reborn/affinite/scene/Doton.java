package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Des pierres arrachées au sol, portées une à une autour de lui. */
final class Doton extends Nature {

    /** Où l'on voit chaque pierre, et depuis quand elle tombe (0 : elle tient). */
    private Vec3[] vues;
    private long[] chute;
    private Vec3[] dOu;
    private int leveeVue = -1;
    private long grondeLe;

    Doton(Eleve e) { super(e); }

    @Override public Vec3 coeur() { return e.place.add(e.avant().scale(0.45)).add(0, 1.15, 0); }

    @Override public int clarte(long now) { return forme > 0.1f ? 6 + Math.round(2 * Math.max(0, elan)) : 0; }

    private Epreuves.Terre terre() { return (Epreuves.Terre) e.epreuve; }

    private float taille(int i) { return 0.125f + 0.035f * fixe(i * 37 + 11); }

    @Override
    void remuer(long now, long t, float dt) {
        if (!(e.epreuve instanceof Epreuves.Terre x) || !epreuve() && !acquis() && !perdu()) return;
        int n = x.place.length;
        if (vues == null || vues.length != n) {
            vues = new Vec3[n];
            chute = new long[n];
            dOu = new Vec3[n];
            for (int i = 0; i < n; i++) vues[i] = e.plan(x.sol[i][0], 0.02);
        }
        vers(perdu() ? 0 : Eleve.doux((epreuve() ? t : 5000) / 1800f), 0.1f + 0.6f * (1 - (float) x.stabilite()), dt, 5);
        float s = now % 1_000_000 / 1000f;
        long sec = epreuve() && e.finLe == 0 ? x.secousse(t) : Long.MIN_VALUE;
        boolean tremble = sec > -Epreuves.Terre.ANNONCE && sec < Epreuves.Terre.SECOUSSE;
        float fort = !tremble ? 0 : sec < 0 ? 0.18f : 1;
        for (int i = 0; i < n; i++) {
            if (chute[i] > 0) {
                // Elle tombe, rebondit une fois, et reste là.
                double c = Math.max(0, now - chute[i]) / 1000.0, y = dOu[i].y - 4.9 * c * c, bas = sol() + taille(i) * 0.5;
                if (y < bas) {
                    double touche = Math.sqrt(Math.max(0, (dOu[i].y - bas) / 4.9)), r = c - touche;
                    if (vues[i].y > bas + 0.02 && r < 0.12) {
                        Braises.terre(new Vec3(dOu[i].x, sol(), dOu[i].z), 14, 0.15, 1.2, 1.3, sol());
                        bruit("block.stone.fall", vues[i], 0.8, 0.7);
                    }
                    y = bas + Math.max(0, 0.9 * r - 4.9 * r * r);
                }
                vues[i] = new Vec3(dOu[i].x, y, dOu[i].z);
                continue;
            }
            Vec3 but;
            double vite = 9;
            if (acquis() && x.posee[i]) {
                double o = s * 0.7 + i * Math.PI * 2 / n;
                but = e.place.add(Math.cos(o) * 1.02, 1.12 + 0.10 * Math.sin(s * 1.6 + i * 2), Math.sin(o) * 1.02);
                vite = 4;
            } else if (x.posee[i]) {
                but = e.plan(x.place[i][0], x.place[i][1] + 0.025 * Math.sin(s * 1.7 + i * 1.9));
                if (fort > 0) {
                    float tient = x.tenu ? 0.25f : 1;
                    but = but.add((fixe((int) (now / 34) + i) - 0.5) * 0.10 * fort * tient, (fixe((int) (now / 34) * 3 + i) - 0.5) * 0.08 * fort * tient - 0.10 * (1 - x.fautes * 0.1) * (x.tenu ? 0 : fort), 0);
                    vite = 26;
                }
            } else if (i == x.pierre() && x.lancee()) {
                but = e.plan(x.px + x.vx * (t - x.t) / 1000.0, x.py + x.vy * (t - x.t) / 1000.0);
                vite = 40;
            } else but = e.plan(x.sol[i][0], 0.02);
            vues[i] = vues[i].lerp(but, 1 - Math.exp(-vite * dt));
        }
        if (epreuve() && x.pierre() >= 0 && x.lancee() && x.pierre() != leveeVue) {
            leveeVue = x.pierre();
            Braises.terre(e.plan(x.sol[leveeVue][0], 0), 22, 0.16, 1.1, 1.8, sol());
            bruit("block.rooted_dirt.break", vues[leveeVue], 0.9, 0.7);
        }
        var h = java.util.concurrent.ThreadLocalRandom.current();
        if (fort > 0 && h.nextFloat() < dt * (12 + 50 * fort)) {
            double q = h.nextDouble(Math.PI * 2), d = h.nextDouble(0.3, 1.9);
            Braises.terre(e.place.add(Math.cos(q) * d, 0, Math.sin(q) * d), 3, 0.08, 0.5, 0.7 + 1.6 * fort, sol());
        }
        if (fort > 0 && now - grondeLe > 260) {
            grondeLe = now;
            bruit("block.stone.break", e.place, 0.3 + 0.5 * fort, 0.5);
            if (e.moi) CameraAffinite.INSTANCE.choc(0.5f + 1.7f * fort);
        }
        // Les pierres qui flottent perdent un peu de terre.
        int i = h.nextInt(n);
        if (forme > 0.2f && chute[i] == 0 && vues[i].y > sol() + 0.3 && h.nextFloat() < dt * 7)
            Braises.jeter(Braises.Sorte.GRAVIER, vues[i].add(0, -taille(i) * 0.7, 0), new Vec3(alea(-0.1, 0.1), 0, alea(-0.1, 0.1)), 3, 0, 0.014f, 0x8A6A44, 1, 900, null, sol() + 0.01);
    }

    @Override
    void dessiner(Feu f, long now, long t) {
        if (vues == null || !epreuve() && !acquis() && !perdu()) return;
        var x = terre();
        float s = now % 1_000_000 / 1000f, jour = jour();
        f.sol(e.place.add(0, 0.03, 0), 1.9f, 1, 0.66f, 0.28f, 0.16f * forme);
        int p = epreuve() && e.finLe == 0 && x.lancee() ? x.pierre() : -1;
        if (p >= 0) {
            float bat = 0.65f + 0.25f * (float) Math.sin(s * 5);
            Vec3 la = e.plan(x.place[p][0], x.place[p][1]);
            f.pierre(la, taille(p) * 1.06f, tour(p, s, false), p, 1, 0, x.prise ? 0.95f : bat, true);
            f.halo(la, 0.30f, 1, 0.70f, 0.30f, 0.28f * bat);
        }
        for (int i = 0; i < vues.length; i++) {
            boolean vit = chute[i] == 0 && (x.posee[i] || i == p);
            float monte = Eleve.doux((e.temps(now) - 300 - i * 120) / 700f);
            if (epreuve() && monte <= 0) continue;
            Vec3 c = epreuve() && !vit && chute[i] == 0 ? vues[i].add(0, -0.12 * (1 - monte), 0) : vues[i];
            float veine = vit ? i == p ? x.prise ? 0.95f : 0.65f : 0.40f + 0.15f * (float) Math.sin(s * 2 + i) + 0.5f * Math.max(0, elan) : 0;
            f.pierre(c, taille(i), tour(i, s, vit), i, Math.min(1, jour + (vit ? 0.22f : 0)), Math.clamp(veine, 0, 1), 1, false);
            if (vit) f.halo(c, 0.26f + 0.05f * veine, 1, 0.66f, 0.26f, 0.10f + 0.14f * veine);
        }
        if (p >= 0 && x.prise) {
            // Le chakra file de la main à la pierre.
            boolean droit = x.px < 0;
            Vec3 de = e.paume(droit), a = vues[p], m = de.lerp(a, 0.5).add(e.avant().scale(0.18));
            for (int i = 0; i < 9; i++) {
                double u = (i / 9.0 + s * 1.3) % 1;
                Vec3 q = de.lerp(m, u).lerp(m.lerp(a, u), u);
                f.etincelle(q, 0.013f + 0.008f * (float) Math.sin(Math.PI * u), 1, 0.74f, 0.34f, (float) Math.sin(Math.PI * u));
            }
            f.halo(de, 0.14f, 1, 0.70f, 0.30f, 0.5f);
        }
        if (epreuve() && x.secousse(t) > -Epreuves.Terre.ANNONCE && x.tenu) for (int m = 0; m < 2; m++) f.halo(e.paume(m == 0), 0.22f, 1, 0.72f, 0.32f, 0.7f);
        if (x.pierre() >= 0) viseur(f, 1, 0.78f, 0.40f, x.prise ? 0.5f : 0.9f);
    }

    private Quaternionf tour(int i, float s, boolean vit) {
        float v = vit ? s * (0.35f + 0.3f * fixe(i + 3)) : 0;
        return new Quaternionf().rotateY(fixe(i) * 6.28f + v).rotateX((fixe(i * 5) - 0.5f) * 0.7f + (vit ? 0.12f * (float) Math.sin(s + i) : 0));
    }

    private void tomber(int i, long now) {
        if (vues == null || chute[i] > 0) return;
        chute[i] = now;
        dOu[i] = vues[i];
    }

    @Override
    public void naitre() {
        vues = null;
        leveeVue = -1;
        Braises.terre(e.place, 40, 1.4, 0.8, 1.4, sol());
        bruit("block.rooted_dirt.break", e.place, 1, 0.5);
        bruit("block.stone.break", e.place, 0.7, 0.5);
    }

    @Override
    public void juger(Regles.Note n, Vec3 la) {
        int etape = e.epreuve.jugements.size() == 0 ? 0 : e.vus() - 1, p = terre().ordre[etape];
        Vec3 l = p >= 0 && vues != null ? vues[p] : e.place;
        switch (n) {
            case PARFAIT, JUSTE -> {
                elan = n == Regles.Note.PARFAIT ? 1 : 0.6f;
                for (int i = 0; i < 12; i++) Braises.jeter(Braises.Sorte.ETINCELLE, l, new Vec3(alea(-1, 1), alea(-0.6, 1), alea(-1, 1)), 0.4f, 0.4f, 0.018f, 0xFFC060, 1, 600, null);
                bruit("block.deepslate.place", l, 0.9, 0.8);
                if (n == Regles.Note.PARFAIT) bruit("block.amethyst_block.chime", l, 0.8, 0.8);
            }
            case ABRITEE -> {
                elan = 1;
                bruit("block.amethyst_block.chime", l, 0.8, 0.7);
            }
            default -> {
                if (p >= 0) tomber(p, System.currentTimeMillis());
                else {
                    Braises.terre(e.place, 30, 1.2, 1.4, 2, sol());
                    bruit("entity.generic.explode", e.place, 0.15, 0.6);
                }
            }
        }
    }

    @Override
    public void finir(boolean ok, long now) {
        if (ok) {
            elan = 1.4f;
            Braises.terre(e.place, 26, 0.9, 1.6, 1.2, sol());
            bruit("block.amethyst_block.resonate", e.foyer, 1, 0.8);
            return;
        }
        if (vues != null) for (int i = 0; i < vues.length; i++) tomber(i, now + i * 45L);
        Braises.terre(e.place, 90, 1.5, 1.4, 1.6, sol());
        bruit("entity.generic.explode", e.place, 0.25, 0.7);
    }
}
