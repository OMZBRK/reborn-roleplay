package fr.reborn.hud.audit;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Greffon des bancs de mesure ({@code reborn-hud.banc.mixins.json}) : appliqué seulement si {@code REBORN_PERF_BANC},
 * {@code REBORN_LUMIERE_DEBUG} ou {@code REBORN_MODELES_DEBUG} est posé. Chez les joueurs, la boucle d'images du jeu n'est pas touchée. Chargé avant le
 * jeu : aucune classe de Minecraft ici.
 */
public final class BancMixins implements IMixinConfigPlugin {

    private final boolean banc = pose("REBORN_PERF_BANC") || pose("REBORN_LUMIERE_DEBUG") || pose("REBORN_MODELES_DEBUG");

    /** Variable posée, et pas à « 0 ». */
    static boolean pose(String variable) {
        String v = System.getenv(variable);
        return v != null && !v.isBlank() && !"0".equals(v.trim());
    }

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String cible, String mixin) { return banc; }
    @Override public void acceptTargets(Set<String> miennes, Set<String> autres) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String cible, ClassNode noeud, String mixin, IMixinInfo info) { }
    @Override public void postApply(String cible, ClassNode noeud, String mixin, IMixinInfo info) { }
}
