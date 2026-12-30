package fr.reborn.hud.modele;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.reborn.hud.mixin.modele.ItemStackRenderStateAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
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

    /**
     * Une forme avec sa texture, à une image donnée. Aussi l'identité de l'icône dans le cache de l'interface : la couleur en fait
     * partie.
     *
     * @param libre   l'image grise à redessiner par-dessus, multipliée par {@code couleur} ; null = rien à redessiner
     * @param couleur opaque, comme la couleur d'un sommet
     */
    record Vue(Forme forme, TexturesModele.Prete texture, int image, TexturesModele.Prete libre, int couleur) {
        boolean garder() { return texture.garder() && (libre == null || libre.garder()); }
    }

    /** Personne en particulier (case, sol) : rien à garder à l'écran pendant un chargement. */
    static final int PERSONNE = Integer.MIN_VALUE;
    private static final int COULEURS_MAX = 256, PORTEURS_MAX = 512;

    final Modeles.Fiche fiche;
    private final Porte face, dos;
    private ItemModel duJeu;

    /** Une version de l'objet, tenue ou portée, dans toutes ses couleurs. */
    private static final class Porte {
        final Forme forme;
        final Identifier texture;
        final Teintes teintes;
        final boolean auDos;
        final java.util.Map<ItemDisplayContext, ItemTransform> affichage;
        final Supplier<Vector3fc[]> bornes;
        private final Couleur origine;
        private final Int2ObjectOpenHashMap<Couleur> couleurs = new Int2ObjectOpenHashMap<>();
        /** Ce que chaque porteur montrait à la dernière image : gardé tant que sa nouvelle couleur n'est pas chargée. */
        private final Int2ObjectOpenHashMap<Vue> dernieres = new Int2ObjectOpenHashMap<>();

        Porte(Forme forme, Identifier texture, Teintes teintes, boolean auDos, java.util.Map<ItemDisplayContext, ItemTransform> affichage) {
            this.forme = forme;
            this.texture = texture;
            this.teintes = teintes;
            this.auDos = auDos;
            this.affichage = affichage;
            this.bornes = forme::bornes;
            origine = new Couleur(texture, null, Teintes.AUCUNE);
        }

        int images() { return forme.rangement().images; }

        /** L'image d'origine manque ou est abîmée : il n'y aura jamais rien à montrer. */
        boolean perdue() { return TexturesModele.perdue(texture, forme.rangement()); }

        Vue vue(int image, int couleur, int porteur) {
            Vue v = (teintes == null || couleur < 0 ? origine : couleur(couleur)).vue(image);
            if (teintes == null || porteur == PERSONNE) return v;
            if (v == null) {
                v = dernieres.get(porteur);
                return v != null && v.garder() ? v : null;
            }
            if (dernieres.size() >= PORTEURS_MAX) dernieres.clear();
            dernieres.put(porteur, v);
            return v;
        }

        private Couleur couleur(int c) {
            Couleur r = couleurs.get(c);
            if (r != null) return r;
            Teintes.Teinte t = teintes.proposee(c);
            Identifier libre = auDos ? teintes.libreDos() : teintes.libre();
            r = t != null ? new Couleur(auDos ? t.textureDos() : t.texture(), null, Teintes.AUCUNE)
                : libre != null ? new Couleur(texture, libre, 0xFF000000 | Teintes.peinte(c)) : origine;
            if (couleurs.size() >= COULEURS_MAX) couleurs.clear();   // un curseur de couleur qu'on promène
            couleurs.put(c, r);
            return r;
        }

        /** Une couleur : ses images, et ses vues déjà faites, une par image d'animation. */
        private final class Couleur {
            final Identifier image, libre;
            final int couleur;
            final Vue[] vues = new Vue[images()];

            Couleur(Identifier image, Identifier libre, int couleur) {
                this.image = image;
                this.libre = libre;
                this.couleur = couleur;
            }

            /** Null tant que tout n'est pas chargé. Une image illisible laisse la couleur d'origine. */
            Vue vue(int i) {
                TexturesModele.Prete t = TexturesModele.demander(image, forme.rangement()), g = null;
                if (t == null && this != origine && TexturesModele.perdue(image, forme.rangement())) return origine.vue(i);
                if (libre != null) {
                    g = TexturesModele.demander(libre, forme.rangement());
                    if (g == null && !TexturesModele.perdue(libre, forme.rangement())) return null;
                }
                if (t == null) return null;
                Vue v = vues[i];
                if (v == null || v.texture != t || v.libre != g) vues[i] = v = new Vue(forme, t, i, g, couleur);
                return v;
            }
        }
    }

    ModeleObjet(Modeles.Fiche fiche) {
        this.fiche = fiche;
        face = new Porte(fiche.forme(), fiche.texture(), fiche.teintes(), false, fiche.forme().affichage());
        dos = fiche.dos() != null ? new Porte(fiche.dos(), fiche.textureDos(), fiche.teintes(), true, fiche.dos().affichage())
            : fiche.forme().auDos() != null ? new Porte(fiche.forme(), fiche.texture(), fiche.teintes(), false, fiche.forme().auDos()) : null;
    }

    ModeleObjet sur(ItemModel duJeu) {
        this.duJeu = duJeu;
        return this;
    }

    /** Son auteur a réglé une pose pour le dos ou l'étui. */
    boolean portable() { return dos != null && dos.affichage.containsKey(ItemDisplayContext.HEAD); }

    /**
     * L'objet de face dans cette couleur ({@link Teintes#AUCUNE} : la sienne) ; null tant qu'il n'y a rien à montrer.
     *
     * @param porteur numéro du joueur : pendant qu'une couleur se charge, il garde celle d'avant
     */
    Vue vue(int couleur, int porteur) { return face.vue(image(face), couleur, porteur); }

    /** Les deux versions dans cette couleur sont-elles chargées ? Sinon, elles le seront. */
    boolean preparer(int couleur) {
        boolean pret = face.vue(0, couleur, PERSONNE) != null;
        return (dos == null || dos.vue(0, couleur, PERSONNE) != null) && pret;
    }

    private int image(Porte p) { return p.images() == 1 ? 0 : (int) (Util.getMillis() / (50L * fiche.ticks()) % p.images()); }

    private int couleur(ItemStack objet) {
        DyedItemColor c = fiche.teintes() == null ? null : objet.get(DataComponents.DYED_COLOR);
        return c == null ? Teintes.AUCUNE : c.rgb() & 0xFFFFFF;
    }

    @Override
    public void update(ItemStackRenderState sortie, ItemStack objet, ItemModelResolver resolveur, ItemDisplayContext ou,
                       @Nullable ClientLevel monde, @Nullable ItemOwner porteur, int graine) {
        ItemStackRenderStateAccessor etat = (ItemStackRenderStateAccessor) sortie;
        int avant = etat.reborn$couches();
        duJeu.update(sortie, objet, resolveur, ou, monde, porteur, graine);
        sortie.appendModelIdentityElement(this);
        // sur le corps d'un joueur (ancrage buste ou bassin) : la version portée, dans la pose « head » que son auteur a réglée
        LivingEntity qui = porteur == null ? null : porteur.asLivingEntity();
        boolean porte = ou == ItemDisplayContext.FIXED && portable() && qui != null;
        Porte p = porte ? dos : face;
        Vue vue = p.vue(image(p), couleur(objet), qui == null || ou == ItemDisplayContext.GUI ? PERSONNE : qui.getId() * 16 + ou.ordinal());
        if (vue != null) sortie.appendModelIdentityElement(vue);
        else if (p.perdue()) return;   // le modèle ordinaire, plutôt qu'un objet invisible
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
            if (vue.libre != null) {
                // mêmes sommets, même nuanceur : même profondeur au bit près, et le jeu accepte l'égalité ; l'ordre 1 passe après
                Identifier libre = vue.libre.carte();
                file.order(1).submitCustomGeometry(pile, eclat ? RenderTypes.itemCutoutGlint(libre) : RenderTypes.itemCutout(libre),
                    (pose, t) -> dessiner(vue, pose.pose(), t, lumiere, surcouche, vue.couleur));
            }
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
