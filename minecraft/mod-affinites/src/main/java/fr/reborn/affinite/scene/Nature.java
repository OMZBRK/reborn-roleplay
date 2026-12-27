package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/** Ce que l'élément devient pendant l'épreuve et après : l'eau, la foudre, la terre ou le vent. Le feu, le premier, est dans {@link Scene}. */
public abstract class Nature {

    protected final Eleve e;
    /** De 0 à 1 : l'élément est là. {@code agite} : il se débat. {@code elan} : le bond d'un geste réussi. */
    protected float forme, agite, elan;
    /** Le point visé, qui glisse. */
    protected Vec3 pointe;
    private long semeLe;

    protected Nature(Eleve e) { this.e = e; }

    public static Nature de(Eleve e) {
        return switch (e.element) {
            case "suiton" -> new Suiton(e);
            case "raiton" -> new Raiton(e);
            case "doton" -> new Doton(e);
            case "futon" -> new Futon(e);
            default -> null;
        };
    }

    /** Le cœur de l'élément. */
    public abstract Vec3 coeur();

    /** La lumière qu'il jette, de 0 à 15. */
    public abstract int clarte(long now);

    abstract void remuer(long now, long t, float dt);

    abstract void dessiner(Feu f, long now, long t);

    public abstract void juger(Regles.Note n, Vec3 la);

    public abstract void finir(boolean ok, long now);

    public void naitre() {}

    /** Le côté où presser, ou nul : l'interface y pose la touche aux premiers rangs. */
    public Vec3 marque(int cote) { return null; }

    public final void image(long now, long t, float dt) {
        elan *= (float) Math.exp(-5 * dt);
        if (epreuve() && e.epreuve.vise) {
            Vec3 p = e.plan(e.epreuve.x, e.epreuve.y);
            pointe = pointe == null ? p : pointe.lerp(p, 1 - Math.exp(-22 * dt));
        }
        remuer(now, t, dt);
    }

    protected final boolean epreuve() { return e.phase == Regles.Phase.EPREUVE; }

    /** L'épreuve vient d'être réussie, ou son bilan est ouvert. */
    protected final boolean acquis() { return epreuve() ? e.finLe > 0 && e.finOk : e.phase == Regles.Phase.BILAN && e.ok && e.avant == Regles.Phase.EPREUVE; }

    protected final boolean perdu() { return epreuve() ? e.finLe > 0 && !e.finOk : e.phase == Regles.Phase.BILAN && !e.ok && e.avant == Regles.Phase.EPREUVE; }

    protected final void vers(float f, float a, float dt, float vite) {
        float k = 1 - (float) Math.exp(-vite * dt);
        forme += (f - forme) * k;
        agite += (a - agite) * k;
    }

    /** Vrai toutes les {@code ms} millisecondes. */
    protected final boolean seme(long now, long ms) {
        if (now - semeLe < ms) return false;
        semeLe = now;
        return true;
    }

    /** Le jour qu'il fait ici, pour ce qui ne luit pas. */
    protected final float jour() {
        var m = Minecraft.getInstance().level;
        return m == null ? 1 : 0.34f + 0.66f * Math.min(1, m.getMaxLocalRawBrightness(BlockPos.containing(e.place.add(0, 1.2, 0))) / 13f);
    }

    protected final double sol() { return e.place.y; }

    protected static double alea(double de, double a) { return ThreadLocalRandom.current().nextDouble(de, a); }

    /** Un hasard qui ne change pas : de 0 à 1. */
    protected static float fixe(int n) {
        n = (n ^ 61) ^ n >>> 16;
        n *= 9;
        n ^= n >>> 4;
        n *= 0x27d4eb2d;
        return ((n ^ n >>> 15) & 0xFFFFFF) / (float) 0x1000000;
    }

    protected static void bruit(String id, Vec3 la, double volume, double hauteur) { Sons.ici("minecraft:" + id, la, (float) volume, (float) hauteur); }

    /** Là où il pointe la souris : une petite lueur, vue de tous. */
    protected final void viseur(Feu f, float r, float g, float b, float a) {
        if (pointe == null || !epreuve() || e.finLe > 0) return;
        f.halo(pointe, 0.11f, r, g, b, 0.55f * a);
        f.etincelle(pointe, 0.022f, r, g, b, a);
    }

    protected static double[] direction(int cote) {
        return switch (cote) {
            case Epreuves.HAUT -> new double[]{0, 1};
            case Epreuves.BAS -> new double[]{0, -1};
            case Epreuves.GAUCHE -> new double[]{-1, 0};
            default -> new double[]{1, 0};
        };
    }
}
