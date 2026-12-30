package fr.reborn.hud.modele;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.reborn.hud.cosmetic.CosmeticFeatureRenderer;
import fr.reborn.hud.cosmetic.CosmeticTransform;
import fr.reborn.hud.cosmetic.RemoteCosmetics;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.SlotItem;
import fr.reborn.hud.modele.Forme.Os;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelType;

import java.util.Map;
import java.util.UUID;

/** Qui porte quelle armure, et ce qu'elle change autour d'elle : couches du skin, bras à la première personne, dos et étui. */
public final class Armures {

    private static final RenderStateDataKey<ModeleObjet> PORTEE = RenderStateDataKey.create(() -> "reborn armure");
    /** La même, dans sa couleur, prête à dessiner ; absente tant que rien n'est chargé. */
    private static final RenderStateDataKey<ModeleObjet.Vue> VUE = RenderStateDataKey.create(() -> "reborn armure, vue");

    private Armures() {}

    /** L'armure de ce joueur, dans l'ordre des autres cosmétiques : essai en boutique, sac local, puis ce que le serveur annonce. */
    private static SlotItem portee(UUID joueur) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && joueur.equals(mc.player.getUUID())) {
            SlotItem essai = CosmeticFeatureRenderer.ESSAI.get(CosmeticSlot.ARMURE);
            if (essai != null) return essai;
            if (InventoryData.fromServer()) {
                Map<CosmeticSlot, SlotItem> porte = InventoryData.get().equipped();
                return porte == null ? null : porte.get(CosmeticSlot.ARMURE);
            }
        }
        Map<CosmeticSlot, RemoteCosmetics.Remote> tous = RemoteCosmetics.get(joueur);
        RemoteCosmetics.Remote r = tous == null ? null : tous.get(CosmeticSlot.ARMURE);
        return r == null ? null : r.item();
    }

    private static ModeleObjet modele(SlotItem objet) {
        return objet == null || objet.model == null ? null : Modeles.armure(objet.toStack().get(DataComponents.ITEM_MODEL));
    }

    /** L'armure de ce joueur dans sa couleur ; pour soi, celle qu'on essaie dans l'écran Teinture passe devant. */
    private static ModeleObjet.Vue vue(ModeleObjet a, SlotItem objet, Avatar joueur) {
        Integer essai = CosmeticFeatureRenderer.APERCU_TEINTE.isEmpty() || joueur != Minecraft.getInstance().player ? null
            : CosmeticFeatureRenderer.APERCU_TEINTE.get(CosmeticSlot.ARMURE);
        int couleur = essai == null ? objet.dye : essai;
        return a.vue(couleur < 0 ? Teintes.AUCUNE : couleur, joueur.getId() * 16 + 15);
    }

    /** Fin de l'extraction de l'état d'un joueur : note son armure et retire la seconde couche du skin là où elle couvre. */
    public static void retenir(Avatar joueur, AvatarRenderState etat) {
        SlotItem objet = portee(joueur.getUUID());
        ModeleObjet a = modele(objet);
        ModeleObjet.Vue vue = a == null || etat.isInvisible ? null : vue(a, objet, joueur);
        etat.setData(PORTEE, a);
        etat.setData(VUE, vue);
        if (vue == null) return;   // pas encore chargée : le skin reste entier
        boolean[] couvre = a.fiche.forme().armure().couvre;
        etat.showJacket &= !couvre[Os.BUSTE.ordinal()];
        etat.showRightSleeve &= !couvre[Os.BRAS_DROIT.ordinal()];
        etat.showLeftSleeve &= !couvre[Os.BRAS_GAUCHE.ordinal()];
        etat.showRightPants &= !couvre[Os.JAMBE_DROITE.ordinal()];
        etat.showLeftPants &= !couvre[Os.JAMBE_GAUCHE.ordinal()];
    }

    static ModeleObjet.Vue vue(AvatarRenderState etat) { return etat.getData(VUE); }

    /** Un sac, une épée au dos ou un étui passe par-dessus la cuirasse au lieu d'y entrer. */
    public static void ecarter(AvatarRenderState etat, CosmeticSlot ou, CosmeticTransform t, PoseStack pile) {
        if (ou != CosmeticSlot.DOS && ou != CosmeticSlot.ARME) return;
        if (t.anchor != CosmeticTransform.Anchor.TORSO && t.anchor != CosmeticTransform.Anchor.PELVIS) return;
        ModeleObjet a = etat.getData(PORTEE);
        if (a == null) return;
        ArmureForme f = a.fiche.forme().armure();
        // sans saut quand on déplace l'objet : le recul s'annule au passage d'un côté à l'autre
        if (t.anchor == CosmeticTransform.Anchor.TORSO || ou == CosmeticSlot.DOS) pile.translate(0, 0, f.dos * Math.clamp(1 + t.posZ * 10, -1, 1));
        else {
            // à la hanche, l'arme s'écarte de côté ; aux reins, vers l'arrière ; entre les deux, un peu des deux
            float cote = Math.clamp((Math.abs(t.posX) - 0.125f) * 16, 0, 1);
            pile.translate(f.hanche * Math.signum(t.posX) * cote, 0, f.dos * Math.clamp(t.posZ * 10, -1, 1) * (1 - cote));
        }
    }

    /* ================================================================ première personne, bras du jeu */

    private static ModeleObjet.Vue laMienne() {
        var moi = Minecraft.getInstance().player;
        SlotItem objet = moi == null ? null : portee(moi.getUUID());
        ModeleObjet a = modele(objet);
        return a == null ? null : vue(a, objet, moi);
    }

    public static boolean couvreMonBras(boolean droit) {
        ModeleObjet.Vue a = laMienne();
        return a != null && a.forme().armure().couvre[(droit ? Os.BRAS_DROIT : Os.BRAS_GAUCHE).ordinal()];
    }

    public static void monBras(PoseStack pile, SubmitNodeCollector file, int lumiere, ModelPart bras, boolean droit, PlayerModel modele) {
        ModeleObjet.Vue vue = laMienne();
        if (vue == null) return;
        boolean mince = Minecraft.getInstance().player.getSkin().model() == PlayerModelType.SLIM;
        ArmurePose pose = ArmureCouche.reserver();
        pose.lireBras(pile.last().pose(), bras, droit ? Os.BRAS_DROIT : Os.BRAS_GAUCHE);
        ArmureCouche.envoyer(pile, file, vue, pose, mince, lumiere, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0);
    }
}
