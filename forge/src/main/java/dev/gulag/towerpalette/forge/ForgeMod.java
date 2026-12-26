package dev.gulag.towerpalette.forge;

import dev.gulag.towerpalette.Platform;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.server.TowerServer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(TowerPaletteMod.MOD_ID)
public final class ForgeMod {
    public ForgeMod() {
        boolean client = FMLEnvironment.dist == Dist.CLIENT;
        Platform.registerChannel(text -> { if (client) ForgeClient.receive(text); });
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent e) -> TowerServer.start(e.getServer()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> TowerServer.stop());
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> { if (e.phase == TickEvent.Phase.END) TowerServer.tick(); });
        if (client) ForgeClient.init();
    }
}
