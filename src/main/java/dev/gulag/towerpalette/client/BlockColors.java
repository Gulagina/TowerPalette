package dev.gulag.towerpalette.client;

import dev.gulag.towerpalette.mixin.SpriteContentsAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;

import java.util.HashMap;
import java.util.Map;

/** Colore medio della texture di un blocco, in ABGR come lo vuole NativeImage. */
public final class BlockColors {
    private static final Map<BlockState, Integer> CACHE = new HashMap<>();

    private BlockColors() {}

    public static int abgr(BlockState state) { return CACHE.computeIfAbsent(state, BlockColors::average); }

    public static int argb(BlockState state) {
        int c = abgr(state);
        return c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF;
    }

    private static int average(BlockState state) {
        if (state.isOf(Blocks.WATER)) return 0xFFE4763F;
        var contents = MinecraftClient.getInstance().getBlockRenderManager().getModels().getModelParticleSprite(state).getContents();
        NativeImage img = ((SpriteContentsAccessor) contents).towerpalette$image();
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = 0; y < contents.getHeight(); y++) {
            for (int x = 0; x < contents.getWidth(); x++) {
                int c = img.getColor(x, y), a = c >>> 24;
                r += (long) (c & 0xFF) * a;
                g += (long) (c >> 8 & 0xFF) * a;
                b += (long) (c >> 16 & 0xFF) * a;
                n += a;
            }
        }
        if (n == 0) return 0xFF808080;
        return 0xFF000000 | (int) (b / n) << 16 | (int) (g / n) << 8 | (int) (r / n);
    }

    /** Scurisce un colore ABGR. */
    public static int shade(int c, double k) {
        return 0xFF000000 | (int) ((c >> 16 & 0xFF) * k) << 16 | (int) ((c >> 8 & 0xFF) * k) << 8 | (int) ((c & 0xFF) * k);
    }
}
