package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;

/** Banc d'essai seulement (-Dreborn.affinite.banc=fichier) : écrit où il faut viser et quoi presser, pour qu'un robot joue avec une vraie souris. */
final class Banc {

    private static final String OU = System.getProperty("reborn.affinite.banc");

    private Banc() {}

    static void dire(Eleve e, long t) {
        if (OU == null) return;
        Vec3 but = null;
        int clic = 0, espace = 0, cote = -1;
        if (e.epreuve != null && e.epreuve.fin == 0 && e.phase == fr.reborn.affinite.Regles.Phase.EPREUVE) {
            if (e.epreuve instanceof Epreuves.Eau a) {
                double q = a.angle + a.elan * 0.07;
                but = e.plan(Epreuves.Eau.CX + Epreuves.Eau.RAYON * Math.cos(q), Epreuves.Eau.CY + Epreuves.Eau.RAYON * Math.sin(q));
            } else if (e.epreuve instanceof Epreuves.Vent v) {
                double[] f = v.feuille(v.suivant, t);
                but = e.plan(f[0], f[1]);
            } else if (e.epreuve instanceof Epreuves.Terre x) {
                int p = x.pierre();
                if (p >= 0) but = x.prise ? e.plan(x.place[p][0], x.place[p][1]) : e.plan(x.px, x.py);
                clic = p >= 0 && x.lancee() ? 1 : 0;
                long s = x.secousse(t);
                espace = s > -100 && s < Epreuves.Terre.SECOUSSE - 60 ? 1 : 0;
            } else if (e.epreuve instanceof Epreuves.Foudre f && f.enCours() != null) {
                var c = f.enCours();
                if (t > c.bascule() + 260) cote = f.pris < 0 || f.pris == c.autre() ? c.cote() : c.autre();
            }
        }
        double[] p = but == null ? new double[]{0, 0} : CameraAffinite.INSTANCE.projeter(but);
        var w = Minecraft.getInstance().getWindow();
        String l = e.element + " " + (but == null ? "- -" : Math.round((p[0] + 1) / 2 * w.getWidth()) + " " + Math.round((1 - p[1]) / 2 * w.getHeight())) + " " + clic + " " + espace + " " + cote + " " + (e.epreuve == null ? 0 : e.epreuve.suivant) + "\n";
        try {
            Path q = Path.of(OU + ".tmp");
            Files.writeString(q, l);
            Files.move(q, Path.of(OU), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.io.IOException ex) { /* le banc s'en passera */ }
    }
}
