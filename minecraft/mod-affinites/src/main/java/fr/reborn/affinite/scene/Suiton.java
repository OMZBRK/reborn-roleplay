package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.minecraft.world.phys.Vec3;

/** Une sphère d'eau entre les mains, et la crête blanche qui court autour. */
final class Suiton extends Nature {

    private static final double R = Epreuves.Eau.RAYON;

    Suiton(Eleve e) { super(e); }

    @Override
    public Vec3 coeur() {
        return epreuve() || perdu() ? e.plan(Epreuves.Eau.CX, Epreuves.Eau.CY) : e.paume(true).add(0, 0.30, 0);
    }

    @Override public int clarte(long now) { return forme > 0.1f ? 5 + Math.round(3 * forme + 3 * Math.max(0, elan)) : 0; }

    @Override
    void remuer(long now, long t, float dt) {
        if (acquis()) {
            vers(epreuve() ? 1 : 0.56f, 0.02f, dt, 4);
            if (seme(now, 260)) Braises.jeter(Braises.Sorte.GOUTTE, e.foyer.add(alea(-0.1, 0.1), -0.15, alea(-0.1, 0.1)), Vec3.ZERO, 3, 0, 0.014f, 0x9FE4FF, 0.9f, 900, null, sol() + 0.01);
            return;
        }
        if (perdu()) {
            vers(0, 1, dt, 30);
            // Trempé, il goutte.
            if (now - e.finLe > 300 && seme(now, 70)) Braises.jeter(Braises.Sorte.GOUTTE, e.place.add(alea(-0.28, 0.28), alea(0.7, 1.85), alea(-0.28, 0.28)), Vec3.ZERO, 5, 0, 0.018f, 0x6CC8F0, 0.9f, 900, null, sol() + 0.01);
            return;
        }
        if (!epreuve()) return;
        var a = (Epreuves.Eau) e.epreuve;
        float naissance = Eleve.doux((t - 250) / 2300f);
        vers(naissance, Math.clamp(0.10f + 0.30f * (1 - (float) a.stabilite()) + (a.lancee() ? 0.42f * (1 - (float) a.tenue) : 0.12f), 0, 1), dt, 6);
        var h = java.util.concurrent.ThreadLocalRandom.current();
        if (naissance < 0.98f) {
            // Les gouttes viennent de l'air et de l'herbe.
            for (int i = 0; i < 2; i++) if (h.nextFloat() < dt * 45) {
                double q = h.nextDouble(Math.PI * 2), d = h.nextDouble(0.7, 1.5);
                Braises.jeter(Braises.Sorte.GOUTTE, e.place.add(Math.cos(q) * d, h.nextDouble(0.05, 1.9), Math.sin(q) * d), new Vec3(-Math.sin(q), 0.3, Math.cos(q)).scale(0.8), 0, 0.3f, h.nextFloat(0.014f, 0.030f), h.nextBoolean() ? 0x4FC4EE : 0xA6ECFF, 0.95f, 1100, e.foyer);
            }
        } else if (h.nextFloat() < dt * (4 + 26 * agite)) {
            // L'embrun de la crête, plus fort quand elle lui échappe.
            Vec3 p = crete(a, a.angle, 1.05), v = crete(a, a.angle + Math.signum(a.elan) * 0.3, 1.25).subtract(p).scale(2.4 + 3 * agite);
            Braises.jeter(Braises.Sorte.GOUTTE, p, v, 4, 0, h.nextFloat(0.010f, 0.022f), 0xD8F6FF, 0.9f, 900, null, sol() + 0.01);
        }
    }

    private Vec3 crete(Epreuves.Eau a, double angle, double loin) {
        return e.foyer.add(e.droite().scale(-Math.cos(angle) * R * loin)).add(0, Math.sin(angle) * R * loin, 0).add(e.avant().scale(0.07));
    }

