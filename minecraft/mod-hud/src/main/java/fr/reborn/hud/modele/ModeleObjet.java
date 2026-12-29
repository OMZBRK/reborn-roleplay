package fr.reborn.hud.modele;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.reborn.hud.mixin.modele.ItemStackRenderStateAccessor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Un objet du pack dessiné par le mod : main, première personne, sol, cadre, interface, porté. Le modèle ordinaire est
 * interrogé d'abord : il donne la lumière d'interface, la particule et l'éclat ; sa forme est ensuite remplacée par la nôtre,
 * avec le même ombrage que le jeu ({@code core/item}).
 */
final class ModeleObjet implements ItemModel {

    /** Une forme avec sa texture, à une image donnée. Aussi l'identité de l'icône dans le cache de l'interface. */
    record Vue(Forme forme, TexturesModele.Prete texture, int image) {}

    final Modeles.Fiche fiche;
    private final Porte face, dos;
    private ItemModel duJeu;

    /** Une version de l'objet (tenue ou portée) et ses vues déjà faites, une par image. */
    private static final class Porte {
        final Forme forme;
        final Identifier texture;
        final java.util.Map<ItemDisplayContext, ItemTransform> affichage;
        final Supplier<Vector3fc[]> bornes;
        final Vue[] vues;

        Porte(Forme forme, Identifier texture, java.util.Map<ItemDisplayContext, ItemTransform> affichage) {
            this.forme = forme;
            this.texture = texture;
            this.affichage = affichage;
            this.bornes = forme::bornes;
            this.vues = new Vue[forme.rangement().images];
        }

        Vue vue(int image) {
            TexturesModele.Prete t = TexturesModele.demander(texture, forme.rangement());
            if (t == null) return null;
            Vue v = vues[image];
            if (v == null || v.texture != t) vues[image] = v = new Vue(forme, t, image);
            return v;
        }
    }

    ModeleObjet(Modeles.Fiche fiche) {
        this.fiche = fiche;
        face = new Porte(fiche.forme(), fiche.texture(), fiche.forme().affichage());
        dos = fiche.dos() != null ? new Porte(fiche.dos(), fiche.textureDos(), fiche.dos().affichage())
            : fiche.forme().auDos() != null ? new Porte(fiche.forme(), fiche.texture(), fiche.forme().auDos()) : null;
    }

    ModeleObjet sur(ItemModel duJeu) {
        this.duJeu = duJeu;
        return this;
    }

    /** Son auteur a réglé une pose pour le dos ou l'étui. */
    boolean portable() { return dos != null && dos.affichage.containsKey(ItemDisplayContext.HEAD); }

    /** La texture de face, ou null tant qu'elle n'est pas chargée. */
    Vue vue() { return face.vue(image(face)); }

    private int image(Porte p) { return p.vues.length == 1 ? 0 : (int) (Util.getMillis() / (50L * fiche.ticks()) % p.vues.length); }

    @Override
    public void update(ItemStackRenderState sortie, ItemStack objet, ItemModelResolver resolveur, ItemDisplayContext ou,
                       @Nullable ClientLevel monde, @Nullable ItemOwner porteur, int graine) {
        ItemStackRenderStateAccessor etat = (ItemStackRenderStateAccessor) sortie;
        int avant = etat.reborn$couches();
        duJeu.update(sortie, objet, resolveur, ou, monde, porteur, graine);
        sortie.appendModelIdentityElement(this);
        // sur le corps d'un joueur (ancrage buste ou bassin) : la version portée, dans la pose « head » que son auteur a réglée
        boolean porte = ou == ItemDisplayContext.FIXED && portable() && porteur != null && porteur.asLivingEntity() != null;
        Porte p = porte ? dos : face;
        Vue vue = p.vue(image(p));
        if (vue != null) sortie.appendModelIdentityElement(vue);
        ItemStackRenderState.LayerRenderState couche;
        if (etat.reborn$couches() > avant) {
            couche = etat.reborn$tableau()[avant];
            for (int i = avant + 1; i < etat.reborn$couches(); i++) etat.reborn$tableau()[i].clear();
            etat.reborn$couches(avant + 1);
        } else {
            couche = sortie.newLayer();
        }
        ItemTransform pose = p.affichage.get(porte ? ItemDisplayContext.HEAD : ou);
        if (pose != null) couche.setItemTransform(pose);
        couche.setExtents(p.bornes);
        couche.setupSpecialModel(RENDU, vue);
    }

    /* ================================================================ dessin */

    static final SpecialModelRenderer<Vue> RENDU = new SpecialModelRenderer<>() {
        @Override
        public void submit(@Nullable Vue vue, PoseStack pile, SubmitNodeCollector file, int lumiere, int surcouche, boolean eclat, int contour) {
            if (vue == null) return;   // texture en route : rien, plutôt qu'un damier
            Identifier texture = vue.texture.carte();
            RenderType genre = eclat ? RenderTypes.itemCutoutGlint(texture) : RenderTypes.itemCutout(texture);
            file.submitCustomGeometry(pile, genre, (pose, t) -> dessiner(vue, pose.pose(), t, lumiere, surcouche, -1));
            if (contour != 0) {
                RenderTypes.itemCutout(texture).outline().ifPresent(o -> file.submitCustomGeometry(pile, o,
                    (pose, t) -> dessiner(vue, pose.pose(), t, LightCoordsUtil.FULL_BRIGHT, surcouche, contour)));
            }
        }

        @Override
        public void getExtents(Consumer<Vector3fc> sortie) {}

        @Override
        public Vue extractArgument(ItemStack objet) { return null; }
    };

    private static void dessiner(Vue vue, Matrix4f m, VertexConsumer t, int lumiere, int surcouche, int couleur) {
        float a0 = m.m00(), a1 = m.m01(), a2 = m.m02(), b0 = m.m10(), b1 = m.m11(), b2 = m.m12();
        float c0 = m.m20(), c1 = m.m21(), c2 = m.m22(), d0 = m.m30(), d1 = m.m31(), d2 = m.m32();
        float echelle = (float) Math.sqrt(a0 * a0 + a1 * a1 + a2 * a2), n = 1 / echelle;
        // dans le monde, la pile donne la distance à la caméra ; dans l'interface, un objet est agrandi des dizaines de fois
        float seuil = echelle < 4 ? (float) Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2) * 0.0013f / echelle : 0;
        float ev = 1f / vue.forme.rangement().images, dv = vue.image * ev;
        float[] f = vue.forme.objet().faces;
        for (int k = 0, fin = vue.forme.objet().combien(seuil); k < fin; k += Maillage.FACE) {
            float x = f[k], y = f[k + 1], z = f[k + 2];
            float nx = (a0 * x + b0 * y + c0 * z) * n, ny = (a1 * x + b1 * y + c1 * z) * n, nz = (a2 * x + b2 * y + c2 * z) * n;
            int l = LightCoordsUtil.lightCoordsWithEmission(lumiere, (int) f[k + 3]);
            for (int s = k + 4; s < k + Maillage.FACE; s += 6) {
                x = f[s];
                y = f[s + 1];
                z = f[s + 2];
                t.addVertex(a0 * x + b0 * y + c0 * z + d0, a1 * x + b1 * y + c1 * z + d1, a2 * x + b2 * y + c2 * z + d2,
                    couleur, f[s + 3], f[s + 4] * ev + dv, surcouche, l, nx, ny, nz);
            }
        }
    }
}
