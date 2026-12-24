package fr.reborn.combat.pont;

/**
 * La place d'un joueur qui recharge, vue du serveur : le jeu le rend immobile, mais un client modifié peut l'ignorer.
 *
 * <p>Celui qui marchait glisse encore un peu, l'immobilité mettant un aller-retour à l'atteindre. Tant qu'il n'est pas posé,
 * rien n'est rendu et rien ne s'arrête ; une fois posé, quitter sa place arrête la recharge. Le délai entre deux départs
 * empêche de la relancer en boucle.
 */
public final class Place {

    /** En blocs, à l'horizontale : un pas plus court ne compte pas ; écart permis une fois posé. */
    static final double PAS = 0.03, ECART = 0.4;
    /** En ticks : sans bouger pour être posé, glissade permise au départ, délai entre deux départs. */
    static final int POSE = 2, GLISSADE = 20, DELAI = 10;

    private double x, z;
    private long depart = -DELAI;
    private int immobile;

    /** Vrai si une nouvelle recharge peut partir. */
    public boolean prete(long tick) { return tick - depart >= DELAI; }

    public void partir(long tick, double x, double z) {
        depart = tick;
        immobile = 0;
        this.x = x;
        this.z = z;
    }

    /** À chaque tick de recharge. Faux s'il a quitté sa place, ou s'il marche toujours après la glissade permise. */
    public boolean tenir(long tick, double x, double z) {
        double ecart = Math.hypot(x - this.x, z - this.z);
        if (posee()) return ecart <= ECART;
        immobile = ecart <= PAS ? immobile + 1 : 0;
        this.x = x;
        this.z = z;
        return posee() || tick - depart < GLISSADE;
    }

    /** Vrai une fois immobile : c'est là que le chakra remonte. */
    public boolean posee() { return immobile >= POSE; }
}
