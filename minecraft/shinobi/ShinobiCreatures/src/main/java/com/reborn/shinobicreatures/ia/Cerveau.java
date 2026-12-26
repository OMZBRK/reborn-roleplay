package com.reborn.shinobicreatures.ia;

import com.destroystokyo.paper.entity.Pathfinder;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.espece.Espece.Caractere;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.reseau.Action;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Le comportement d'une créature. Appelé à chaque tick, seulement quand un joueur est proche. Les recherches (cible,
 * chemin) ne se font que toutes les {@code ticks-reflexion}, décalées d'une créature à l'autre.
 *
 * <p>Il ne se sert jamais de {@code setAware} : c'est par là que RebornCombat étourdit, et c'est à lui de le rendre.
 */
public final class Cerveau {

    public enum Etat { CALME, AVERTIT, CHASSE, FUITE }

    /** Une cible interdite (à terre, en duel, partie…) : elle ne vise plus personne pendant ce temps. */
    public static final int TREVE = 160;
    /** Elle a lassé, ou un autre plugin a refusé : courte pause avant de regarder autour d'elle. */
    private static final int REPIT = 60;
    private static final int ELOIGNEMENT = 60;
    private static final int APPEL = 100;
    private static final double PAS_DE_FUITE = 10;
    private static final double ERRANCE = 8;
    /** Dans une zone interdite, elle cherche un chemin vers le bord à ce rythme. */
    private static final int SORTIE = 40;
    /** Aucun chemin n'atteint le joueur (perché, porte fermée) : elle n'en cherche un autre qu'après ce temps. */
    private static final int SANS_CHEMIN = 40;
    /** Au-delà, un chemin toutes les {@link #LOIN_TICKS} suffit. */
    private static final double LOIN = 12;
    private static final int LOIN_TICKS = 20;

    private static int naissances;

    private final Creature c;
    private final Mob m;
    private final Espece e;
    private final Milieu milieu;
    private final int decalage;

    private Etat etat = Etat.CALME;
    private Player cible;
    private Special special;
    private boolean etourdie;

    private int sonneeA;
    private int treveA;
    private int avertieA;
    private int dernierContact;
    private int prochainCoup;
    private int prochainSpecial;
    private int prochainAppel;
    private int prochainePromenade;
    private int prochaineSortie;
    private int prochainCri;
    private boolean attaque;
    private int debutAttaque;
    /** Où était la cible au dernier chemin cherché, et quand on a le droit d'en chercher un autre. */
    private Location visee;
    private int prochainChemin;

    /** Fuite : de quoi elle s'éloigne, et jusqu'à quand. */
    private Location danger;
    private Player poursuivant;
    private int fuiteA;

    public Cerveau(Creature c, Milieu milieu) {
        this.c = c;
        this.m = c.corps();
        this.e = c.espece();
        this.milieu = milieu;
        this.decalage = naissances++ % 40;   // chacune son tour : une meute née ensemble ne réfléchit pas ensemble
    }

    public Etat etat() { return etat; }

    public Player cible() { return cible; }

    /* ================================================================ chaque tick */

    public void tick(int t) {
        if (!m.isAware()) {   // étourdie par RebornCombat : elle ne fait plus rien
            if (!etourdie) {
                interrompre();
                c.agir(Action.ETOURDIE, t);
                etourdie = true;
            }
            return;
        }
        if (etourdie) {
            etourdie = false;
            if (etat == Etat.AVERTIT) etat = Etat.CHASSE;   // plus question de grogner
            c.agir(Action.RIEN, t);
        }
        if (t < sonneeA) return;
        if (c.action() == Action.ETOURDIE) c.agir(Action.RIEN, t);

        if (cible != null && aLAbri(cible)) {   // charge et bond compris
            renoncer(t);
            return;
        }
        if (special != null) {
            suivreSpecial(t);
            return;
        }
        if (cible != null && !milieu.cibles().permise(m, cible, t)) {
            lacher(t);
            return;
        }
        boolean reflechit = (t + decalage) % milieu.reglages().get().ticksReflexion() == 0;
        if (reflechit) crierParfois(t);
        switch (etat) {
            case CALME -> { if (reflechit) flaner(t); }
            case AVERTIT -> avertir(t);
            case CHASSE -> chasser(t, reflechit);
            case FUITE -> { if (reflechit) fuir(t); }
        }
    }

