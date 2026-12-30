package fr.reborn.hud.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.SlotItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feature renderer (couche de rendu) qui affiche les <b>cosmétiques ÉQUIPÉS</b> du
 * personnage actif sur le corps du joueur, chacun avec son propre modèle d'item
 * Nexo réel et son placement (position / rotation / échelle / ancrage) éditable.
 *
 * <p><b>Pipeline 26.2 « submit ».</b> On surcharge
 * {@link #submit(PoseStack, SubmitNodeCollector, int, AvatarRenderState, float, float)}
 * (hérité de {@link RenderLayer}). Pour chaque cosmétique de
 * {@link InventoryData#get()}{@code .equipped()} : on reconstruit son
 * {@link ItemStack} ({@link SlotItem#toStack()}, qui pose déjà le
 * {@code DataComponents.ITEM_MODEL} Nexo), on résout son modèle monde via
 * {@link ItemModelResolver#updateForLiving} dans un {@link ItemStackRenderState}
 * réutilisable, on ancre le repère sur l'os de la partie du corps visée, on
 * applique le transform, puis on pousse l'item dans le
 * {@link SubmitNodeCollector} via {@link ItemStackRenderState#submit} — exactement
 * comme {@code CustomHeadLayer} rend l'item porté sur la tête.
 *
 * <p><b>Rendu local uniquement.</b> Les cosmétiques proviennent de l'inventaire du
 * personnage actif local ({@code InventoryData} = snapshot global) : on ne rend
 * donc que sur l'avatar du joueur local (comparaison {@code state.id}).
 *
 * <p><b>Transforms par-cosmétique, édition en direct.</b> Le placement de chaque
 * cosmétique est une instance mutable dédiée, indexée par son id
 * ({@link #cosmeticId}) dans {@link #LIVE}. L'éditeur ({@code RepositionScreen})
 * mute la MÊME instance → l'effet se voit immédiatement. Le placement persisté
 * (bouton « Enregistrer ») est rechargé paresseusement depuis
 * {@link CosmeticPresets#loadApplied(String)} au premier rendu.
 */
public class CosmeticFeatureRenderer extends RenderLayer<AvatarRenderState, PlayerModel> {

    /**
     * Transforms live indexés par id de cosmétique — partagés par tous les renderers
     * (default + slim) ET par l'éditeur (source unique). Muter une instance =
     * appliquer en direct.
     */
    private static final Map<String, CosmeticTransform> LIVE = new ConcurrentHashMap<>();
    /** Fin de clé d'un objet porté sur la tête : le même masque peut l'être au visage et dans le dos. Même règle au serveur. */
    private static final String TETE = "@tete";

    private static String cle(String id, boolean tete) { return tete ? id + TETE : id; }

    private static String sansTete(String cle) { return cle.endsWith(TETE) ? cle.substring(0, cle.length() - TETE.length()) : cle; }

    /** La clé de cet objet, là où il est porté, dans les placements par défaut du serveur ({@link PlacementsServeur}). */
    public static String cleServeur(String id, CosmeticTransform.Anchor emplacement) { return cle(id, emplacement == CosmeticTransform.Anchor.HEAD); }

    /**
     * Essai au tailleur (boutiques, 15/10) : cosmétiques 3D posés sur le joueur LOCAL pour lui seul, par-dessus ce qu'il
     * porte, le temps de l'écran ({@code BoutiqueScreen} vide la table en sortant). Jamais diffusé.
     */
    public static final Map<CosmeticSlot, SlotItem> ESSAI = new ConcurrentHashMap<>();

    /**
     * Aperçu de teinture (18/10, {@code TeintureScreen}) : couleur RGB posée sur le cosmétique porté par le joueur LOCAL,
     * pour lui seul, le temps de l'écran ({@link #ORIGINE} = sans teinte : couleur par défaut du modèle). Jamais diffusé.
     */
    public static final Map<CosmeticSlot, Integer> APERCU_TEINTE = new ConcurrentHashMap<>();
    public static final int ORIGINE = -2;

    public CosmeticFeatureRenderer(RenderLayerParent<AvatarRenderState, PlayerModel> parent,
                                   EntityModelSet models) {
        super(parent);
    }

    /**
     * Identifiant stable d'un cosmétique : son modèle Nexo (par-modèle, ex.
     * {@code reborn:masque_hannya}) si présent, sinon le nom du slot. Sert de clé
     * de transform commune au rendu et à l'éditeur.
     */
    public static String cosmeticId(CosmeticSlot slot, SlotItem item) {
        if (item != null && item.model != null && !item.model.isBlank()) return item.model;
        return slot != null ? slot.name().toLowerCase(Locale.ROOT) : "cosmetic";
    }

    /** Os d'ancrage par défaut d'un slot cosmétique (l'offset du transform couvre le reste). */
    public static CosmeticTransform.Anchor anchorForSlot(CosmeticSlot slot) {
        if (slot == null) return CosmeticTransform.Anchor.HEAD;
        return switch (slot) {
            case CHAPEAU, BANDEAU, MASQUE, BOUCLE -> CosmeticTransform.Anchor.HEAD;
            case HAUT, TENUE, MANTEAU, DOS, ARMURE -> CosmeticTransform.Anchor.TORSO;
            case CEINTURE, BAS, ARME -> CosmeticTransform.Anchor.PELVIS;
        };
    }

    /**
     * Placement par défaut d'un emplacement. L'arme à l'étui pend à la <b>hanche gauche</b> : garde sur la ceinture,
     * poignée vers l'avant et le haut, fourreau qui passe derrière (maquette 01_inventaire) ; les autres gardent le
     * défaut de leur ancrage.
     */
    public static CosmeticTransform defautPour(CosmeticSlot slot) {
        if (slot == CosmeticSlot.ARME) {
            return new CosmeticTransform(CosmeticTransform.Anchor.PELVIS, 0.30f, 0f, 0.10f, 0f, 90f, -12f, 0.85f);
        }
        return CosmeticTransform.defaultFor(anchorForSlot(slot));
    }

    /**
     * Défaut propre à un modèle, avant celui de l'emplacement (18/10). Les emplacements de tête prennent le placement
     * du casque vanilla ({@link CosmeticTransform#casque()}) : bon d'office pour tout modèle réglé pour
     * {@code display.head} (bandeau_ninja, masque_hannya, akatsuki_hat). L'oreillette radio (générée par script, centrée
     * dans son bloc) irait au milieu de la tête : elle est posée sur l'oreille droite. Un placement enregistré par le
     * joueur, puis celui du serveur, restent prioritaires ({@link #defaut}).
     *
     * @param tete porté sur la tête : un masque réglé aussi pour le dos y garde sa pose de casque
     */
    private static CosmeticTransform defautModele(String id, boolean tete) {
        if (id == null) return null;
        String chemin = id.substring(id.indexOf(':') + 1);
        if (chemin.equals("oreillette") || chemin.equals("item/oreillette")) {
            return new CosmeticTransform(CosmeticTransform.Anchor.HEAD, -0.27f, -0.05f, 0.0f, 180f, 180f, 0f, 0.625f);
        }
        return tete ? null : fr.reborn.hud.modele.Modeles.placementPorte(id);   // objets du pack réglés pour le corps
    }

    /** Placements par défaut (jamais ceux du joueur), pour les autres joueurs qui n'ont rien réglé. */
    private static final Map<String, CosmeticTransform> DEFAUTS = new ConcurrentHashMap<>();
    /** Dernière table du serveur prise en compte ({@link PlacementsServeur#version}). */
    private static int serveurVu;

    /**
     * Placement d'un objet tant que le joueur n'a rien réglé (copie) : celui du serveur (« Par défaut pour tous » du
     * staff), sinon celui du modèle, sinon celui de l'emplacement.
     */
    public static CosmeticTransform defaut(String id, CosmeticSlot slot) {
        return defaut(id, surLaTete(slot), () -> defautPour(slot));
    }

    private static CosmeticTransform defaut(String id, boolean tete, java.util.function.Supplier<CosmeticTransform> emplacement) {
        CosmeticTransform t = PlacementsServeur.get(cle(id, tete));
        if (t == null) t = defautModele(id, tete);
        return t != null ? t : emplacement.get();
    }

    private static boolean surLaTete(CosmeticSlot slot) { return anchorForSlot(slot) == CosmeticTransform.Anchor.HEAD; }

    /**
     * Placement en cours d'un objet du joueur local : <b>le sien, sinon {@link #defaut}</b>. Instance partagée : l'outil de
     * placement la modifie, le rendu suit.
     */
    public static CosmeticTransform live(String id, CosmeticSlot slot) {
        return live(id, surLaTete(slot), () -> defautPour(slot));
    }

    /** Idem pour un objet sans emplacement connu. */
    public static CosmeticTransform live(String id, CosmeticTransform.Anchor defaultAnchor) {
        return live(id, defaultAnchor == CosmeticTransform.Anchor.HEAD, () -> CosmeticTransform.defaultFor(defaultAnchor));
    }

    private static CosmeticTransform live(String id, boolean tete, java.util.function.Supplier<CosmeticTransform> emplacement) {
        suivreServeur();
        return LIVE.computeIfAbsent(cle(id, tete), k -> {
            CosmeticTransform mien = CosmeticPresets.loadApplied(id);
            if (mien == null) mien = RemoteCosmetics.mien(id);
            return mien != null ? mien : defaut(id, tete, emplacement);
        });
    }

    /** Le joueur vient d'enregistrer {@code t} pour ce modèle : porté ailleurs aussi, il y sera relu. */
    public static void enregistre(String id, CosmeticTransform t) {
        LIVE.entrySet().removeIf(e -> e.getValue() != t && sansTete(e.getKey()).equals(id));
    }

    /** Nouvelle table du serveur, ou placements du joueur renvoyés par lui : relit ce que le joueur n'a pas réglé lui-même (l'outil ouvert garde ses instances). */
    private static void suivreServeur() {
        int v = PlacementsServeur.version() + RemoteCosmetics.version();
        if (v == serveurVu || RepositionMode.INSTANCE.isActive()) return;
        serveurVu = v;
        DEFAUTS.clear();
        LIVE.keySet().removeIf(k -> CosmeticPresets.loadApplied(sansTete(k)) == null);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                       AvatarRenderState state, float yRot, float xRot) {
        if (state.isSpectator) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        Entity ent = mc.level.getEntity(state.id);
        if (!(ent instanceof LivingEntity living)) return;

        ItemModelResolver resolver = mc.getItemModelResolver();
        PlayerModel model = this.getParentModel();

        // Joueur LOCAL avec sac déjà poussé : source autoritaire locale (InventoryData
        // + placement local via live() = aperçu direct de l'éditeur).
        boolean isLocal = state.id == mc.player.getId();
        if (isLocal && !ESSAI.isEmpty()) {
            for (Map.Entry<CosmeticSlot, SlotItem> e : ESSAI.entrySet()) {
                renderCosmetic(poseStack, collector, light, state, model, resolver, living, e.getKey(), e.getValue(), null);
            }
        }
        if (isLocal && InventoryData.fromServer()) {
            Map<CosmeticSlot, SlotItem> equipped = InventoryData.get().equipped();
            if (equipped == null || equipped.isEmpty()) return;
            for (Map.Entry<CosmeticSlot, SlotItem> e : equipped.entrySet()) {
                if (ESSAI.containsKey(e.getKey())) continue;   // la pièce essayée remplace celle de l'emplacement
                SlotItem porte = e.getValue();
                Integer apercu = APERCU_TEINTE.isEmpty() || porte == null ? null : APERCU_TEINTE.get(e.getKey());
                if (apercu != null) porte = porte.avecTeinte(apercu == ORIGINE ? -1 : apercu);
                renderCosmetic(poseStack, collector, light, state, model, resolver, living,
                    e.getKey(), porte, null);
            }
            return;
        }

        // Autres joueurs — ET joueur local tant que le sac n'a pas été poussé au spawn
        // (évite d'avoir à ouvrir l'inventaire pour voir ses propres cosmétiques). Le
        // store vient du broadcast serveur reborn:cosmetics ; le placement (transform)
        // reçu est appliqué tel quel → tout le monde voit le MÊME positionnement.
        Map<CosmeticSlot, RemoteCosmetics.Remote> remote = RemoteCosmetics.get(ent.getUUID());
        if (remote == null || remote.isEmpty()) return;
        for (Map.Entry<CosmeticSlot, RemoteCosmetics.Remote> e : remote.entrySet()) {
            RemoteCosmetics.Remote r = e.getValue();
            if (r == null) continue;
            renderCosmetic(poseStack, collector, light, state, model, resolver, living,
                e.getKey(), r.item(), r.transform());
        }
    }

    /**
     * Rend un cosmétique équipé sur l'avatar. {@code override} = placement reçu du
     * serveur (autres joueurs / repli local) ; {@code null} = rien de réglé : le sien pour le joueur local
     * ({@link #live}, modifié par l'outil de placement), {@link #defaut} pour les autres.
     */
    private void renderCosmetic(PoseStack poseStack, SubmitNodeCollector collector, int light,
                                AvatarRenderState state, PlayerModel model, ItemModelResolver resolver,
                                LivingEntity living, CosmeticSlot slot, SlotItem item,
                                CosmeticTransform override) {
        if (slot == null || item == null || slot == CosmeticSlot.ARMURE) return;   // l'armure a sa couche (ArmureCouche)
        ItemStack stack = item.toStack();
        if (stack == null || stack.isEmpty()) return;

        String id = cosmeticId(slot, item);
        CosmeticTransform t = override != null ? override : placement(id, slot, living);
        ItemDisplayContext ctx = displayContextFor(t.anchor);

        // Instance par rendu (plus de champ partagé par slot) : plusieurs avatars
        // sont rendus dans la même frame et le collector « submit » peut différer
        // le rendu — réutiliser une même ItemStackRenderState corromprait l'affichage.
        ItemStackRenderState rs = new ItemStackRenderState();
        resolver.updateForLiving(rs, stack, ctx, living);
        if (rs.isEmpty()) return;

        poseStack.pushPose();
        anchorPose(model, state, t.anchor, poseStack);
        fr.reborn.hud.modele.Armures.ecarter(state, slot, t, poseStack);
        poseStack.translate(t.posX, t.posY, t.posZ);
        if (t.rotX != 0f) poseStack.rotate(Axis.XP.rotationDegrees(t.rotX));
        if (t.rotY != 0f) poseStack.rotate(Axis.YP.rotationDegrees(t.rotY));
        if (t.rotZ != 0f) poseStack.rotate(Axis.ZP.rotationDegrees(t.rotZ));
        poseStack.scale(t.scale, t.scale, t.scale);

        rs.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        Matrix4f pose = RepositionMode.INSTANCE.enPlacement() ? new Matrix4f(poseStack.last().pose()) : null;
        poseStack.popPose();
        if (pose != null) AncrageReel.capter(id, t, pose, stack, resolver, living, model, state, poseStack);
    }

    private static CosmeticTransform placement(String id, CosmeticSlot slot, LivingEntity porteur) {
        if (porteur == Minecraft.getInstance().player) return live(id, slot);
        suivreServeur();
        return DEFAUTS.computeIfAbsent(cle(id, surLaTete(slot)), k -> defaut(id, slot));
    }

    /** Contexte d'affichage adapté à l'os : {@code HEAD} pour la tête/cou, {@code FIXED} sinon. */
    static ItemDisplayContext displayContextFor(CosmeticTransform.Anchor anchor) {
        return switch (anchor) {
            case HEAD, NECK -> ItemDisplayContext.HEAD;
            default -> ItemDisplayContext.FIXED;
        };
    }

    /**
     * Ancre le repère sur l'os choisi (main = translateToHand ; sinon le ModelPart
     * le plus proche via translateAndRotate — qui reproduit son pose animé — puis un
     * petit offset en BLOCS le long de l'os pour cibler la zone voulue ; Y est
     * orienté vers le BAS après translateAndRotate).
     */
    static void anchorPose(PlayerModel model, AvatarRenderState state,
                                   CosmeticTransform.Anchor anchor, PoseStack poseStack) {
        switch (anchor) {
            case RIGHT_HAND -> model.translateToHand(state, HumanoidArm.RIGHT, poseStack);
            case LEFT_HAND  -> model.translateToHand(state, HumanoidArm.LEFT, poseStack);
            case HEAD       -> { model.head.translateAndRotate(poseStack); poseStack.translate(0f, -0.15f, 0f); }
            case NECK       -> model.head.translateAndRotate(poseStack); // pivot de la tête = base du cou
            case TORSO      -> { model.body.translateAndRotate(poseStack); poseStack.translate(0f, 0.35f, 0f); }
            case PELVIS     -> { model.body.translateAndRotate(poseStack); poseStack.translate(0f, 0.70f, 0f); }
            case RIGHT_ARM  -> model.rightArm.translateAndRotate(poseStack);
            case LEFT_ARM   -> model.leftArm.translateAndRotate(poseStack);
        }
    }
}
