package fr.reborn.hud.cosmetic;

import fr.reborn.hud.cosmetic.CosmeticTransform.Anchor;
import fr.reborn.hud.cosmetic.PlacementCalcul.Forme;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Emplacements tout prêts de l'outil de placement. Ils sont calculés sur la <b>forme</b> de l'objet, pas sur des angles
 * notés à l'avance : chaque modèle a son propre {@code display}, une même rotation ne met pas deux armes dans le même sens.
 * Un objet long (arme, rouleau) est couché le long du corps, sa poignée du bon côté ; les autres gardent leur sens d'origine.
 *
 * <p>Mesures en pixels du modèle du joueur, dans le repère de l'os du corps : x vers sa gauche, y vers le bas depuis les
 * épaules, z vers son dos ; corps de 8 × 12 × 4.
 */
public enum PlacementsPrets {

    DEFAUT("Par défaut"),
    DOS("Dos droit"), TRAVERS("Dos en travers"), REINS("Reins"), HANCHE_GAUCHE("Hanche gauche"), HANCHE_DROITE("Hanche droite"),
    FRONT("Sur le front"), COTE_GAUCHE("Côté gauche"), COTE_DROIT("Côté droit"), NUQUE("Derrière la tête"), CEINTURE("À la ceinture"),
    AUTRE_OREILLE("Autre oreille");

    private static final PlacementsPrets[] CORPS = {DEFAUT, DOS, TRAVERS, REINS, HANCHE_GAUCHE, HANCHE_DROITE},
        TETE = {DEFAUT, FRONT, COTE_GAUCHE, COTE_DROIT, NUQUE, CEINTURE}, OREILLE = {DEFAUT, AUTRE_OREILLE};
    /** Vêtement et seconde couche du skin : l'objet se pose devant. */
    private static final float JEU = 0.4f;
    /** Milieu de la tête sous l'ancrage HEAD. */
    private static final Vector3f MILIEU_TETE = new Vector3f(0, -0.10f, 0);

    public final String nom;

    PlacementsPrets(String nom) { this.nom = nom; }

    public static PlacementsPrets[] pour(CosmeticSlot slot) {
        return switch (slot) {
            case CHAPEAU, BANDEAU, MASQUE -> TETE;
            case BOUCLE -> OREILLE;
            default -> CORPS;
        };
    }

    /**
     * Pose l'objet. {@code corps} et {@code tete} : sa forme sous les deux {@code display} utilisés, {@code brute} : sans
     * {@code display}. La taille choisie par le joueur est gardée.
     */
    public void poser(CosmeticTransform t, CosmeticTransform defaut, Forme corps, Forme tete, Forme brute) {
        if (this == DEFAUT) {
            t.copyFrom(defaut);
            return;
        }
        if (this == AUTRE_OREILLE) {
            PlacementCalcul.symetrie(t, tete);
            return;
        }
        boolean avantTete = surTete(t.anchor);
        if (ordinal() >= FRONT.ordinal() && this != CEINTURE) {
            float taille = avantTete ? t.scale : t.scale / rapport(corps, tete);
            t.copyFrom(defaut);
            t.scale = PlacementCalcul.borneTaille(taille);
            Matrix3f q = switch (this) {
                case FRONT -> new Matrix3f().rotationX((float) Math.toRadians(-50));
                case COTE_GAUCHE -> new Matrix3f().rotationY((float) Math.toRadians(-75));
                case COTE_DROIT -> new Matrix3f().rotationY((float) Math.toRadians(75));
                default -> new Matrix3f().rotationY((float) Math.PI);
            };
            Vector3f centre = PlacementCalcul.centre(defaut, tete.centre).sub(MILIEU_TETE);
            if (this == FRONT) centre.mul(1 + 1f / 16f / Math.max(0.1f, centre.length()));
            PlacementCalcul.orienter(t, q.mul(PlacementCalcul.rotation(defaut), new Matrix3f()), tete.centre, q.transform(centre).add(MILIEU_TETE));
            return;
        }
        float taille = PlacementCalcul.borneTaille(avantTete ? t.scale / rapport(tete, corps) : t.scale);
        CosmeticTransform d = defaut.copy();
        if (surTete(d.anchor)) PlacementCalcul.changerOs(d, new Matrix4f(), new Matrix4f(), tete, corps);
        boolean hanche = this == HANCHE_GAUCHE || this == HANCHE_DROITE || this == CEINTURE;
        float cote = this == HANCHE_DROITE ? -1 : 1;
        Vector3f dehors = hanche ? new Vector3f(cote, 0, 0) : new Vector3f(0, 0, 1);
        boolean longue = corps.etendue[0] > 1.7f * corps.etendue[1] && this != CEINTURE;
        Matrix3f r = longue ? coucher(corps, brute, pointe(), dehors) : garder(PlacementCalcul.rotation(d), cote);
        // demi-épaisseur de l'objet dans la direction où il s'écarte du corps
        float ep = corps.etendue(r.transpose(new Matrix3f()).transform(new Vector3f(dehors))) * taille * 8f;
        Vector3f c = switch (this) {
            case DOS -> new Vector3f(0, 5, 0);
            case TRAVERS -> new Vector3f(0, 5.5f, 0);
            case REINS -> new Vector3f(0, 10.5f, 0);
            default -> new Vector3f(0, 11.5f, hanche && longue ? -1 : 0);
        };
        // la garde sur la hanche, pas le milieu de la lame
        if (hanche && longue) c.add(pointe().mul(0.2f * corps.etendue[0] * taille * 16f));
        c.add(new Vector3f(dehors).mul((hanche ? 4 : 2) + JEU + ep)).div(16f);
        t.anchor = hanche || this == REINS ? Anchor.PELVIS : Anchor.TORSO;
        c.y -= decalage(t.anchor);
        t.scale = taille;
        PlacementCalcul.orienter(t, r, corps.centre, c);
    }