    /** Plus aucun joueur proche : elle oublie tout et ne coûte plus rien. */
    public void endormir(int t) {
        interrompre();
        oublier();
        etat = Etat.CALME;
        if (m.isAware()) c.agir(Action.RIEN, t);
    }

    /* ================================================================ calme */

    private void flaner(int t) {
        if (dansUneZone(m.getX(), m.getZ())) {
            sortir(t);
            return;
        }
        if (e.caractere() == Caractere.AGRESSIF && t >= treveA) {
            Player p = chercher(t);
            if (p != null) {
                commencer(p, t, false);
                return;
            }
        }
        if (t < prochainePromenade || m.getPathfinder().hasPath()) return;
        ThreadLocalRandom h = ThreadLocalRandom.current();
        prochainePromenade = t + 60 + h.nextInt(140);
        aller(m.getLocation().add(h.nextDouble(-ERRANCE, ERRANCE), 0, h.nextDouble(-ERRANCE, ERRANCE)), 1);
    }

    /** Zone tracée autour d'elle, ou poursuite finie du mauvais côté : elle en sort, sans regarder personne. */
    private void sortir(int t) {
        if (t < prochaineSortie || m.getPathfinder().hasPath()) return;
        prochaineSortie = t + SORTIE;
        Location ici = m.getLocation();
        double[] dehors = milieu.regles().get().sortie(ici.getWorld().getName(), ici.getX(), ici.getZ());
        double dx = dehors[0] - ici.getX(), dz = dehors[1] - ici.getZ();
        double pas = Math.min(1, PAS_DE_FUITE / Math.hypot(dx, dz));   // le chercheur de chemin ne voit pas plus loin
        aller(ici.add(dx * pas, 0, dz * pas), 1);
    }

    /** Le joueur permis le plus proche qu'elle peut voir. */
    private Player chercher(int t) {
        double portee = e.combat().detection();
        if (portee <= 0) return null;
        Player[] choix = {null};
        double[] mieux = {portee * portee};
        Location ici = m.getLocation();
        milieu.joueurs().autour(ici.getWorld().getName(), ici.getX(), ici.getZ(), portee, p -> {
            double d = distanceCarree(p);
            // La vue coûte le plus cher : en dernier.
            if (d <= mieux[0] && !aLAbri(p) && milieu.cibles().permise(m, p, t) && m.hasLineOfSight(p)) {
                mieux[0] = d;
                choix[0] = p;
            }
        });
        return choix[0];
    }

    /** Commence une chasse, avec un avertissement si l'espèce en a un et si on ne l'a pas frappée. */
    private void commencer(Player p, int t, boolean riposte) {
        if (!milieu.cibles().annoncer(m, p, riposte)) {
            treveA = Math.max(treveA, t + REPIT);
            return;
        }
        arreter();
        cible = p;
        m.setTarget(p);
        dernierContact = t;
        danger = null;
        poursuivant = null;
        if (!riposte && e.durees().avertissement() > 0) {
            etat = Etat.AVERTIT;
            avertieA = t + e.durees().avertissement();
            c.agir(Action.AVERTIT, t);
            c.crier(e.sons().avertissement());
        } else {
            attaquer(t);
        }
    }

    private void avertir(int t) {
        if (distanceCarree(cible) > carre(e.combat().detection() + 4)) {
            renoncer(t);   // il a compris, il est parti
            return;
        }
        Gestes.faceA(m, cible);
        if (t >= avertieA) attaquer(t);
    }

