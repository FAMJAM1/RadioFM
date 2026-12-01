package dev.famjam.radiofm.fabric;

import dev.famjam.radiofm.RadioFM;
import dev.famjam.radiofm.command.RadioCommands;
import dev.famjam.radiofm.config.ClientConfig;
import dev.famjam.radiofm.config.ServerConfig;
import dev.famjam.radiofm.events.RadioEvents;
import dev.famjam.radiofm.network.AdjustRangePacket;
import dev.famjam.radiofm.network.OpenRadioScreenPacket;
import dev.famjam.radiofm.network.RadioAudioEndPacket;
import dev.famjam.radiofm.network.RadioAudioPacket;
import dev.famjam.radiofm.network.RadioControlPacket;
import dev.famjam.radiofm.network.RadioServerHandlers;
import dev.famjam.radiofm.network.RadioStatusPacket;
import dev.famjam.radiofm.network.RadioTrackPacket;
import dev.famjam.radiofm.network.SaveRadioPacket;
import dev.famjam.radiofm.network.ToggleHandRadioPacket;
import dev.famjam.radiofm.radio.RadioItem;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.fml.config.ModConfig;

public final class RadioFMFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        NeoForgeConfigRegistry.INSTANCE.register(RadioFM.MODID, ModConfig.Type.SERVER, ServerConfig.SPEC, RadioFM.MODID + "-server.toml");
        NeoForgeConfigRegistry.INSTANCE.register(RadioFM.MODID, ModConfig.Type.CLIENT, ClientConfig.SPEC, RadioFM.MODID + "-client.toml");
        RadioFM.init();

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.REDSTONE_BLOCKS)
                .register(entries -> entries.accept(RadioItem.createDefault()));

        registerPayloads();
        registerEvents();
    }

    private static void registerPayloads() {
        PayloadTypeRegistry.playS2C().register(OpenRadioScreenPacket.TYPE, OpenRadioScreenPacket.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RadioStatusPacket.TYPE, RadioStatusPacket.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RadioAudioPacket.TYPE, RadioAudioPacket.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RadioTrackPacket.TYPE, RadioTrackPacket.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RadioAudioEndPacket.TYPE, RadioAudioEndPacket.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(SaveRadioPacket.TYPE, SaveRadioPacket.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(RadioControlPacket.TYPE, RadioControlPacket.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(ToggleHandRadioPacket.TYPE, ToggleHandRadioPacket.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(AdjustRangePacket.TYPE, AdjustRangePacket.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SaveRadioPacket.TYPE,
                (packet, ctx) -> RadioServerHandlers.handleSave(packet, ctx.player()));
        ServerPlayNetworking.registerGlobalReceiver(RadioControlPacket.TYPE,
                (packet, ctx) -> RadioServerHandlers.handleControl(packet, ctx.player()));
        ServerPlayNetworking.registerGlobalReceiver(ToggleHandRadioPacket.TYPE,
                (packet, ctx) -> RadioServerHandlers.handleToggleHandRadio(ctx.player()));
        ServerPlayNetworking.registerGlobalReceiver(AdjustRangePacket.TYPE,
                (packet, ctx) -> RadioServerHandlers.handleAdjustRange(packet, ctx.player()));
    }

    private static void registerEvents() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                RadioEvents.onRightClickBlock(player, level, hand, hit.getBlockPos())
                        ? InteractionResult.CONSUME : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) ->
                RadioEvents.onRightClickItem(player, level, hand)
                        ? InteractionResultHolder.consume(player.getItemInHand(hand))
                        : InteractionResultHolder.pass(player.getItemInHand(hand)));
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !RadioEvents.onBannedBreak(player, level, pos));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // RU: у Fabric нет события тика игрока | US: Fabric has no player tick event
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                RadioEvents.onPlayerTick(player);
            }
            RadioEvents.onServerTick(server);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) ->
                RadioEvents.onPlayerLoggedOut(listener.getPlayer()));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                RadioEvents.onDeath(player);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
                RadioCommands.register(dispatcher));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> RadioEvents.onServerStopping());
    }
}
