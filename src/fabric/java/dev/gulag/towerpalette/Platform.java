package dev.gulag.towerpalette;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;

import java.nio.file.Path;

/** Fabric. La versione Forge ha una classe con gli stessi metodi. */
public final class Platform {
    private Platform() {}

    public static Path configDir() { return FabricLoader.getInstance().getConfigDir(); }

    public static String modVersion() {
        return FabricLoader.getInstance().getModContainer(TowerPaletteMod.MOD_ID).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    public static boolean serverHasMod() { return ClientPlayNetworking.canSend(TowerPaletteMod.CHANNEL); }

    public static void sendToServer(String text) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(text, TowerPaletteMod.MAX_REQUEST);
        ClientPlayNetworking.send(TowerPaletteMod.CHANNEL, buf);
    }

    public static void sendToClient(ServerPlayerEntity player, String text) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(text, TowerPaletteMod.MAX_RESPONSE);
        ServerPlayNetworking.send(player, TowerPaletteMod.CHANNEL, buf);
    }
}