    private void attaquer(int t) {
        etat = Etat.CHASSE;
        dernierContact = t;
        if (libre(t)) c.agir(Action.RIEN, t);
        // Pas de charge ni de bond dès la première seconde, et pas tous en même temps dans une meute.
        prochainSpecial = Math.max(prochainSpecial, t + ThreadLocalRandom.current().nextInt(20, 81));
    }

    /* ================================================================ chasse */

    private void chasser(int t, boolean reflechit) {
        if (attaque) {
            frapper(t);
            return;
        }
        double d2 = distanceCarree(cible);
        if (d2 > carre(e.combat().abandonDistance()) || t - dernierContact > e.combat().abandonTicks()) {
            renoncer(t);
            return;
        }
        if (t >= prochainCoup && aPortee(portee()) && m.hasLineOfSight(cible)) {
            attaque = true;
            debutAttaque = t;
            prochainCoup = t + e.combat().rechargeTicks();
            arreter();
            c.relancer(Action.ATTAQUE, t);
            c.crier(e.sons().attaque());
            return;
        }
        if (!reflechit) return;
        if (peutTenterSpecial(t, d2)) {
            arreter();
            prochainSpecial = t + e.special().rechargeTicks();
            special = e.special().genre() == Espece.Genre.CHARGE ? new Charge(c, cible, milieu, t)
                    : new Bond(c, cible, milieu, t);
            suivreSpecial(t);   // son premier tick est celui-ci : la durée écrite dans le fichier est la vraie
            return;
        }
        if (aPortee(portee() - 0.3)) {   // déjà contre lui, elle attend son prochain coup
            arreter();
            m.lookAt(cible);
        } else {
            poursuivre(t, d2);
        }
    }

    /** Chercher un chemin est ce qui coûte le plus cher : seulement si la cible a bougé, et rarement si rien n'y mène. */
    private void poursuivre(int t, double d2) {
        Pathfinder chemins = m.getPathfinder();
        Location la = cible.getLocation();
        if (t < prochainChemin || visee != null && chemins.hasPath() && visee.distanceSquared(la) <= 1) return;
        if (!m.isOnGround() && !m.isInWater() && !m.isInLava()) return;   // en l'air, le jeu ne cherche pas : au tour suivant
        visee = la;
        chemins.moveTo(cible, e.combat().poursuite());
        prochainChemin = t + (!mene(chemins.getCurrentPath(), la) ? SANS_CHEMIN : d2 > carre(LOIN) ? LOIN_TICKS : 0);
    }

    /**
     * Le chemin finit assez près pour frapper. Le jeu ne dit « atteint » que pour la case exacte du joueur, qu'une créature
     * large ne peut pas occuper contre un mur, et qui est en l'air quand il saute.
     */
    private static boolean mene(Pathfinder.PathResult chemin, Location la) {
        if (chemin == null) return false;
        if (chemin.canReachFinalPoint()) return true;
        Location fin = chemin.getFinalPoint();   // le coin du bloc, pas son centre : on compare des cases
        if (fin == null) return false;
        int dx = fin.getBlockX() - la.getBlockX(), dz = fin.getBlockZ() - la.getBlockZ();
        return dx * dx + dz * dz <= 2 && Math.abs(fin.getY() - la.getY()) < 2;
    }

    private boolean peutTenterSpecial(int t, double d2) {
        Espece.Special s = e.special();
        return s.genre() != Espece.Genre.AUCUNE && t >= prochainSpecial && m.isOnGround()
                && d2 >= carre(s.porteeMin()) && d2 <= carre(s.porteeMax())
                && Math.abs(cible.getY() - m.getY()) <= 3 && m.hasLineOfSight(cible);
    }