    /** Où va la pointe d'un objet long (la poignée est à l'opposé). */
    private Vector3f pointe() {
        return (switch (this) {
            case DOS -> new Vector3f(0, 1, 0);
            case TRAVERS -> new Vector3f(0.62f, 0.78f, 0);
            case REINS -> new Vector3f(1, 0.12f, 0);
            default -> new Vector3f(0, 0.4f, 0.92f);
        }).normalize();
    }

    /** Sens d'origine de l'objet, tourné d'un bloc. */
    private Matrix3f garder(Matrix3f r, float cote) {
        return (switch (this) {
            case TRAVERS -> new Matrix3f().rotationZ((float) Math.toRadians(35));
            case HANCHE_GAUCHE, HANCHE_DROITE -> new Matrix3f().rotationY((float) Math.toRadians(90 * cote));
            case CEINTURE -> new Matrix3f().rotationY((float) Math.toRadians(-90));
            default -> new Matrix3f();
        }).mul(r);
    }

    /** Couche l'objet : longueur vers {@code pointe}, plat contre le corps, bombé vers le haut (le fil d'un katana à la ceinture). */
    private static Matrix3f coucher(Forme f, Forme brute, Vector3f pointe, Vector3f dehors) {
        Vector3f l = new Vector3f(f.axes[0]), n = new Vector3f(f.axes[2]);
        // un modèle tenu en main est dessiné poignée en bas
        Matrix3f display = brute == null ? null : brute.vers(f);
        if (display != null && display.transform(new Vector3f(0, 1, 0)).dot(l) < 0) l.negate();
        Vector3f w = n.cross(l, new Vector3f()), vise = dehors.cross(pointe, new Vector3f());
        if (bombe(f, l, w) * (vise.y < 0 ? 1 : -1) < 0) {
            n.negate();
            w.negate();
        }
        return new Matrix3f(pointe, vise, dehors).mul(new Matrix3f(l, w, n).transpose());
    }

    /** De quel côté de {@code w} le milieu de l'objet s'écarte de ses deux bouts. */
    private static float bombe(Forme f, Vector3f l, Vector3f w) {
        float milieu = 0, bouts = 0;
        int nm = 0, nb = 0;
        for (Vector3f p : f.points) {
            Vector3f d = new Vector3f(p).sub(f.centre);
            if (Math.abs(d.dot(l)) < f.etendue[0] / 6) {
                milieu += d.dot(w);
                nm++;
            } else {
                bouts += d.dot(w);
                nb++;
            }
        }
        return nm == 0 || nb == 0 ? 0 : milieu / nm - bouts / nb;
    }

    public static boolean surTete(Anchor a) { return a == Anchor.HEAD || a == Anchor.NECK; }

    /** Combien de fois l'objet est plus grand sous le {@code display} de {@code b} que sous celui de {@code a}. */
    public static float rapport(Forme a, Forme b) {
        Matrix3f m = a.vers(b);
        return m == null ? 1f : Math.max(0.01f, (float) Math.cbrt(Math.abs(m.determinant())));
    }

    /** Descente de l'ancrage sous l'os du corps, en blocs ({@code CosmeticFeatureRenderer.anchorPose}). */
    private static float decalage(Anchor a) { return a == Anchor.PELVIS ? 0.70f : 0.35f; }
}
