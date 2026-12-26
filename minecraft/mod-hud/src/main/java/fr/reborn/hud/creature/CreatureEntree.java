package fr.reborn.hud.creature;

import fr.reborn.hud.creature.CreatureAnimation.Nom;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;

/** Ce que le client sait d'une créature : son espèce, son action, sa vitesse. Une par numéro d'entité. */
public final class CreatureEntree {

    /** Vitesses lissées, en blocs par tick, au-delà desquelles l'animal marche ou court. */
    static final float MARCHE = 0.01f, COURSE = 0.14f;
    /** Au-delà, le déplacement d'un tick est une téléportation, pas une course. */
    private static final double SAUT = 3;

    final int id;
    String nom = "";
    int action;
    /** Tick du client où l'action a commencé, et tick du dernier message. */
    long debut, recuA;
    /** null tant qu'elle n'est pas venue. Si elle disparaît ensuite, l'entrée part avec elle. */
    Entity entite;

    float vitesse;
    private double x, z;
    private boolean placee;

    /** Espèce trouvée au chargement {@code lot} du pack ; null : modèle absent, l'animal d'origine s'affiche. */
    CreatureEspece espece;
    int lot = -1;
    /** Parmi les plus proches : modèle entier. Refait à chaque tick. */
    boolean detail;
    double distance2;
    AABB boite;

    /** Pour l'image en cours : résultat de {@link #choisir}, et regard en radians. */
    CreatureAnimation animation;
    float instant, lacet, tangage;

    CreatureEntree(int id) { this.id = id; }

    void avancer(double nx, double nz) {
        double pas = placee ? Math.hypot(nx - x, nz - z) : 0;
        vitesse = 0.6f * vitesse + 0.4f * (float) (pas > SAUT ? 0 : pas);
        x = nx;
        z = nz;
        placee = true;
    }

    /**
     * Choisit l'animation et son instant.
     *
     * @param tick horloge du client, part du tick en cours comprise
     * @param mort ticks depuis la mort, 0 si l'animal vit
     */
    void choisir(CreatureEspece e, double tick, float mort) {
        if (mort > 0) {
            // le jeu garde un animal mort une seconde : l'animation est étalée dessus, puis sa dernière image tient
            animation = e.animation(Nom.MORT);
            if (animation != null) {
                instant = Math.min(mort / 20f, 1f) * animation.duree;
                return;
            }
        } else if (action != CreaturePayload.RIEN) {
            double secondes = (tick - debut) / 20.0;
            CreatureAnimation a = e.action(action);
            if (a != null && !a.finie(secondes)) {
                animation = a;
                instant = a.instant(secondes);
                return;
            }
        }
        animation = e.allure(mort > 0 ? 0 : vitesse);
        // décalage par animal : une meute ne marche pas au pas
        if (animation != null) instant = animation.instant((tick + (id & 15) * 5) / 20.0);
    }

    /** Les plus proches, sans rien créer : un petit tableau trié, refait à chaque tick. */
    static final class Proches {
        private final CreatureEntree[] rang;
        private int max, n;

        Proches(int place) { rang = new CreatureEntree[place]; }

        void vider(int max) {
            Arrays.fill(rang, null);   // une case oubliée garderait en mémoire tout le monde qu'on vient de quitter
            this.max = Math.min(max, rang.length);
            n = 0;
        }

        void proposer(CreatureEntree e) {
            if (n == max && (max == 0 || e.distance2 >= rang[n - 1].distance2)) return;
            int i = n < max ? n++ : n - 1;
            for (; i > 0 && rang[i - 1].distance2 > e.distance2; i--) rang[i] = rang[i - 1];
            rang[i] = e;
        }

        void marquer() {
            for (int i = 0; i < n; i++) rang[i].detail = true;
        }
    }
}
