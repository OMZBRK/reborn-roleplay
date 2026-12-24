package fr.reborn.hud.rendu;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Maillages du mod dessinés dans le monde <b>juste après l'eau translucide</b> (plis de la marche sur l'eau, halo de
 * méditation), sans passer par les files de rendu du jeu.
 *
 * <p>En 26.3 le monde entier tient dans une seule passe de rendu : tant qu'elle est ouverte, aucun tampon ne peut être
 * écrit ni aucune autre passe créée (l'événement Fabric {@code AFTER_TRANSLUCENT_TERRAIN} arrive au milieu, sans donner la
 * passe). D'où deux temps :
 * <ol>
 *   <li>{@code LevelRenderEvents.BEFORE_RENDER_PASS} : le mod remplit ses tampons et appelle {@link #ajouter} ;</li>
 *   <li>{@code LevelRendererDessinsMixin} : {@link #tirer} dans la passe du monde, au même rang qu'en 26.2 (après l'eau,
 *       avant les pseudos, les nuages et la pluie) ; avec la transparence améliorée, {@link #tirerApresMelange} dans une
 *       passe à part, une fois les couches mélangées.</li>
 * </ol>
 */
public final class DessinsDirects {

    private record Dessin(PreparedRenderType type, StagedVertexBuffer.ExecuteInfo maillage) {}

    private static final List<Dessin> ATTENTE = new ArrayList<>();

    private DessinsDirects() {}

    /** Hors de toute passe : retient un maillage déjà envoyé ({@code n} indices, index automatiques du type de rendu). */
    public static void ajouter(RenderType rt, GpuBuffer sommets, int n) {
        var seq = RenderSystem.getSequentialBuffer(rt.primitiveTopology());
        seq.getBuffer(n);
        ATTENTE.add(new Dessin(rt.prepare(),
                new StagedVertexBuffer.ExecuteInfo(sommets, null, seq.type(), 0, 0, n, rt.primitiveTopology())));
    }

    /** Dessine et oublie les maillages retenus, dans la passe ouverte du monde. */
    public static void tirer(RenderPass passe) {
        if (ATTENTE.isEmpty()) return;
        try {
            for (Dessin d : ATTENTE) d.type.drawFromBuffer(d.maillage, passe);
        } finally {
            ATTENTE.clear();
        }
    }

    /** Transparence améliorée : la passe du monde est fermée et ses couches sont mélangées, on en ouvre une. */
    public static void tirerApresMelange() {
        if (ATTENTE.isEmpty()) return;
        RenderTarget cible = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        try (RenderPass passe = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Reborn",
                cible.getColorTextureView(), Optional.empty(), cible.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(passe);
            tirer(passe);
        }
    }
}
