package dev.gulag.towerpalette.forge;

import dev.gulag.towerpalette.client.SettingsScreen;
import dev.gulag.towerpalette.client.TowerClient;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Mai caricata su un server dedicato. */
final class ForgeClient {
    private ForgeClient() {}

    static void receive(String text) { TowerClient.receive(text); }

    static void init() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        bus.addListener((RegisterKeyMappingsEvent e) -> e.register(TowerClient.OPEN));
        bus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(TowerClient::started));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> { if (e.phase == TickEvent.Phase.END) TowerClient.tick(); });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> TowerClient.disconnected());
        MinecraftForge.EVENT_BUS.addListener((GameShuttingDownEvent e) -> TowerClient.stopping());
        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> TowerClient.commands(e.getDispatcher()));
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((client, parent) -> new SettingsScreen(parent)));
    }
}
