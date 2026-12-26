package fr.reborn.hud.creature;

import fr.reborn.hud.creature.CreatureAnimation.Nom;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;

/**
 * Une espèce lue dans le pack ({@link CreatureLecteur}) : son squelette, ses faces déjà calculées et ses animations. Elle ne
 * change plus après la lecture, et le dessin ({@link CreatureModele}) n'y crée rien.
 */
final class CreatureEspece {

    /** Une face, dans le repère de son os : normale (3), brille ou non (1), puis quatre fois x, y, z, u, v. */
    static final int FACE = 24;

    final String id;
    final Identifier texture;
    /** Blocs par unité du modèle ({@code echelle / 16}). */
    final float echelle;
    /** Boîte de visibilité, en blocs, quelle que soit la direction où regarde l'animal. */
    final float rayon, hauteur;
    /** Point le plus haut du modèle debout, en blocs : le nom s'affiche au-dessus. */
    final float debout;
    /** Os qui suit le regard, ou −1. */
    final int regard;
    final int[] parents;
    /** Pivot de chaque os moins celui de son parent, et rotation de repos en radians : trois valeurs par os. */
    final float[] decalages, rotations;
    /** Faces de chaque os (longueur multiple de {@link #FACE}) : modèle entier, et version simple pour le lointain. */
    final float[][] detail, simple;
    private final CreatureAnimation[] animations;
    private final CreatureAnimation[] actions;

    CreatureEspece(String id, float echelle, float largeur, float hauteur, float longueur, int regard, int[] parents,
                   float[] decalages, float[] rotations, float[][] detail, float[][] simple, CreatureAnimation[] animations) {
        this.id = id;
        this.texture = texture(id);
        this.echelle = echelle / 16f;
        this.rayon = (float) Math.hypot(largeur, longueur) / 2f;
        this.hauteur = hauteur;
        this.regard = regard;
        this.parents = parents;
        this.decalages = decalages;
        this.rotations = rotations;
        this.detail = detail;
        this.simple = faces(simple) == 0 ? detail : simple;   // aucun cube « loin » : le modèle entier, plutôt que rien
        this.animations = animations;
        this.debout = debout();
        CreatureAnimation repos = animation(Nom.REPOS), course = ou(animation(Nom.COURSE), animation(Nom.MARCHE));
        actions = new CreatureAnimation[CreaturePayload.ETOURDIE + 1];
        actions[CreaturePayload.AVERTIT] = ou(animation(Nom.AVERTISSEMENT), repos);
        actions[CreaturePayload.ATTAQUE] = animation(Nom.ATTAQUE);
        actions[CreaturePayload.PREPARE] = ou(animation(Nom.PREPARATION), repos);
        actions[CreaturePayload.CHARGE] = ou(animation(Nom.CHARGE), course);
        actions[CreaturePayload.BONDIT] = ou(animation(Nom.BOND), course);
        actions[CreaturePayload.ETOURDIE] = ou(animation(Nom.ETOURDI), repos);
    }

    private float debout() {
        Matrix4f[] os = new Matrix4f[parents.length];
        Arrays.setAll(os, i -> new Matrix4f());
        CreatureModele.squelette(this, rotations, new float[parents.length * 3], os);
        Vector3f p = new Vector3f();
        float haut = 0;
        for (int i = 0; i < os.length; i++) {
            for (int k = 0; k < detail[i].length; k++) {
                if (k % FACE < 4 || (k % FACE - 4) % 5 != 0) continue;   // le x de chaque sommet
                haut = Math.max(haut, os[i].transformPosition(p.set(detail[i][k], detail[i][k + 1], detail[i][k + 2])).y);
            }
        }
        return haut * echelle;
    }

    static Identifier texture(String id) { return Identifier.fromNamespaceAndPath("reborn", "textures/creature/" + id + ".png"); }

    private static CreatureAnimation ou(CreatureAnimation a, CreatureAnimation b) { return a != null ? a : b; }

    CreatureAnimation animation(Nom nom) { return animations[nom.ordinal()]; }

    /** Animation d'une action, remplacements compris (§1 du contrat) ; null : rien à jouer. */
    CreatureAnimation action(int action) { return actions[action]; }

    /** Allure selon la vitesse, en blocs par tick. */
    CreatureAnimation allure(float vitesse) {
        CreatureAnimation a = vitesse > CreatureEntree.COURSE ? ou(animation(Nom.COURSE), animation(Nom.MARCHE))
            : vitesse > CreatureEntree.MARCHE ? animation(Nom.MARCHE) : null;
        return ou(a, animation(Nom.REPOS));
    }

    static int faces(float[][] parOs) {
        int n = 0;
        for (float[] f : parOs) n += f.length / FACE;
        return n;
    }
}
