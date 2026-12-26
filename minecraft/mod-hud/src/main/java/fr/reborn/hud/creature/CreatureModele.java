package fr.reborn.hud.creature;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Le corps d'une créature, dessiné à la place de celui de l'animal. Un seul exemplaire sert à toutes : le jeu appelle
 * {@link #setupAnim} puis le dessin pour chacune, l'une après l'autre, sur le fil de rendu.
 *
 * <p>{@code Model.renderToBuffer} et {@code ModelPart} sont fermés : la racine est vide, et {@code ModelCreatureMixin} appelle
 * {@link #dessiner} à sa place. Passer par un vrai {@code Model} garde les contours, la rougeur des coups et la transparence
 * du jeu. Rien n'est créé pendant une image : une matrice par os, réutilisée, et des tableaux de {@code float}.
 */
public final class CreatureModele extends Model<LivingEntityRenderState> {

    static final CreatureModele SEUL = new CreatureModele();

    /** Décalage que le jeu a déjà mis dans la pile pour ses propres modèles. */
    private static final float PIEDS = 1.501f;
    /** Distance, en blocs, derrière le plan d'une face avant de la retirer : couvre le balancement de la vue. */
    private static final float DOS = 0.25f;

    private final Matrix4f[] os = new Matrix4f[CreatureLecteur.OS_MAX];
    private final float[] tours = new float[CreatureLecteur.OS_MAX * 3], places = new float[CreatureLecteur.OS_MAX * 3];
    private final Matrix4f base = new Matrix4f(), total = new Matrix4f();

    private CreatureEspece espece;
    private float[][] faces;
    private double distance2;

    CreatureModele() {
        super(new ModelPart(List.of(), Map.of()), RenderTypes::entityCutoutCull);
        for (int i = 0; i < os.length; i++) os[i] = new Matrix4f();
    }

    @Override
    public void setupAnim(LivingEntityRenderState etat) {
        CreatureEntree c = ((CreatureRenderState) etat).reborn$creature();
        poser(c == null ? null : c.espece, c, etat.distanceToCameraSq);
    }

    /** Calcule la matrice de chaque os. */
    void poser(CreatureEspece e, CreatureEntree c, double distance2) {
        espece = e;
        this.distance2 = distance2;
        if (e == null) return;
        faces = c.detail ? e.detail : e.simple;
        int n = e.parents.length;
        System.arraycopy(e.rotations, 0, tours, 0, n * 3);
        Arrays.fill(places, 0, n * 3, 0f);
        if (c.animation != null) {
            for (CreatureAnimation.Piste p : c.animation.pistes) p.ajouter(c.instant, p.rotation() ? tours : places);
        }
        if (e.regard >= 0) {   // le modèle regarde vers −Z, Y vers le haut : les deux sens sont à l'envers du jeu
            tours[e.regard * 3] -= c.tangage;
            tours[e.regard * 3 + 1] -= c.lacet;
        }
        squelette(e, tours, places, os);
    }

    /** Place chaque os dans le modèle : {@code M(os) = M(parent) × T(décalage + place) × R(tour)}, parents d'abord. */
    static void squelette(CreatureEspece e, float[] tours, float[] places, Matrix4f[] os) {
        for (int i = 0, k = 0; i < e.parents.length; i++, k += 3) {
            float x = e.decalages[k] + places[k], y = e.decalages[k + 1] + places[k + 1], z = e.decalages[k + 2] + places[k + 2];
            Matrix4f m = os[i];
            if (e.parents[i] < 0) m.translation(x, y, z);
            else m.set(os[e.parents[i]]).translate(x, y, z);
            if (tours[k] != 0 || tours[k + 1] != 0 || tours[k + 2] != 0) m.rotateZYX(tours[k + 2], tours[k + 1], tours[k]);
        }
    }

    /** Envoie les sommets. Appelé par {@code ModelCreatureMixin}, juste après {@link #setupAnim}. */
    public void dessiner(PoseStack pile, VertexConsumer tampon, int lumiere, int surcouche, int couleur) {
        CreatureEspece e = espece;
        if (e == null) return;
        // la pile finit par scale(−1, −1, 1) puis translate(0, −1,501, 0) : on les défait, Y revient vers le haut
        base.set(pile.last().pose()).translate(0, PIEDS, 0);
        float tx = base.m30(), ty = base.m31(), tz = base.m32();
        base.scale(-e.echelle, -e.echelle, e.echelle);
        float normale = 1f / (float) Math.sqrt(base.m00() * base.m00() + base.m01() * base.m01() + base.m02() * base.m02());

        // dans le monde, la caméra est à l'origine de la pile : une face qui lui tourne le dos ne sera pas affichée, autant ne
        // pas l'envoyer. Ailleurs (portrait dans un menu), la distance ne correspond pas et tout est envoyé.
        double ecart = Math.abs((double) tx * tx + (double) ty * ty + (double) tz * tz - distance2);
        float dos = CreaturesClient.sansFacesDeDos() && ecart <= 4 + 0.15 * distance2 ? DOS : Float.MAX_VALUE;

        for (int i = 0; i < e.parents.length; i++) {
            float[] f = faces[i];
            if (f.length == 0) continue;
            base.mul(os[i], total);
            float a0 = total.m00(), a1 = total.m01(), a2 = total.m02(), b0 = total.m10(), b1 = total.m11(), b2 = total.m12();
            float c0 = total.m20(), c1 = total.m21(), c2 = total.m22(), d0 = total.m30(), d1 = total.m31(), d2 = total.m32();
            for (int k = 0; k < f.length; k += CreatureEspece.FACE) {
                float x = f[k], y = f[k + 1], z = f[k + 2];
                float nx = (a0 * x + b0 * y + c0 * z) * normale, ny = (a1 * x + b1 * y + c1 * z) * normale, nz = (a2 * x + b2 * y + c2 * z) * normale;
                x = f[k + 4];
                y = f[k + 5];
                z = f[k + 6];
                float px = a0 * x + b0 * y + c0 * z + d0, py = a1 * x + b1 * y + c1 * z + d1, pz = a2 * x + b2 * y + c2 * z + d2;
                if (px * nx + py * ny + pz * nz > dos) continue;
                int l = f[k + 3] != 0 ? LightCoordsUtil.FULL_BRIGHT : lumiere;
                tampon.addVertex(px, py, pz, couleur, f[k + 7], f[k + 8], surcouche, l, nx, ny, nz);
                for (int s = k + 9; s < k + CreatureEspece.FACE; s += 5) {
                    x = f[s];
                    y = f[s + 1];
                    z = f[s + 2];
                    tampon.addVertex(a0 * x + b0 * y + c0 * z + d0, a1 * x + b1 * y + c1 * z + d1, a2 * x + b2 * y + c2 * z + d2,
                        couleur, f[s + 3], f[s + 4], surcouche, l, nx, ny, nz);
                }
            }
        }
    }
}
