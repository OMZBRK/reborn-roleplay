package fr.reborn.hud.mixin;

import fr.reborn.hud.camera.RebornCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un joueur que le serveur replace en le retournant garde sa vue et son corps dans le même sens
 * ({@link RebornCamera#replace}). Premier appel sur le fil du réseau : ignoré, le jeu rejoue la méthode sur le sien.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerCameraMixin {

    @Unique private float reborn$lacetAvant;

    @Inject(method = "handleMovePlayer(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V", at = @At("HEAD"))
    private void reborn$avantReplacement(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && Minecraft.getInstance().isSameThread()) reborn$lacetAvant = p.getYRot();
    }

    @Inject(method = "handleMovePlayer(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V", at = @At("TAIL"))
    private void reborn$apresReplacement(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) RebornCamera.INSTANCE.replace(reborn$lacetAvant, p.getYRot(), p.getXRot());
    }
}