    /** Coup en cours : il tombe à la moitié de l'animation, si la cible est toujours là. */
    private void frapper(int t) {
        int age = t - debutAttaque;
        int moitie = e.durees().attaque() / 2;
        if (age < moitie) {
            Gestes.faceA(m, cible);
        } else if (age == moitie && aPortee(portee() + 0.4) && m.hasLineOfSight(cible)) {
            if (!milieu.cibles().permiseMaintenant(m, cible)) {
                lacher(t);
                return;
            }
            milieu.coups().frapper(m, cible, e.degats());
            dernierContact = t;
        }
        if (age >= e.durees().attaque()) {
            attaque = false;
            c.agir(Action.RIEN, t);
        }
    }

    private void suivreSpecial(int t) {
        Special.Suite suite = special.tick(t);
        if (suite == Special.Suite.ENCORE) return;
        if (special.aTouche()) dernierContact = t;
        special = null;
        switch (suite) {
            case CIBLE_PERDUE -> lacher(t);
            case SONNEE -> {
                sonneeA = t + e.durees().etourdi();
                c.agir(e.durees().etourdi() > 0 ? Action.ETOURDIE : Action.RIEN, t);
            }
            default -> c.agir(Action.RIEN, t);
        }
    }

    private double portee() { return 1.65 + e.largeur() / 2; }

    private boolean aPortee(double portee) {
        double dx = cible.getX() - m.getX(), dz = cible.getZ() - m.getZ();
        return dx * dx + dz * dz <= portee * portee && Math.abs(cible.getY() - m.getY()) < 2;
    }

    /* ================================================================ fin de chasse */

    /** Trop loin, trop long, à l'abri dans une zone, ou parti pendant l'avertissement : elle retourne à sa vie. */
    private void renoncer(int t) {
        interrompre();
        oublier();
        etat = Etat.CALME;
        treveA = Math.max(treveA, t + REPIT);
        c.agir(Action.RIEN, t);
    }

    /** La cible n'a plus le droit d'être attaquée : tout s'arrête, elle s'éloigne, et laisse tout le monde tranquille. */
    private void lacher(int t) {
        Player p = cible;
        interrompre();
        oublier();
        treveA = t + TREVE;
        c.agir(Action.RIEN, t);
        if (p != null && p.isOnline() && p.getWorld().equals(m.getWorld())) {
            danger = p.getLocation();
            fuiteA = t + ELOIGNEMENT;
            etat = Etat.FUITE;   // elle part à son tour de réfléchir : toute la meute lâche au même tick
        } else {
            etat = Etat.CALME;
        }
    }

    private void oublier() {
        cible = null;
        danger = null;
        poursuivant = null;
        if (m.getTarget() != null) m.setTarget(null);
    }

    private void interrompre() {
        special = null;
        attaque = false;
        arreter();
    }

    private void arreter() {
        m.getPathfinder().stopPathfinding();
        visee = null;
        prochainChemin = 0;
    }

    /* ================================================================ coups reçus */

    /** Un joueur l'a frappée. */
    public void blessee(Player par, int t) {
        boolean abri = aLAbri(par);
        // Un joueur qui tire depuis un village ne se fait pas poursuivre, mais elle ne reste pas plantée là.
        if (e.caractere() == Caractere.PASSIF || abri && cible == null) {
            poursuivant = par;
            fuiteA = t + 200;
            boolean debut = etat != Etat.FUITE;
            etat = Etat.FUITE;
            if (debut && libre(t)) fuir(t);
            return;
        }
        if (abri) return;
        if (par.equals(cible)) dernierContact = t;
        if (t < treveA || !milieu.cibles().permise(m, par, t)) return;
        appeler(par, t);
        if (cible == null) {
            commencer(par, t, true);
        } else if (etat == Etat.AVERTIT) {
            if (par.equals(cible)) attaquer(t);   // frappée pendant qu'elle grogne : l'avertissement est fini
            else changer(par, t);
        } else if (special == null && !attaque && libre(t) && !par.equals(cible)
                && distanceCarree(cible) > 64 && distanceCarree(par) < distanceCarree(cible)) {
            changer(par, t);
        }
    }

