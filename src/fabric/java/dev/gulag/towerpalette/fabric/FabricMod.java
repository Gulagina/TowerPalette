package dev.gulag.towerpalette.fabric;

import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.server.TowerServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class FabricMod implements ModInitializer {
    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(TowerServer::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> TowerServer.stop());
        ServerTickEvents.END_SERVER_TICK.register(s -> TowerServer.tick());
        ServerPlayNetworking.registerGlobalReceiver(TowerPaletteMod.CHANNEL, (server, player, handler, buf, sender) -> {
            String text = buf.readString(TowerPaletteMod.MAX_REQUEST);
            server.execute(() -> TowerPaletteMod.receive(player, text));
        });
    }
}
