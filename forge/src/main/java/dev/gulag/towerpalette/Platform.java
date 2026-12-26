package dev.gulag.towerpalette;

import net.minecraft.client.MinecraftClient;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

/** Forge. La versione Fabric ha una classe con gli stessi metodi. */
public final class Platform {
    private static final String PROTOCOL = "1";
    private static SimpleChannel channel;

    private record Request(String text) {}

    private record Response(String text) {}

    private Platform() {}

    /** @param onResponse gestisce le risposte, sul thread del client */
    public static void registerChannel(Consumer<String> onResponse) {
        // Chi non ha la mod puo' comunque collegarsi: l'editor lo dice quando si apre.
        channel = NetworkRegistry.newSimpleChannel(TowerPaletteMod.CHANNEL, () -> PROTOCOL,
                NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));
        channel.registerMessage(0, Request.class, (m, buf) -> buf.writeString(m.text, TowerPaletteMod.MAX_REQUEST),
                buf -> new Request(buf.readString(TowerPaletteMod.MAX_REQUEST)), (m, context) -> {
                    ServerPlayerEntity player = context.get().getSender();
                    context.get().enqueueWork(() -> TowerPaletteMod.receive(player, m.text));
                    context.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(1, Response.class, (m, buf) -> buf.writeString(m.text, TowerPaletteMod.MAX_RESPONSE),
                buf -> new Response(buf.readString(TowerPaletteMod.MAX_RESPONSE)), (m, context) -> {
                    context.get().enqueueWork(() -> onResponse.accept(m.text));
                    context.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static Path configDir() { return FMLPaths.CONFIGDIR.get(); }

    public static String modVersion() {
        return ModList.get().getModContainerById(TowerPaletteMod.MOD_ID).map(m -> m.getModInfo().getVersion().toString()).orElse("?");
    }

    public static boolean serverHasMod() {
        var handler = MinecraftClient.getInstance().getNetworkHandler();
        return handler != null && channel.isRemotePresent(handler.getConnection());
    }

    public static void sendToServer(String text) { channel.sendToServer(new Request(text)); }

    public static void sendToClient(ServerPlayerEntity player, String text) { channel.send(PacketDistributor.PLAYER.with(() -> player), new Response(text)); }
}
