package fr.reborn.hud.armes;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Greffons sur Reborn Combat ({@code reborn-hud.armes.mixins.json}) : appliqués seulement s'il est installé. Chargé avant
 * le jeu : aucune classe de Minecraft ni du mod ici.
 */
public final class ArmesMixins implements IMixinConfigPlugin {

    private final boolean installe = FabricLoader.getInstance().isModLoaded("reborn-combat");

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String cible, String mixin) { return installe; }
    @Override public void acceptTargets(Set<String> miennes, Set<String> autres) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String cible, ClassNode noeud, String mixin, IMixinInfo info) { }
    @Override public void postApply(String cible, ClassNode noeud, String mixin, IMixinInfo info) { }
}
