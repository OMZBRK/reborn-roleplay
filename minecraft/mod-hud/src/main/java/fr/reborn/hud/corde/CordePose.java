package fr.reborn.hud.corde;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * <b>Pose du ligoté</b> (version 4 du 27/11) : épaules tirées en arrière, bras ramenés derrière le dos et vers
 * l'intérieur jusqu'à ce que les <b>mains se touchent derrière les reins</b> (là où la corde lie les deux poignets) ;
 * en {@link CordeLigotes#COMPLET}, jambes droites et serrées. Posée par {@code PlayerModelCordeMixin} à la fin de
 * {@code PlayerModel.setupAnim}, après la marche vanilla et après PlayerAnimationLib (priorité de mixin 2500, au-dessus
 * des 2001 de son {@code PlayerModelMixin}) :
 * <ul>
 *   <li>en {@link CordeLigotes#HAUT}, seuls les bras sont écrits : les jambes gardent la marche (vanilla ou démarche
 *       Reborn), la pose tient donc quand le corps marche ;</li>
 *   <li>les angles viennent d'une recherche sur la boîte du bras (larges et fins) : à 18 degrés en arrière, 28 vers
 *       l'intérieur et l'épaule reculée de 1,5 px, le bord intérieur de la main tombe sur l'axe du dos et sa face avant
 *       à 0,3 px des reins ; le haut du bras rentre un peu dans le torse, caché ;</li>
 *   <li>{@code Model.setupAnim} remet la pose à zéro à chaque image ({@code resetPose}) : le recul de l'épaule
 *       n'est donc jamais cumulé.</li>
 * </ul>
 * La corde ({@link CordeLayer}) ne suppose rien de ces angles : elle relit les membres posés à chaque image. Les manches
 * et le pantalon du skin sont des enfants des bras et des jambes : ils suivent. Aucune allocation.
 */
public final class CordePose {

    /** Bras en arrière (x positif = main vers le dos) et rentrés vers le corps, en radians ; recul de l'épaule (px). */
    static final float BRAS_X = (float) Math.toRadians(18.0), BRAS_Z = (float) Math.toRadians(28.0), RECUL = 1.5f;

    private CordePose() {}

    /** Pose l'avatar s'il est ligoté (un entier lu si la liste est vide). */
    public static void appliquer(PlayerModel m, AvatarRenderState state) {
        if (CordeLigotes.n == 0) return;
        byte v = CordeLigotes.variante(state.id);
        if (v == CordeLigotes.AUCUNE) return;
        // le bras droit est du côté x négatif du modèle : z négatif rentre sa main vers le corps
        m.rightArm.xRot = BRAS_X;
        m.rightArm.yRot = 0f;
        m.rightArm.zRot = -BRAS_Z;
        m.rightArm.z = RECUL;
        m.leftArm.xRot = BRAS_X;
        m.leftArm.yRot = 0f;
        m.leftArm.zRot = BRAS_Z;
        m.leftArm.z = RECUL;
        if (v != CordeLigotes.COMPLET) return;
        m.rightLeg.xRot = 0f;
        m.rightLeg.yRot = 0f;
        m.rightLeg.zRot = 0f;
        m.leftLeg.xRot = 0f;
        m.leftLeg.yRot = 0f;
        m.leftLeg.zRot = 0f;
    }
}
