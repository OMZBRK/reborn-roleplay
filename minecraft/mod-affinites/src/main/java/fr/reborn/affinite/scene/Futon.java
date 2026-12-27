package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** Un ruban de vent que la souris emmène de feuille en feuille. */
final class Futon extends Nature {

    /** Le sillage : où était la tête du vent, et quelle longueur il avait filé. */
    private record Trace(long quand, Vec3 lieu, double file) {}

    private static final long SILLAGE = 1100;

    private final List<Trace> traces = new ArrayList<>();
    private Vec3 tete;
    private int emportees;
    private long dechireLe;

    Futon(Eleve e) { super(e); }

    @Override public Vec3 coeur() { return e.place.add(e.avant().scale(0.4)).add(0, 1.2, 0); }

    @Override public int clarte(long now) { return forme > 0.1f ? 6 + Math.round(2 * Math.max(0, elan)) : 0; }

    @Override
    void remuer(long now, long t, float dt) {
        var h = java.util.concurrent.ThreadLocalRandom.current();
        traces.removeIf(x -> now - x.quand > SILLAGE);
        if (acquis() || perdu()) {
            vers(acquis() ? 1 : 0, 0, dt, acquis() ? 3 : 8);
            if (acquis() && h.nextFloat() < dt * 14) {
                double q = h.nextDouble(Math.PI * 2);
                Braises.jeter(Braises.Sorte.SOUFFLE, e.place.add(Math.cos(q) * 1.1, h.nextDouble(0.1, 2), Math.sin(q) * 1.1), new Vec3(-Math.sin(q), 0.1, Math.cos(q)).scale(3), 0, 0.2f, 0.28f, 0xD6FFEA, 0.35f, 420, null);
            }
            return;
        }
        if (!epreuve()) return;
        var x = (Epreuves.Vent) e.epreuve;
        vers(Eleve.doux((t - 200) / 1700f) * (0.55f + 0.45f * (float) x.stabilite()), 0.1f + 0.6f * (1 - (float) x.stabilite()), dt, 6);
        double s = now % 1_000_000 / 1000.0;
        // Tant que la souris n'a pas parlé, le vent rôde.
        Vec3 but = x.vise ? e.plan(x.tx, x.ty) : e.plan(0.6 * Math.cos(s * 2.6), 1.3 + 0.35 * Math.sin(s * 5.2));
        tete = tete == null ? but : tete.lerp(but, 1 - Math.exp(-45 * dt));
        // Il ondule dans la profondeur : un ruban, pas un trait sur une vitre.
        Vec3 la = tete.add(e.avant().scale(0.10 * Math.sin(s * 6.3)));
        Trace d = traces.isEmpty() ? null : traces.getLast();
        double pas = d == null ? 0 : d.lieu.distanceTo(la);
        if (d == null || pas > 0.012 && now - d.quand >= 14) traces.add(new Trace(now, la, d == null ? 0 : d.file + pas));
        if (h.nextFloat() < dt * (8 + 6 * Math.min(6, x.vitesse))) {
            Vec3 v = d == null || pas < 0.005 ? e.droite() : la.subtract(d.lieu).normalize();
            Braises.jeter(Braises.Sorte.SOUFFLE, la.add(alea(-0.16, 0.16), alea(-0.16, 0.16), alea(-0.16, 0.16)), v.scale(1.5 + x.vitesse * 0.4), 0, 0.4f, h.nextFloat(0.12f, 0.30f), 0xE2FFF0, 0.42f, h.nextInt(220, 420), null);
        }
    }

    private void sillage(Feu f, long now) {
        float dechire = Math.max(0, 1 - (now - dechireLe) / 500f);
        var nappe = new ArrayList<Feu.Point>();
        for (Trace x : traces) {
            float q = Math.max(0, 1 - (now - x.quand) / (float) SILLAGE);
            nappe.add(new Feu.Point(x.lieu, (0.03f + 0.17f * (float) Math.sin(Math.PI * Math.min(1, q * 1.15))) * (0.7f + 0.3f * forme), 0.56f, 0.95f, 0.78f, 0.85f * forme * q * (1 - 0.8f * dechire), (int) (x.file * 14) % 30_000));
        }
        f.ligne(true, nappe, 0, 0, 0);
        if (e.loin) return;
        // Trois filets clairs, tressés autour.
        for (int k = 0; k < 3; k++) {
            var filet = new ArrayList<Feu.Point>();
            for (int i = 0; i < nappe.size(); i++) {
                float a = nappe.get(i).a();
                filet.add(new Feu.Point(tresse(traces.get(i), k, dechire), 0.004f + 0.014f * a, 0.80f, 1, 0.92f, a * (k == 0 ? 1.1f : 0.7f), 0));
            }
            f.ligne(false, filet, 0.35f, 0.5f, 0.85f);
        }
    }

