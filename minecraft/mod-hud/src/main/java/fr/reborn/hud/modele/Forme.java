package fr.reborn.hud.modele;

import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.List;
import java.util.Map;

/**
 * Une forme du pack ({@code assets/<espace>/modeles/<forme>.json}), prête à dessiner : partagée par toutes les couleurs.
 *
 * @param affichage réglages d'affichage du fichier, mêmes noms que dans un modèle du jeu
 * @param auDos     ceux de l'objet porté au dos ou à l'étui ; null si la forme n'en a pas
 * @param rangement où vont les morceaux de son image ; {@link Rangement#images} : images empilées (1 = fixe)
 * @param objet     toutes les faces, comme un objet ordinaire
 * @param armure    les mêmes, rangées par os du joueur ; null si ce n'est pas une armure
 * @param bornes    points extrêmes, en blocs, pour le jeu (case d'inventaire, objet au sol) et le placement des objets portés
 */
record Forme(String nom, Map<ItemDisplayContext, ItemTransform> affichage, Map<ItemDisplayContext, ItemTransform> auDos, Rangement rangement,
             Maillage objet, ArmureForme armure, Vector3fc[] bornes) {

    /** Un groupe du fichier. {@code os} est null pour un objet ordinaire ; {@code devantLesYeux} : col, nuque, casque. */
    record Groupe(String nom, Os os, Role role, boolean devantLesYeux, List<Cube> cubes) {}

    /** Seconde couche du skin, partie par partie, dans l'ordre de {@link Os} (la tête garde la sienne : ce sont les cheveux). */
    static final List<String> COUCHES = List.of("", "veste", "manche_droite", "manche_gauche", "jambe_droite", "jambe_gauche");

    enum Os {
        TETE("tete", 8, 16, 8), BUSTE("buste", 8, 16, 8), BRAS_DROIT("bras_droit", 3, 14, 8), BRAS_GAUCHE("bras_gauche", 13, 14, 8),
        // le jeu pose la jambe à 1,9 px de l'axe et non 2 : prendre 2 recentre les jambières sur la jambe
        JAMBE_DROITE("jambe_droite", 6, 4, 8), JAMBE_GAUCHE("jambe_gauche", 10, 4, 8);

        static final Os[] TOUS = values();
        final String cle;
        /** Point autour duquel le jeu tourne cet os, dans l'espace du modèle reçu (corps face au sud, pieds à y = −8). */
        final float x, y, z;

        Os(String cle, float x, float y, float z) {
            this.cle = cle;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        boolean bras() { return this == BRAS_DROIT || this == BRAS_GAUCHE; }
        boolean jambe() { return this == JAMBE_DROITE || this == JAMBE_GAUCHE; }
        /** Côté droit du joueur : petit x dans le modèle, x négatif dans le jeu. */
        boolean droite() { return this == BRAS_DROIT || this == JAMBE_DROITE; }
        static Os de(String cle) {
            for (Os o : TOUS) if (o.cle.equals(cle)) return o;
            return null;
        }
    }

    enum Role {
        RIGIDE("rigide"), EPAULE("epaule"), AVANT_BRAS("avant_bras"), MOLLET("mollet"), TABLIER_AVANT("tablier_avant"),
        TABLIER_ARRIERE("tablier_arriere"), HANCHE_DROITE("hanche_droite"), HANCHE_GAUCHE("hanche_gauche");

        final String cle;

        Role(String cle) { this.cle = cle; }

        boolean pan() { return ordinal() >= TABLIER_AVANT.ordinal(); }
        static Role de(String cle) {
            for (Role r : values()) if (r.cle.equals(cle)) return r;
            return null;
        }
    }

    /** Le sommet le plus loin dans 26 directions : la boîte tournée reste juste, et la courbure d'une lame se devine. */
    static Vector3fc[] bornes(Maillage m) {
        java.util.Set<Vector3fc> r = new java.util.LinkedHashSet<>();
        for (int d = 0; d < 27; d++) {
            int dx = d % 3 - 1, dy = d / 3 % 3 - 1, dz = d / 9 - 1;
            int loin = -1;
            float max = Float.NEGATIVE_INFINITY;
            for (int f = 0; f < m.faces.length && d != 13; f += Maillage.FACE) {
                for (int s = f + 4; s < f + Maillage.FACE; s += 6) {
                    float v = m.faces[s] * dx + m.faces[s + 1] * dy + m.faces[s + 2] * dz;
                    if (v > max) {
                        max = v;
                        loin = s;
                    }
                }
            }
            if (loin >= 0) r.add(new Vector3f(m.faces[loin], m.faces[loin + 1], m.faces[loin + 2]));
        }
        return r.toArray(new Vector3fc[0]);
    }
}
