package dev.famjam.radiofm.fabric.mixin;

import dev.famjam.radiofm.client.OwnAudioClient;
import dev.famjam.radiofm.network.RadioAudioEndPacket;
import dev.famjam.radiofm.network.RadioAudioPacket;
import dev.famjam.radiofm.network.RadioTrackPacket;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * RU: звук разбираем прямо на сетевом потоке: через основной кадры ждали бы отрисовку. У NeoForge для этого
 *     есть HandlerThread.NETWORK, Fabric API всегда передаёт пакет на основной поток
 * US: audio is handled right on the network thread: through the main one frames would wait for rendering.
 *     NeoForge has HandlerThread.NETWORK for this, Fabric API always hands a packet to the main thread
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {

    @Inject(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V",
            at = @At("HEAD"), cancellable = true)
    private void radiofm$onPayload(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        CustomPacketPayload payload = packet.payload();
        if (payload instanceof RadioAudioPacket audio) {
            OwnAudioClient.onAudio(audio);
            ci.cancel();
        } else if (payload instanceof RadioTrackPacket track) {
            OwnAudioClient.onTrack(track);
            ci.cancel();
        } else if (payload instanceof RadioAudioEndPacket end) {
            OwnAudioClient.onEnd(end);
            ci.cancel();
        }
    }
}
