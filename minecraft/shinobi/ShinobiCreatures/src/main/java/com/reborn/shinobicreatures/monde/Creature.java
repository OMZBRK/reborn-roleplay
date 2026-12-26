package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.ia.Cerveau;
import com.reborn.shinobicreatures.reseau.Action;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Mob;

import java.util.UUID;

/** Une créature vivante : son corps vanilla, son espèce, et ce qu'elle montre aux joueurs. Fil principal seulement. */
public final class Creature {

    private final Mob corps;
    private final UUID id;
    private final Espece espece;
    private final Origine origine;
    /** Instant (ms Unix) où une créature du staff s'en va ; 0 pour une créature automatique. */
    private final long fin;
    /** Zone et groupe d'apparition d'une créature automatique ; zone nulle pour le staff. */
    private final Case zone;
    private final int groupe;

    private Cerveau cerveau;
    private Case place;
    private boolean eveillee;
    private int secondesSeule;
    private int secondesInterdites;
    private boolean morte;
    private boolean enPanne;

    private Action action = Action.RIEN;
    private int debutAction;
    private boolean aDire;

    public Creature(Mob corps, Espece espece, Origine origine, long fin, Case zone, int groupe) {
        this.corps = corps;
        this.id = corps.getUniqueId();
        this.espece = espece;
        this.origine = origine;
        this.fin = fin;
        this.zone = zone;
        this.groupe = groupe;
    }

    public Mob corps() { return corps; }

    public UUID id() { return id; }

    public Espece espece() { return espece; }

    public Origine origine() { return origine; }

    public long fin() { return fin; }

    public Case zone() { return zone; }

    public int groupe() { return groupe; }

    public Cerveau cerveau() { return cerveau; }

    public void cerveau(Cerveau c) { cerveau = c; }

    /** Case où elle se trouvait au dernier passage de la veille (une fois par seconde). */
    public Case place() { return place; }

    void place(Case c) { place = c; }

    /** Un joueur est assez près pour qu'elle réfléchisse. */
    public boolean eveillee() { return eveillee; }

    void eveillee(boolean e) { eveillee = e; }

    int secondesSeule() { return secondesSeule; }

    void secondesSeule(int s) { secondesSeule = s; }

    /** Temps passé de suite dans une zone interdite, pour une créature automatique. */
    int secondesInterdites() { return secondesInterdites; }

    void secondesInterdites(int s) { secondesInterdites = s; }

    /** Morte : elle ne compte plus, mais garde son espèce pour les clients le temps de sa chute. */
    public boolean morte() { return morte; }

    void mourir() { morte = true; }

    /** Son comportement a levé une erreur : on l'arrête, une seule ligne au journal. */
    public boolean enPanne() { return enPanne; }

    public void panne() { enPanne = true; }

    public double distanceCarree(double x, double z) {
        double dx = corps.getX() - x, dz = corps.getZ() - z;
        return dx * dx + dz * dz;
    }

    /* ================================================================ ce que voient les joueurs */

    public Action action() { return action; }

    /** Change d'action. Rien ne part tout de suite : un seul message par tick, le dernier état gagne. */
    public void agir(Action a, int maintenant) {
        if (a == action) return;
        relancer(a, maintenant);
    }

    /** Comme {@link #agir}, mais reprend l'animation du début si l'action est déjà en cours. */
    public void relancer(Action a, int maintenant) {
        action = a;
        debutAction = maintenant;
        aDire = true;
    }

    public int age(int maintenant) { return Math.max(0, maintenant - debutAction); }

    /** Vrai une seule fois après un changement. */
    public boolean aDire() {
        boolean d = aDire;
        aDire = false;
        return d;
    }

    public void crier(Espece.Son son) {
        if (son.vide()) return;
        Location l = corps.getLocation();
        corps.getWorld().playSound(l, son.son(), SoundCategory.NEUTRAL, son.volume(), son.hauteur());
    }
}
