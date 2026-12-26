package dev.gulag.towerpalette.client;

import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.Tower;
import dev.gulag.towerpalette.server.TowerServer;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Spaccato della torre reale: taglio al centro, guardando verso +Z.
 * Per ogni pixel conserva il primo blocco visibile, cosi' il pattern del segmento scelto si ricolora all'istante.
 */
final class SectionView {
    private static final Identifier ID = new Identifier(TowerPaletteMod.MOD_ID, "section");
    private static final long SCAN_NANOS = 4_000_000;

    final int width, height, x0, yTop;
    private final double cz;
    private final int depthMax;
    private final BlockState[] states;
    private final short[] depth;
    private final boolean[] floor;
    private final NativeImageBackedTexture texture;
    private int row;
    private boolean colorDirty = true;

    SectionView(Tower t) {
        int r = t.radius + 1;
        for (Tower.Segment s : t.segments) r = Math.max(r, s.radius + 1);
        x0 = (int) Math.floor(t.cx) - r;
        width = 2 * r + 1;
        yTop = t.yMax;
        height = t.yMax - t.yMin + 1;
        cz = t.cz;
        depthMax = r;
        states = new BlockState[width * height];
        depth = new short[width * height];
        floor = new boolean[width * height];
        texture = new NativeImageBackedTexture(width, height, true);
        MinecraftClient.getInstance().getTextureManager().registerTexture(ID, texture);
    }

    boolean matches(Tower t) {
        int r = t.radius + 1;
        for (Tower.Segment s : t.segments) r = Math.max(r, s.radius + 1);
        return x0 == (int) Math.floor(t.cx) - r && width == 2 * r + 1 && yTop == t.yMax && height == t.yMax - t.yMin + 1 && cz == t.cz;
    }

    void close() { MinecraftClient.getInstance().getTextureManager().destroyTexture(ID); }

    void rescan() { row = 0; }

    void recolor() { colorDirty = true; }

    void draw(DrawContext c, Tower t, @Nullable Tower.Segment selected, String surface, int x, int y, int w, int h) {
        scan();
        if (colorDirty) paint(t, selected, surface);
        c.drawTexture(ID, x, y, w, h, 0, 0, width, height, width, height);
    }

    private void scan() {
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null || row >= height) return;
        long end = System.nanoTime() + SCAN_NANOS;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        while (row < height && System.nanoTime() < end) {
            for (int i = 0; i < width; i++) {
                int k = row * width + i;
                states[k] = null;
                for (int d = 0; d <= depthMax; d++) {
                    pos.set(x0 + i, yTop - row, (int) Math.floor(cz) + d);
                    BlockState s = world.getBlockState(pos);
                    if (s.isAir()) continue;
                    states[k] = s;
                    depth[k] = (short) d;
                    floor[k] = TowerServer.isFloor(world, pos);
                    break;
                }
            }
            row++;
        }
        colorDirty = true;
    }

    private void paint(Tower t, @Nullable Tower.Segment sel, String surface) {
        colorDirty = false;
        ClientWorld world = MinecraftClient.getInstance().world;
        var img = texture.getImage();
        if (world == null || img == null) return;
        CompiledPattern pattern = null, floors = null;
        LongOpenHashSet fixed = new LongOpenHashSet(); // anelli e contorno non cambiano con il pattern
        for (Tower.Trim r : t.trims) for (int i = 0; i < r.size(); i++) fixed.add(BlockPos.asLong(r.x(i), r.y, r.z(i)));
        Set<Block> mask = Set.of(), applied = Set.of();
        List<Tower.Segment> above = sel == null ? List.of() : t.above(sel);
        if (sel != null) {
            try {
                floors = new CompiledPattern(sel.floorPattern);
                pattern = new CompiledPattern(sel.pattern);
                mask = TowerServer.blockSet(sel.mask);
                applied = TowerServer.blockSet(sel.applied);
            } catch (IllegalArgumentException e) {
                pattern = null; // formula in corso di scrittura: mostra il mondo com'e'
            }
        }
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int j = 0; j < height; j++) {
            int y = yTop - j;
            for (int i = 0; i < width; i++) {
                int k = j * width + i;
                BlockState s = states[k];
                if (s == null) { img.setColor(i, j, 0); continue; }
                if (pattern != null && y >= sel.y0 && y <= sel.y1) {
                    pos.set(x0 + i, y, (int) Math.floor(cz) + depth[k]);
                    double d = Math.hypot(pos.getX() - t.cx, pos.getZ() - t.cz);
                    boolean right = floor[k] ? !surface.equals("wall") : !surface.equals("floor");
                    if (right && !fixed.contains(pos.asLong()) && d < sel.radius + 0.5 && !Tower.covered(above, y, d, floor[k])
                            && TowerServer.paintable(world, pos, s, mask, applied)) {
                        BlockState p = (floor[k] ? floors : pattern).sample(sel.frame(t), pos.getX(), y, pos.getZ(), floor[k]);
                        if (p != null) s = p;
                    }
                }
                // Il taglio e' piu' chiaro del fondo, cosi' la sagoma della torre si legge.
                img.setColor(i, j, BlockColors.shade(BlockColors.abgr(s), depth[k] == 0 ? 1 : 0.72 - 0.25 * depth[k] / depthMax));
            }
        }
        texture.upload();
    }
}
