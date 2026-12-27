package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.minecraft.world.phys.Vec3;

/** Une charge entre les deux mains, qui cherche à fuir d'un côté puis de l'autre. */
final class Raiton extends Nature {

    /** Le dernier côté rattrapé, et quand : l'arc revient d'un coup. */
    private int rappel = -1;
    private long rappelLe, traverseLe;
    private int prisAvant = -1;
    private Epreuves.Coup dernier;

    Raiton(Eleve e) { super(e); }

    @Override public Vec3 coeur() { return epreuve() || perdu() ? e.paume(true).lerp(e.paume(false), 0.5).add(0, 0.06, 0) : e.paume(true).add(0, 0.17, 0); }

    @Override
    public int clarte(long now) {
        if (now - traverseLe < 400) return now / 200 % 2 == 0 ? 14 : 8;
        return forme > 0.1f ? 6 + Math.round(2 * forme + 2 * fixe((int) (now / 210)) + 4 * Math.max(0, elan)) : 0;
    }

    @Override
    void remuer(long now, long t, float dt) {
        var h = java.util.concurrent.ThreadLocalRandom.current();
        if (acquis()) {
            vers(epreuve() ? 1.1f : 0.55f, 0, dt, 5);
        } else if (perdu()) {
            vers(0, 1, dt, 20);
            float age = (now - e.finLe) / 1000f;
            if (age < 4 && seme(now, 130)) Braises.fumee(e.place.add(alea(-0.2, 0.2), 1.85, alea(-0.2, 0.2)), 1, 0.08f, 1300, 0.4f);
        } else if (epreuve()) {
            var x = (Epreuves.Foudre) e.epreuve;
            vers(Eleve.doux((t - 200) / 2000f) * (0.62f + 0.38f * (float) x.stabilite()), 0.12f + 0.75f * (1 - (float) x.stabilite()), dt, 6);
            if (x.pris != prisAvant) {
                if (x.pris >= 0) rappeler(x.pris, now);
                prisAvant = x.pris;
            }
            if (x.enCours() != null) dernier = x.enCours();
        }
        if (forme > 0.1f && h.nextFloat() < dt * (10 + 40 * agite)) etincelles(e.foyer, 1, 0.12, 1.4);
    }

    private void rappeler(int cote, long now) {
        rappel = cote;
        rappelLe = now;
        elan = 0.8f;
        bruit("block.copper.hit", e.foyer, 0.5, 1.8);
    }

    private void etincelles(Vec3 p, int n, double etale, double force) {
        for (int i = 0; i < n; i++) Braises.jeter(Braises.Sorte.ETINCELLE, p.add(alea(-etale, etale), alea(-etale, etale), alea(-etale, etale)), new Vec3(alea(-force, force), alea(-force * 0.4, force), alea(-force, force)),
            3.2f, 0.4f, (float) alea(0.009, 0.020), alea(0, 1) < 0.5 ? 0xFFF08A : 0xBFE0FF, 1, (int) alea(250, 700), null, sol() + 0.02);
    }

    private Vec3 cote(int c, double loin) {
        double[] d = direction(c);
        return e.foyer.add(e.droite().scale(-d[0] * loin)).add(0, d[1] * loin, 0);
    }

