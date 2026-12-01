package dev.famjam.radiofm.fabric;

import dev.famjam.radiofm.ClientEventHandlers;
import dev.famjam.radiofm.RadioFM;
import dev.famjam.radiofm.client.OwnAudioClient;
import dev.famjam.radiofm.client.RadioConfigSection;
import dev.famjam.radiofm.network.OpenRadioScreenPacket;
import dev.famjam.radiofm.network.RadioAudioEndPacket;
import dev.famjam.radiofm.network.RadioAudioPacket;
import dev.famjam.radiofm.network.RadioStatusPacket;
import dev.famjam.radiofm.network.RadioTrackPacket;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.client.ConfigScreenFactoryRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

public final class RadioFMFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // RU: Fabric не читает render_type из модели, без этого прозрачное у антенны становится чёрным
        // US: Fabric does not read render_type from the model, without this the aerial's transparent pixels turn black
        BlockRenderLayerMap.INSTANCE.putBlock(RadioFM.RADIO_BLOCK.get(), RenderType.cutout());

        ConfigScreenFactoryRegistry.INSTANCE.register(RadioFM.MODID, (modId, parent) ->
                new ConfigurationScreen(modId, parent, (screen, type, config, title) -> new RadioConfigSection(screen, type, config, title)));

        ClientPlayNetworking.registerGlobalReceiver(OpenRadioScreenPacket.TYPE,
                (packet, ctx) -> ClientEventHandlers.openScreen(packet));
        ClientPlayNetworking.registerGlobalReceiver(RadioStatusPacket.TYPE,
                (packet, ctx) -> ClientEventHandlers.updateStatus(packet));
        // RU: звук перехватывает ClientCommonPacketListenerImplMixin ещё на сетевом потоке; без этих регистраций
        //     сервер не узнает, что клиент принимает такие пакеты
        // US: ClientCommonPacketListenerImplMixin takes the audio while still on the network thread; without these
        //     registrations the server does not learn that the client accepts such packets
        ClientPlayNetworking.registerGlobalReceiver(RadioAudioPacket.TYPE, (packet, ctx) -> OwnAudioClient.onAudio(packet));
        ClientPlayNetworking.registerGlobalReceiver(RadioTrackPacket.TYPE, (packet, ctx) -> OwnAudioClient.onTrack(packet));
        ClientPlayNetworking.registerGlobalReceiver(RadioAudioEndPacket.TYPE, (packet, ctx) -> OwnAudioClient.onEnd(packet));

        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientEventHandlers.onClientTick());
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> ClientEventHandlers.onLoggingOut());
    }
}
