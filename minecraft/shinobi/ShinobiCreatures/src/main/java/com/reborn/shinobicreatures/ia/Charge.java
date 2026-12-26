package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.reseau.Action;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Charge du sanglier : il gratte le sol face à sa cible, puis fonce tout droit. La direction est choisie au départ : un
 * pas de côté suffit pour l'éviter. Un mur le sonne ; un vide ou l'eau l'arrête.
 */
final class Charge implements Special {

    private static final double VITESSE = 0.65;
    private static final double SAUT = 0.45;
    private static final int BLOQUEE_MAX = 3;

    private final Creature c;
    private final Mob m;
    private final Player cible;
    private final Milieu milieu;
    private final int preparation;
    private int age;
    private Vector direction;
    private Location avant;
    private int bloquee;
    private boolean aTouche;

    Charge(Creature c, Player cible, Milieu milieu, int maintenant) {
        this.c = c;
        this.m = c.corps();
        this.cible = cible;
        this.milieu = milieu;
        this.preparation = c.espece().durees().preparation();
        c.agir(Action.PREPARE, maintenant);
    }

    @Override
    public Suite tick(int maintenant) {
        // Relu à chaque tick, course comprise : déconnexion, changement de monde, KO, duel… la charge s'arrête net.
        if (!milieu.cibles().permise(m, cible, maintenant)) return Suite.CIBLE_PERDUE;
        return age++ < preparation ? preparer() : courir(maintenant);
    }

    @Override
    public boolean aTouche() { return aTouche; }

    private Suite preparer() {
        Gestes.faceA(m, cible);
        if (age % 4 == 1) gratter();
        return Suite.ENCORE;
    }

    /** La terre vole sous ses pattes : l'avertissement que le joueur doit pouvoir lire. */
    private void gratter() {
        Location l = m.getLocation();
        Block sol = l.clone().subtract(0, 0.5, 0).getBlock();
        if (sol.isPassable()) return;
        l.getWorld().spawnParticle(Particle.BLOCK, l, 6, 0.3, 0.05, 0.3, sol.getBlockData());
        l.getWorld().playSound(l, sol.getBlockData().getSoundGroup().getStepSound(), SoundCategory.NEUTRAL, 0.8f, 0.8f);
    }

    private Suite courir(int maintenant) {
        int course = age - 1 - preparation;
        Location ici = m.getLocation();
        if (course == 0) {
            direction = Gestes.vers(ici, cible.getLocation());
            c.agir(Action.CHARGE, maintenant);
        }
        if (course >= c.espece().durees().charge()) return Suite.FINI;
        if (touche(ici)) {
            frapper();
            return Suite.FINI;
        }
        Terrain devant = Terrain.devant(ici, direction, c.espece().largeur() / 2 + VITESSE);
        if (devant == Terrain.VIDE) return Suite.FINI;
        // Un mur se voit devant ; un obstacle plus fin (barrière, vitre), à ce qu'elle n'avance plus.
        if (avant != null && course > 2) {
            double fait = (ici.getX() - avant.getX()) * direction.getX() + (ici.getZ() - avant.getZ()) * direction.getZ();
            bloquee = fait < VITESSE / 5 ? bloquee + 1 : 0;
        }
        avant = ici;
        if (devant == Terrain.MUR || bloquee >= BLOQUEE_MAX) return percuter(ici);
        boolean saut = devant == Terrain.MARCHE && m.isOnGround();
        m.setVelocity(new Vector(direction.getX() * VITESSE, saut ? SAUT : m.getVelocity().getY(),
                direction.getZ() * VITESSE));
        Gestes.tourner(m, direction);
        return Suite.ENCORE;
    }

    private boolean touche(Location ici) {
        double dx = cible.getX() - ici.getX(), dz = cible.getZ() - ici.getZ();
        double portee = c.espece().largeur() / 2 + 1.15;
        return dx * dx + dz * dz < portee * portee && Math.abs(cible.getY() - ici.getY()) < 2 && m.hasLineOfSight(cible);
    }

    private void frapper() {
        Espece.Special s = c.espece().special();
        if (!milieu.cibles().permiseMaintenant(m, cible)) return;
        c.crier(c.espece().sons().attaque());
        // Paré ou esquivé : pas de projection non plus.
        aTouche = milieu.coups().frapper(m, cible, s.degats());
        // Ce coup vient peut-être de le mettre à terre, ou de le tuer : on ne projette pas un corps.
        if (aTouche && milieu.cibles().permiseMaintenant(m, cible)) {
            cible.setVelocity(new Vector(direction.getX() * 1.3, 0.55, direction.getZ() * 1.3));
        }
    }

    private Suite percuter(Location ici) {
        ici.getWorld().playSound(ici, "entity.player.attack.knockback", SoundCategory.NEUTRAL, 1, 0.6f);
        return Suite.SONNEE;
    }
}
