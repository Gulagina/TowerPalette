package dev.gulag.towerpalette.devtest;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.world.gen.GeneratorOptions;

/** SOLO SVILUPPO: aprire un mondo cambia tra le versioni di Minecraft. */
final class DevWorld {
    private DevWorld() {}

    static void start(TitleScreen screen) {
        var loader = MinecraftClient.getInstance().createIntegratedServerLoader();
        AutoTest.start(() -> loader.createAndStart(AutoTest.worldName(), AutoTest.level(), new GeneratorOptions(1L, false, false), AutoTest::flat, screen),
                world -> loader.start(world, () -> {}));
    }
}
