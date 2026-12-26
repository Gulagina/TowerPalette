package dev.gulag.towerpalette.devtest;

import dev.gulag.towerpalette.TowerPaletteMod;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** SOLO SVILUPPO (escluso dal jar): parte se esiste la variabile TP_AUTOTEST. */
@Mod.EventBusSubscriber(modid = TowerPaletteMod.MOD_ID, value = Dist.CLIENT)
public final class ForgeAutoTest {
    private ForgeAutoTest() {}

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Init.Post e) {
        if (System.getenv("TP_AUTOTEST") != null && e.getScreen() instanceof TitleScreen title) DevWorld.start(title);
    }
}
