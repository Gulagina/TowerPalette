package dev.gulag.towerpalette.client;

import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.CompiledPattern.Frame;
import dev.gulag.towerpalette.core.PatternDef;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/** Miniature dei pattern: un pixel per blocco. I pavimenti sono visti dall'alto, i muri srotolati. */
public final class PatternPreview {
    public static final int SIZE = 32;
    private static final int MAX_CACHED = 256;
    private static final Map<String, Identifier> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static int counter;

    private PatternPreview() {}

    public static void draw(DrawContext c, PatternDef p, int x, int y, int size) {
        c.drawTexture(texture(p), x, y, size, size, 0, 0, SIZE, SIZE, SIZE, SIZE);
    }

    private static Identifier texture(PatternDef p) {
        StringBuilder key = new StringBuilder(p.kind).append('|').append(p.coords).append('|').append(p.base);
        p.rules.forEach(r -> key.append('|').append(r.when).append('|').append(r.blocks));
        Identifier id = CACHE.get(key.toString());
        if (id != null) return id;
        var textures = MinecraftClient.getInstance().getTextureManager();
        if (CACHE.size() >= MAX_CACHED) {
            var oldest = CACHE.entrySet().iterator();
            textures.destroyTexture(oldest.next().getValue());
            oldest.remove();
        }
        id = new Identifier(TowerPaletteMod.MOD_ID, "preview/" + counter++);
        textures.registerTexture(id, new NativeImageBackedTexture(image(p)));
        CACHE.put(key.toString(), id);
        return id;
    }

    private static NativeImage image(PatternDef def) {
        NativeImage img = new NativeImage(SIZE, SIZE, false);
        CompiledPattern pattern;
        try {
            pattern = new CompiledPattern(def);
        } catch (IllegalArgumentException e) {
            for (int j = 0; j < SIZE; j++) for (int i = 0; i < SIZE; i++) img.setColor(i, j, (i + j) / 4 % 2 == 0 ? 0xFF202080 : 0xFF101040);
            return img;
        }
        boolean floor = "floor".equals(def.kind);
        double half = (SIZE - 1) / 2.0, radius = floor ? half : 29;
        Frame frame = new Frame(0, 0, 0, SIZE - 1, radius, 1, 0, 0, 0);
        for (int j = 0; j < SIZE; j++) {
            for (int i = 0; i < SIZE; i++) {
                BlockState s;
                if (floor) {
                    boolean inside = Math.hypot(i - half, j - half) <= half + 0.5;
                    s = inside ? pattern.sample(frame, i - half, 0, j - half, true) : null;
                } else {
                    double t = (i - half) / radius;
                    s = pattern.sample(frame, Math.cos(t) * radius, SIZE - 1 - j, Math.sin(t) * radius, false);
                }
                boolean check = (i / 4 + j / 4) % 2 == 0;
                img.setColor(i, j, s != null ? BlockColors.abgr(s) : floor ? 0xFF1A1310 : check ? 0xFF707070 : 0xFF606060);
            }
        }
        return img;
    }
}
