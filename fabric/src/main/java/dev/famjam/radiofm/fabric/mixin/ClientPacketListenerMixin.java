package dev.famjam.radiofm.fabric.mixin;

import dev.famjam.radiofm.ClientEventHandlers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** RU: смена измерения или возрождение: звуки старого мира стояли бы не там | US: dimension change or respawn: old-world sounds would sit in the wrong place */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "handleRespawn", at = @At("TAIL"))
    private void radiofm$onRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        ClientEventHandlers.onClone();
    }
}