    @Override
    void dessiner(Feu f, long now, long t) {
        if (forme < 0.04f) return;
        Vec3 c = e.foyer;
        float s = now % 1_000_000 / 1000f, r = (float) R * forme * (1 + 0.02f * (float) Math.sin(s * 2.3) + 0.10f * elan);
        f.halo(c, r * 2.6f, 0.22f, 0.62f, 1, 0.26f + 0.2f * Math.max(0, elan));
        f.sol(e.place.add(e.avant().scale(0.5)).add(0, 0.03, 0), 1.3f, 0.20f, 0.58f, 1, 0.20f * forme);
        boolean joue = epreuve() && e.finLe == 0;
        var a = (Epreuves.Eau) e.epreuve;
        double angle = a.angle + a.elan * Math.max(0, t - a.t) / 1000.0;
        float vif = joue ? forme : 0;
        f.eau(c, r, angle, agite, vif, 1);
        // Deux courants d'eau tournent autour, chacun dans son plan.
        for (int k = 0; k < 2; k++) {
            double tour = s * (k == 0 ? 2.3 : -1.7) + k * 2, pente = k == 0 ? 0.42 : -0.55, loin = r * (1.42 + 0.22 * k + 0.35 * agite);
            var corps = new java.util.ArrayList<Feu.Point>();
            var reflet = new java.util.ArrayList<Feu.Point>();
            for (int i = 0, n = 26; i <= n; i++) {
                double o = tour - (k == 0 ? 1 : -1) * i * 0.135, x = Math.cos(o) * loin, z = Math.sin(o) * loin;
                Vec3 p = c.add(e.droite().scale(x)).add(e.avant().scale(z)).add(0, x * pente + 0.018 * Math.sin(o * 5 + s * 4), 0);
                float q = 1 - i / (float) n, l = (0.022f * (float) Math.sqrt(q) * (1 + 0.25f * (float) Math.sin(o * 6 - s * 7)) + 0.001f) * forme * Math.min(1, 0.45f + i * 0.2f);
                corps.add(new Feu.Point(p, l, 0.12f + 0.18f * q, 0.45f + 0.28f * q, 0.86f + 0.10f * q, 1, 0));
                if (i > 0 && i < 18) reflet.add(new Feu.Point(p.add(0, l * 0.45, 0).add(e.avant().scale(0.01)), l * 0.28f, 0.75f, 0.95f, 1, 0.9f, 0));
            }
            f.ligne(false, corps, 0.92f, 1, 0.12f);
            f.ligne(false, reflet, 1, 1, 0.5f);
        }
        if (!joue) {
            for (int i = 0; i < 8; i++) {
                double o = s * 1.2 + i * Math.PI / 4;
                f.goutte(c.add(Math.cos(o) * r * 2, Math.sin(s * 1.7 + i) * 0.05, Math.sin(o) * r * 2), 0.016f + 0.008f * fixe(i), 0.55f, 0.88f, 1, forme);
            }
            return;
        }
        // La crête : une vague d'écume qui s'effile derrière elle.
        double sens = Math.signum(a.elan);
        boolean dessus = a.dessus();
        var vague = new java.util.ArrayList<Feu.Point>();
        for (int i = 0; i < 15; i++) {
            float q = 1 - i / 15f;
            vague.add(new Feu.Point(crete(a, angle - sens * i * 0.09, 1.04), (0.003f + 0.044f * q) * vif, 0.50f + 0.42f * q, 0.84f + 0.14f * q, 1, 1, 0));
        }
        f.ligne(false, vague, 1, 1, 0.85f);
        Vec3 tete = crete(a, angle, 1.04);
        f.halo(tete, 0.16f, 0.45f, 0.85f, 1, vif * (dessus ? 0.55f : 0.25f));
        f.goutte(tete, 0.055f, 0.92f, 1, 1, vif);
        viseur(f, dessus ? 0.8f : 0.45f, 0.9f, 1, dessus ? 1 : 0.7f);
    }

    @Override
    public void naitre() { bruit("block.bubble_column.upwards_ambient", e.place.add(0, 1, 0), 0.9, 1.2); }

    @Override
    public void juger(Regles.Note n, Vec3 la) {
        switch (n) {
            case PARFAIT -> {
                elan = 1;
                Braises.gouttes(la, 10, 0.2, 0.9, 1.6, sol());
                bruit("entity.fishing_bobber.splash", la, 0.25, 1.7);
                bruit("block.amethyst_block.chime", la, 0.7, 1.1);
            }
            case JUSTE -> {
                elan = 0.5f;
                bruit("entity.fishing_bobber.splash", la, 0.2, 1.5);
            }
            default -> {
                agite = 1;
                Braises.gouttes(la, 34, 0.18, 2.2, 1.8, sol());
                bruit("entity.player.splash", la, 0.35, 1.3);
            }
        }
    }

    @Override
    public void finir(boolean ok, long now) {
        Vec3 c = e.foyer;
        if (ok) {
            elan = 1.4f;
            for (int i = 0; i < 40; i++) {
                double q = i * Math.PI / 20;
                Braises.jeter(Braises.Sorte.GOUTTE, c, new Vec3(Math.cos(q) * 2, alea(0.4, 1.8), Math.sin(q) * 2), 3, 0, 0.022f, 0xA6ECFF, 1, 1400, null, sol() + 0.01);
            }
            bruit("block.amethyst_block.resonate", c, 1, 1);
            bruit("block.water.ambient", c, 0.8, 1.2);
        } else {
            // Elle éclate sur lui.
            Braises.gouttes(c, 170, 0.22, 2.8, 2.6, sol());
            Braises.gouttes(e.place.add(0, 1.6, 0), 60, 0.3, 1.2, 0.8, sol());
            for (int i = 0; i < 14; i++) Braises.jeter(Braises.Sorte.FUMEE, c, new Vec3(alea(-0.9, 0.9), alea(-0.2, 0.9), alea(-0.9, 0.9)), 0.2f, 0.3f, 0.16f, 0xBFE6F5, 0.35f, 900, null);
            bruit("entity.player.splash.high_speed", c, 0.8, 1);
            bruit("item.bucket.empty", c, 0.8, 0.9);
        }
    }
}
