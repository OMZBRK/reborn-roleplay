package fr.reborn.hud.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meteo.MeteoClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Météo « pluie » : il pleut partout (pas de neige ni de zone sèche selon le biome) tant que la météo est active. Quand Reborn
 * Light dessine la météo, les éclaboussures du jeu s'effacent ; le son de la pluie est tiré ensuite, à la même place et à la
 * même cadence, et la fumée des gouttes sur la lave ou les feux reste.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMeteoMixin {

    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void reborn$meteoPrecipitation(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
        if (MeteoClient.pluie3D()) cir.setReturnValue(Biome.Precipitation.RAIN);
        else if (MeteoClient.neige3D()) cir.setReturnValue(Biome.Precipitation.SNOW);   // blizzard : neige partout
    }

    @WrapWithCondition(method = "tickWeatherEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private boolean reborn$eclaboussures(ClientLevel level, ParticleOptions goutte, double x, double y, double z,
                                         double vx, double vy, double vz) {
        return goutte != ParticleTypes.RAIN || !LumiereLien.prendMeteo();
    }
}
