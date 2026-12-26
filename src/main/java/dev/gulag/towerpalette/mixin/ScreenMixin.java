package dev.gulag.towerpalette.mixin;

import dev.gulag.towerpalette.client.mcp.McpServer;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In singleplayer il menu di pausa ferma il server: mentre l'IA lavora il gioco deve continuare. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @Inject(method = "shouldPause", at = @At("HEAD"), cancellable = true)
    private void towerpalette$keepRunning(CallbackInfoReturnable<Boolean> cir) {
        if (McpServer.isBusy()) cir.setReturnValue(false);
    }
}