    private void changer(Player p, int t) {
        interrompre();
        commencer(p, t, true);
    }

    /** Un semblable proche a été frappé. */
    private void aider(Player p, int t) {
        if (cible != null || t < treveA || !libre(t) || etat == Etat.FUITE || aLAbri(p)) return;
        if (milieu.cibles().permise(m, p, t)) commencer(p, t, true);
    }

    private void appeler(Player p, int t) {
        Espece.Combat co = e.combat();
        if (co.appelNombre() == 0 || co.appelRayon() <= 0 || t < prochainAppel) return;
        prochainAppel = t + APPEL;
        List<Creature> voisins = new ArrayList<>();
        milieu.registre().autour(m.getWorld().getName(), m.getX(), m.getZ(), co.appelRayon(), v -> {
            if (v != c && v.eveillee() && v.espece().id().equals(e.id())) voisins.add(v);
        });
        voisins.sort(Comparator.comparingDouble(v -> v.distanceCarree(m.getX(), m.getZ())));
        for (Creature v : voisins.subList(0, Math.min(co.appelNombre(), voisins.size()))) v.cerveau().aider(p, t);
    }

    /* ================================================================ fuite */

    private void fuir(int t) {
        if (poursuivant != null) {
            boolean la = poursuivant.isOnline() && poursuivant.getWorld().equals(m.getWorld());
            danger = la ? poursuivant.getLocation() : null;
        }
        Location ici = m.getLocation();
        double loin = poursuivant == null ? PAS_DE_FUITE : e.combat().abandonDistance();
        if (danger == null || t >= fuiteA || danger.distanceSquared(ici) > loin * loin) {
            danger = null;
            poursuivant = null;
            etat = Etat.CALME;
            return;
        }
        if (m.getPathfinder().hasPath()) return;
        ThreadLocalRandom h = ThreadLocalRandom.current();
        double angle = Math.atan2(ici.getZ() - danger.getZ(), ici.getX() - danger.getX()) + h.nextDouble(-0.7, 0.7);
        aller(ici.add(Math.cos(angle) * PAS_DE_FUITE, 0, Math.sin(angle) * PAS_DE_FUITE), e.combat().poursuite());
    }

    /* ================================================================ commun */

    /** Ni étourdie, ni sonnée : elle peut agir. */
    private boolean libre(int t) { return m.isAware() && t >= sonneeA; }

    /** Une zone interdite arrête la faune. Une créature du staff va où elle veut : son endroit a été choisi. */
    private boolean dansUneZone(double x, double z) {
        return c.origine() == Origine.AUTO && milieu.regles().get().interdit(m.getWorld().getName(), x, z);
    }

    /** Il est dans une zone interdite, ou elle y est entrée derrière lui : elle ne le poursuit plus. */
    private boolean aLAbri(Player p) {
        return dansUneZone(p.getX(), p.getZ()) || dansUneZone(m.getX(), m.getZ());
    }

    /** Elle n'entre jamais d'elle-même dans une zone interdite ; déjà dedans, elle peut s'y déplacer pour en sortir. */
    private void aller(Location ou, double vitesse) {
        if (dansUneZone(ou.getX(), ou.getZ()) && !dansUneZone(m.getX(), m.getZ())) return;
        m.getPathfinder().moveTo(ou, vitesse);
    }

    private void crierParfois(int t) {
        if (t < prochainCri || etat == Etat.AVERTIT) return;
        boolean premier = prochainCri == 0;
        prochainCri = t + 100 + ThreadLocalRandom.current().nextInt(140);
        if (!premier) c.crier(e.sons().ambiance());   // pas de concert à l'apparition d'un groupe
    }

    private double distanceCarree(Player p) {
        double dx = p.getX() - m.getX(), dy = p.getY() - m.getY(), dz = p.getZ() - m.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private static double carre(double x) { return x * x; }
}
