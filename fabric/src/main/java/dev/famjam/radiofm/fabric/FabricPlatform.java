package dev.famjam.radiofm.fabric;

import dev.famjam.radiofm.RadioFM;
import dev.famjam.radiofm.platform.Platform;
import dev.famjam.radiofm.radio.RadioStation;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;
import java.util.function.Supplier;

public final class FabricPlatform implements Platform {

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public <R, T extends R> Supplier<T> register(Registry<R> registry, String name, Supplier<T> factory) {
        T value = Registry.register(registry, ResourceLocation.fromNamespaceAndPath(RadioFM.MODID, name), factory.get());
        return () -> value;
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public Optional<RadioStation> legacyStation(BlockEntity blockEntity) {
        return Optional.empty();
    }

    @Override
    public void removeLegacyStation(BlockEntity blockEntity) {
    }

    /**
     * RU: в чистой игре null падает; файл запретов радио мод пишет сам, и правила обновления данных хранилища
     *     команд его полей не касаются
     * US: null crashes in the plain game; the mod writes the radio ban file itself, and the command storage
     *     data fixes do not touch its fields
     */
    @Override
    public DataFixTypes savedDataFixType() {
        return DataFixTypes.SAVED_DATA_COMMAND_STORAGE;
    }
}