    /** Un éclair brisé, différent à chaque graine ; {@code fourche} : il jette une branche. */
    private void eclair(Feu f, Vec3 de, Vec3 a, double ampleur, int graine, float large, float jaune, float alpha, boolean fourche) {
        Vec3 d = a.subtract(de), u = Math.abs(d.y) > Math.abs(d.x) + Math.abs(d.z) ? e.droite() : new Vec3(0, 1, 0), w = d.normalize().cross(u);
        var lueur = new java.util.ArrayList<Feu.Point>();
        var coeur = new java.util.ArrayList<Feu.Point>();
        int n = Math.clamp((int) (d.length() / 0.075), 3, 14);
        float r = 0.60f + 0.40f * jaune, g = 0.82f + 0.08f * jaune, b = 1 - 0.62f * jaune;
        for (int i = 0; i <= n; i++) {
            double k = i / (double) n, bosse = Math.sin(Math.PI * k) * 0.7 + 0.3;
            Vec3 p = i == 0 ? de : i == n ? a : de.add(d.scale(k)).add(u.scale((fixe(graine * 31 + i * 7) - 0.5) * 2 * ampleur * bosse)).add(w.scale((fixe(graine * 17 + i * 13 + 3) - 0.5) * 2 * ampleur * bosse));
            float fin = 1 - 0.45f * (float) k;
            lueur.add(new Feu.Point(p, large * 5 * fin, r, g, b, 0.55f * alpha, 0));
            coeur.add(new Feu.Point(p, large * fin, r, g, b, alpha, 0));
            if (fourche && i == n / 2) eclair(f, p, p.add(d.scale(0.25)).add(u.scale((fixe(graine + 5) - 0.5) * d.length() * 0.8)), ampleur * 0.7, graine + 77, large * 0.6f, jaune, alpha * 0.8f, false);
        }
        f.ligne(false, lueur, 0, 0.05f, 0);
        f.ligne(false, coeur, 0.9f, 1, 0.85f);
    }

    @Override
    void dessiner(Feu f, long now, long t) {
        int g = (int) (now / 52 % 100_000);
        long depuis = now - traverseLe;
        if (depuis < 420 || perdu() && now - e.finLe < 3200 && fixe(g / 3) < 0.35f) {
            // Elle lui court sur le corps.
            for (int i = 0; i < (depuis < 420 ? 7 : 2); i++) {
                double a = fixe(g * 7 + i) * Math.PI * 2, b = a + 0.7 + fixe(g + i * 3);
                Vec3 p = e.place.add(Math.cos(a) * 0.33, 0.2 + 1.6 * fixe(g * 3 + i), Math.sin(a) * 0.33), q = e.place.add(Math.cos(b) * 0.36, 0.2 + 1.6 * fixe(g * 5 + i), Math.sin(b) * 0.36);
                eclair(f, p, q, 0.09, g + i * 11, 0.010f, fixe(i + g), 1, false);
            }
        }
        if (forme < 0.05f) return;
        Vec3 c = e.foyer;
        float bat = 0.8f + 0.35f * fixe(g), fort = forme * bat;
        f.halo(c, 0.75f * forme + 0.3f * Math.max(0, elan), 0.45f, 0.66f, 1, 0.34f * bat + 0.3f * Math.max(0, elan));
        f.halo(c, 0.26f * forme + 0.1f * Math.max(0, elan), 1, 0.95f, 0.70f, 0.50f * bat);
        f.sol(e.place.add(0, 0.03, 0), 1.6f, 0.50f, 0.70f, 1, 0.24f * fort);
        for (int i = 0; i < 3; i++) f.etincelle(c.add((fixe(g + i) - 0.5) * 0.06, (fixe(g * 3 + i) - 0.5) * 0.06, (fixe(g * 5 + i) - 0.5) * 0.06), 0.05f * forme, 0.75f, 0.90f, 1, 0.95f);
        // Elle se noue au centre, et tient aux deux paumes.
        int brins = acquis() && !epreuve() ? 5 : 7;
        for (int i = 0; i < brins; i++) {
            double a = fixe(g * 11 + i * 3) * Math.PI * 2, b = (fixe(g * 13 + i) - 0.5) * Math.PI, l = (0.11 + 0.13 * fixe(g + i * 17)) * (0.6 + 0.6 * forme) * (1 + 0.5 * agite);
            eclair(f, c, c.add(Math.cos(a) * Math.cos(b) * l, Math.sin(b) * l, Math.sin(a) * Math.cos(b) * l), 0.03, g * 3 + i, 0.007f, i % 2, 0.95f, false);
        }
        if (!epreuve()) return;
        for (int m = 0; m < 2; m++) for (int i = 0; i < 2; i++) eclair(f, c, e.paume(m == 0), 0.045, g + m * 40 + i * 9, 0.008f, i * 0.8f, 0.9f * forme, false);
        if (now - rappelLe < 170 && rappel >= 0) {
            double k = 1 - (now - rappelLe) / 170.0;
            for (int i = 0; i < 2; i++) eclair(f, c, cote(rappel, 0.15 + 0.7 * k), 0.05, g + i, 0.018f, 0, 1, false);
        }
        var x = (Epreuves.Foudre) e.epreuve;
        var o = x.enCours();
        if (e.finLe > 0 || o == null) return;
        partir(f, o.montre(t), o, t, x.pris, g);
        if (o.autre() >= 0) partir(f, o.autre(), o, t, x.pris, g + 500);
    }