    private Vec3 tresse(Trace x, int k, float dechire) {
        double o = x.file * 7 + k * 2.1, l = 0.055 + 0.03 * k + 0.25 * dechire * fixe((int) (x.file * 20) + k);
        return x.lieu.add(0, Math.sin(o) * l, 0).add(e.avant().scale(Math.cos(o) * l)).add(e.droite().scale(Math.sin(o * 0.7) * l * 0.5));
    }

    private static float[] couleur(int i) {
        int c = Braises.feuillage(i);
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    @Override
    void dessiner(Feu f, long now, long t) {
        if (forme < 0.04f) return;
        float s = now % 1_000_000 / 1000f, jour = Math.min(1, jour() + 0.2f);
        f.sol(e.place.add(0, 0.03, 0), 1.8f, 0.55f, 1, 0.78f, 0.13f * forme);
        if (acquis()) {
            tourner(f, s, jour);
            if (!epreuve()) return;
        }
        sillage(f, now);
        if (tete != null && epreuve()) {
            // Les feuilles déjà prises suivent la tête dans son sillage.
            for (int k = 0; k < Math.min(emportees, 14) && !acquis(); k++) {
                long veut = now - 90 - k * 65L;
                Trace p = null;
                for (int i = traces.size() - 1; i >= 0; i--) if (traces.get(i).quand <= veut) { p = traces.get(i); break; }
                if (p == null) p = traces.isEmpty() ? null : traces.getFirst();
                if (p == null) break;
                double o = s * 5 + k * 2.4;
                float[] c = couleur(k);
                f.feuille(p.lieu.add(0, Math.sin(o) * 0.11, 0).add(e.avant().scale(Math.cos(o) * 0.11)), 0.062f, new Quaternionf().rotateY((float) o).rotateX((float) Math.sin(o * 0.7)).rotateZ(k), k, c[0] * jour, c[1] * jour, c[2] * jour, 1, 0);
            }
            f.halo(tete, 0.24f, 0.62f, 1, 0.82f, 0.42f * forme);
            f.etincelle(tete, 0.026f, 0.85f, 1, 0.92f, 0.9f * forme);
        }
        if (!epreuve() || e.finLe > 0) return;
        var x = (Epreuves.Vent) e.epreuve;
        for (int k = 2; k >= 0; k--) {
            int i = x.suivant + k;
            if (i >= x.nombre()) continue;
            double[] l = x.feuille(i, t);
            // Celle qu'il faut prendre luit ; elle jaunit et tremble à mesure que le temps passe.
            float reste = k > 0 ? 1 : 1 - Math.clamp((t - x.depuis) / (float) x.limite(), 0, 1), a = (k == 0 ? 1 : k == 1 ? 0.60f : 0.28f) * Eleve.doux((t - 900 - k * 300) / 800f);
            float tremble = k == 0 ? (1 - reste) * 0.35f * (float) Math.sin(s * 34) : 0;
            Vec3 p = e.plan(l[0], l[1]).add(0, 0.02 * Math.sin(s * 2 + i), 0);
            Quaternionf q = f.face().rotateZ(0.5f * (float) Math.sin(s * 1.6 + i * 2) + i + tremble).rotateY(0.45f * (float) Math.sin(s * 1.1 + i));
            float r = 0.95f - 0.45f * reste, v = 0.52f + 0.42f * reste, b = 0.20f + 0.15f * reste;
            if (k == 0) {
                f.halo(p, 0.30f, 0.65f, 1, 0.55f, (0.42f + 0.12f * (float) Math.sin(s * 7)) * a);
                f.feuille(p, 0.135f, q, i, r, v, b, a, 0.35f);
            } else f.feuille(p, 0.10f, q, i, r * jour * 0.8f, v * jour * 0.8f, b * jour * 0.8f, a, 0);
        }
        viseur(f, 0.75f, 1, 0.88f, 0.55f);
    }

    /** Il l'a apprivoisé : le vent tourne seul autour de lui, avec les feuilles. */
    private void tourner(Feu f, float s, float jour) {
        for (int k = 0; k < 3; k++) {
            var nappe = new ArrayList<Feu.Point>();
            var filet = new ArrayList<Feu.Point>();
            double r = 0.92 - 0.12 * k;
            for (int i = 0, n = 34; i <= n; i++) {
                double o = s * (2.1 + 0.3 * k) + k * 2.1 - i * 0.115;
                Vec3 p = e.place.add(Math.cos(o) * r, 0.45 + 0.52 * k + 0.10 * Math.sin(o * 2 + k), Math.sin(o) * r);
                float q = 1 - i / (float) n, bout = Math.min(1, i * 0.22f);
                nappe.add(new Feu.Point(p, (0.02f + 0.12f * q) * bout, 0.56f, 0.95f, 0.78f, 0.8f * q * forme, 30_000 - i));
                filet.add(new Feu.Point(p, 0.004f + 0.012f * q, 0.85f, 1, 0.94f, 0.85f * q * forme, 0));
            }
            f.ligne(true, nappe, 0, 0, 0);
            f.ligne(false, filet, 0.35f, 0.5f, 0.85f);
        }
        for (int i = 0; i < 11; i++) {
            double o = s * 1.9 + i * 0.57 * (1 + 0.1 * fixe(i)), r = 0.85 + 0.25 * fixe(i + 9);
            float[] c = couleur(i);
            f.feuille(e.place.add(Math.cos(o) * r, 0.3 + 1.5 * fixe(i * 3) + 0.12 * Math.sin(s * 2 + i), Math.sin(o) * r), 0.066f, new Quaternionf().rotateY((float) -o).rotateX((float) Math.sin(s * 3 + i)).rotateZ(i), i, c[0] * jour, c[1] * jour, c[2] * jour, forme, 0);
        }
    }

    private void disperser(Vec3 p, int n) {
        for (int i = 0; i < n; i++) Braises.jeter(Braises.Sorte.FEUILLE, p.add(alea(-0.1, 0.1), alea(-0.1, 0.1), alea(-0.1, 0.1)), new Vec3(alea(-2, 2), alea(0, 1.6), alea(-2, 2)), 0.9f, 1.4f, 0.06f, Braises.feuillage(i + emportees), 1, (int) alea(2600, 4200), null, sol() + 0.01);
    }

    @Override
    public void naitre() {
        traces.clear();
        tete = null;
        emportees = 0;
        disperser(e.place.add(0, 0.3, 0), 6);
        bruit("item.elytra.flying", e.place.add(0, 1, 0), 0.10, 1.8);
        bruit("entity.breeze.idle_air", e.place.add(0, 1, 0), 0.7, 1.2);
    }

    @Override
    public void juger(Regles.Note n, Vec3 la) {
        Vec3 p = tete == null ? la : tete;
        if (!n.faute()) {
            emportees++;
            elan = n == Regles.Note.PARFAIT ? 1 : 0.5f;
            for (int i = 0; i < 6; i++) Braises.jeter(Braises.Sorte.ETINCELLE, p, new Vec3(alea(-1, 1), alea(-0.5, 1), alea(-1, 1)), 0.2f, 0.6f, 0.014f, 0xC8FFDC, 1, 500, null);
            bruit("block.azalea_leaves.break", p, 0.6, 1.4);
            if (n == Regles.Note.PARFAIT) bruit("block.amethyst_block.chime", p, 0.5, 1.2 + 0.05 * (emportees % 8));
            return;
        }
        int perdues = Math.min(emportees, 3);
        disperser(p, 1 + perdues);
        emportees -= perdues;
        if (n == Regles.Note.TOT) dechireLe = System.currentTimeMillis();
        bruit("entity.breeze.deflect", p, 0.5, 0.8);
    }

    @Override
    public void finir(boolean ok, long now) {
        if (ok) {
            elan = 1.4f;
            for (int i = 0; i < 30; i++) {
                double q = i * Math.PI / 15;
                Braises.jeter(Braises.Sorte.SOUFFLE, e.place.add(Math.cos(q) * 0.5, alea(0.1, 1.6), Math.sin(q) * 0.5), new Vec3(Math.cos(q) * 5, 0.4, Math.sin(q) * 5), 0, 0.2f, 0.4f, 0xE2FFF0, 0.6f, 500, null);
            }
            bruit("block.amethyst_block.resonate", e.foyer, 1, 1.1);
            bruit("entity.breeze.wind_burst", e.foyer, 0.5, 1.2);
            return;
        }
        dechireLe = now;
        disperser(e.foyer, 18 + emportees);
        for (int i = 0; i < 26; i++) Braises.jeter(Braises.Sorte.SOUFFLE, e.foyer, new Vec3(alea(-5, 5), alea(-1, 3), alea(-5, 5)), 0, 0.5f, 0.35f, 0xDCE6EA, 0.6f, 450, null);
        emportees = 0;
        bruit("entity.breeze.wind_burst", e.foyer, 0.7, 0.8);
    }
}
