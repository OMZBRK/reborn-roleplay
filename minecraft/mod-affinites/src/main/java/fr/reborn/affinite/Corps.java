package fr.reborn.affinite;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Relève où sont vraiment les paumes de l'élève, une fois son modèle posé ; et le couvre de suie quand la flamme lui a sauté au visage. */
final class Corps extends RenderLayer<AvatarRenderState, PlayerModel> {

    private static final Identifier SUIE = Identifier.fromNamespaceAndPath("reborn-affinites", "textures/entity/suie.png");

    Corps(RenderLayerParent<AvatarRenderState, PlayerModel> rendu) { super(rendu); }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector lot, int lumiere, AvatarRenderState e, float lacet, float tangage) {
        Eleve n = Eleve.numero(e.id);
        if (n == null) return;
        n.paumeD = paume(pose, getParentModel().rightArm, -0.06f, n.coude(true));
        n.paumeG = paume(pose, getParentModel().leftArm, 0.06f, n.coude(false));
        n.mainsLe = System.currentTimeMillis();
        if (n.suie > 0.02f) lot.submitModel(getParentModel(), e, pose, RenderTypes.entityTranslucent(SUIE), lumiere, LivingEntityRenderer.getOverlayCoords(e, 0), Math.round(n.suie * 235) << 24 | 0xFFFFFF, null, e.outlineColor);
    }

    private Vec3 paume(PoseStack pose, ModelPart bras, float x, float pli) {
        Vec3 oeil = Minecraft.getInstance().gameRenderer.mainCamera().position();
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        bras.translateAndRotate(pose);
        pose.translate(x, 0.25f, 0);
        pose.rotate(Axis.XP.rotation(pli));
        Vector3f a = pose.last().pose().transformPosition(0, 0.36f, -0.06f, new Vector3f());
        pose.popPose();
        return new Vec3(a.x + oeil.x, a.y + oeil.y, a.z + oeil.z);
    }
}