    private double part(Epreuves.Coup o, long t) {
        long de = t < o.bascule() ? o.debut() : o.bascule();
        return Math.clamp((t - de) / (double) (o.fin() - de), 0, 1);
    }

    /** Une décharge qui s'allonge vers son côté, de plus en plus vive. */
    private void partir(Feu f, int c, Epreuves.Coup o, long t, int pris, int g) {
        if (c == pris) return;
        double u = part(o, t), l = 0.20 + (c == Epreuves.BAS ? 0.62 : 0.78) * Math.pow(u, 0.75);
        Vec3 bout = cote(c, l);
        float vif = 0.55f + 0.45f * (float) u;
        for (int i = 0; i < 3; i++) eclair(f, e.foyer, bout, 0.045 + 0.05 * u, g + i * 29, 0.013f + 0.008f * (float) u, i == 0 ? 0 : 1, vif, i == 1);
        f.halo(bout, 0.12f + 0.10f * (float) u, 1, 0.92f, 0.45f, 0.55f * vif);
        f.etincelle(bout, 0.045f, 1, 0.95f, 0.6f, 1);
        if (fixe(g) < 0.35f) etincelles(bout, 1, 0.03, 1.8);
    }

    @Override
    public Vec3 marque(int quelle) {
        if (!epreuve() || e.finLe > 0) return null;
        var o = ((Epreuves.Foudre) e.epreuve).enCours();
        int c = o == null ? -1 : quelle == 0 ? o.cote() : o.autre();
        return c < 0 || o.feinte() >= 0 ? null : cote(c, c == Epreuves.BAS ? 0.92 : 1.08);
    }

    @Override
    public void naitre() {
        bruit("block.beacon.power_select", e.place.add(0, 1.2, 0), 0.4, 1.9);
        etincelles(e.foyer, 24, 0.1, 2);
    }

    @Override
    public void juger(Regles.Note n, Vec3 la) {
        long now = System.currentTimeMillis();
        if (!n.faute()) {
            if (dernier != null) rappeler(dernier.autre() >= 0 && dernier.cote() == rappel && now - rappelLe < 1500 ? dernier.autre() : dernier.cote(), now);
            elan = n == Regles.Note.PARFAIT ? 1.2f : 0.7f;
            etincelles(la, n == Regles.Note.PARFAIT ? 22 : 10, 0.08, 2.4);
            if (n == Regles.Note.PARFAIT) bruit("block.amethyst_block.chime", la, 0.8, 1.3);
            return;
        }
        traverseLe = now;
        agite = 1;
        etincelles(la, 40, 0.15, 3.4);
        bruit("entity.lightning_bolt.impact", la, 0.25, 1.9);
    }

    @Override
    public void finir(boolean ok, long now) {
        if (ok) {
            elan = 1.6f;
            etincelles(e.foyer, 60, 0.1, 3.2);
            bruit("block.amethyst_block.resonate", e.foyer, 1, 1.2);
            bruit("block.beacon.activate", e.foyer, 0.5, 1.9);
        } else {
            traverseLe = now + 350;
            etincelles(e.foyer, 90, 0.2, 4);
            Braises.fumee(e.foyer.add(0, 0.2, 0), 16, 0.15f, 1500, 0.6f);
            bruit("entity.lightning_bolt.impact", e.foyer, 0.5, 1.4);
        }
    }
}
