package dev.gulag.towerpalette.fabric;

import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.client.TowerClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(TowerClient.OPEN);
        ClientTickEvents.END_CLIENT_TICK.register(c -> TowerClient.tick());
        ClientPlayNetworking.registerGlobalReceiver(TowerPaletteMod.CHANNEL, (client, handler, buf, sender) -> {
            String text = buf.readString(TowerPaletteMod.MAX_RESPONSE);
            client.execute(() -> TowerClient.receive(text));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(TowerClient::disconnected));
        ClientLifecycleEvents.CLIENT_STARTED.register(c -> TowerClient.started());
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> TowerClient.stopping());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> TowerClient.commands(dispatcher));
    }
}
