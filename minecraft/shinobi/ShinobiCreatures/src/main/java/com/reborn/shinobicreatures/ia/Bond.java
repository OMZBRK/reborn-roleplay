package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.reseau.Action;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Bond du loup : il s'accroupit un court instant, saute sur sa cible, et mord une seule fois s'il l'atteint. */
final class Bond implements Special {

    private static final int ACCROUPI = 5;
    /** Élan par bloc de distance : le saut retombe à peu près sur la cible. */
    private static final double ELAN = 0.13;
    private static final double HAUTEUR = 0.48;
    private static final double PORTEE = 1.8;

    private final Creature c;
    private final Mob m;
    private final Player cible;
    private final Milieu milieu;
    private int age;
    private boolean mordu;
    private boolean aTouche;

    Bond(Creature c, Player cible, Milieu milieu, int maintenant) {
        this.c = c;
        this.m = c.corps();
        this.cible = cible;
        this.milieu = milieu;
        c.agir(Action.BONDIT, maintenant);
    }

    @Override
    public Suite tick(int maintenant) {
        if (!milieu.cibles().permise(m, cible, maintenant)) return Suite.CIBLE_PERDUE;
        int a = age++;
        if (a < ACCROUPI) {
            Gestes.faceA(m, cible);
        } else if (a == ACCROUPI) {
            sauter();
        } else if (!mordu && m.getLocation().distanceSquared(cible.getLocation()) < PORTEE * PORTEE
                && m.hasLineOfSight(cible)) {
            mordu = true;
            if (milieu.cibles().permiseMaintenant(m, cible)) {
                c.crier(c.espece().sons().attaque());
                aTouche = milieu.coups().frapper(m, cible, c.espece().special().degats());
            }
        }
        return age >= c.espece().durees().bond() ? Suite.FINI : Suite.ENCORE;
    }

    @Override
    public boolean aTouche() { return aTouche; }

    private void sauter() {
        Location ici = m.getLocation(), la = cible.getLocation();
        Vector v = new Vector(la.getX() - ici.getX(), 0, la.getZ() - ici.getZ());
        double max = c.espece().special().porteeMax();   // la cible a pu s'éloigner pendant l'accroupi
        double d = v.length();
        if (d > max) v.multiply(max / d);
        m.setVelocity(v.multiply(ELAN).setY(HAUTEUR));
        Gestes.tourner(m, v);
    }
}
