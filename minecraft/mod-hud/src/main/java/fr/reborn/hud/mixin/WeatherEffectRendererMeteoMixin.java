package fr.reborn.hud.mixin;

import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meteo.MeteoClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Météo « pluie » : même dessin pixel art que la pluie du jeu, mais des gouttes blanc-bleu pâle et plus transparentes
 * ({@code textures/environment/pluie.png}) au lieu du bleu saturé. La pluie normale du jeu garde sa texture. Quand Reborn
 * Light dessine la météo, ni pluie ni neige du jeu : aucune colonne n'est relevée (l'état de l'image vient d'être remis à zéro).
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMeteoMixin {

    private static final Identifier REBORN$PLUIE = Identifier.fromNamespaceAndPath("reborn-hud", "textures/environment/pluie.png");
    private static final Identifier REBORN$VANILLE = Identifier.withDefaultNamespace("textures/environment/rain.png");

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void reborn$sansColonnes(ClientLevel level, float partial, Vec3 camera, WeatherRenderState etat, CallbackInfo ci) {
        if (LumiereLien.prendMeteo()) ci.cancel();
    }

    @Redirect(method = "prepare",
            at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETSTATIC,
                    target = "Lnet/minecraft/client/renderer/WeatherEffectRenderer;RAIN_LOCATION:Lnet/minecraft/resources/Identifier;"))
    private Identifier reborn$texturePluie() {
        return MeteoClient.pluie3D() ? REBORN$PLUIE : REBORN$VANILLE;
    }
}
