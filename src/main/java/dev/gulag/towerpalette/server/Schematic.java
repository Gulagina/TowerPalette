package dev.gulag.towerpalette.server;

import dev.gulag.towerpalette.McVersion;
import dev.gulag.towerpalette.core.BlockMix;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;

import java.io.IOException;
import java.io.InputStream;

import static dev.gulag.towerpalette.core.Lang.t;

/** Schematic Sponge v2 o v3 (.schem di WorldEdit). I blocchi di mod assenti vengono saltati. */
record Schematic(int width, int height, int length, BlockState[] palette, short[] blocks) {
    static Schematic load(String file) {
        try (InputStream in = Schematic.class.getResourceAsStream("/towerpalette/towers/" + file)) {
            if (in == null) throw new IllegalStateException(t("Missing schematic: ", "Schematic mancante: ") + file);
            NbtCompound root = McVersion.readNbt(in);
            if (root.contains("Schematic")) root = root.getCompound("Schematic");
            NbtCompound section = root.contains("Blocks") ? root.getCompound("Blocks") : root;
            NbtCompound names = section.getCompound("Palette");
            byte[] data = section.contains("Data") ? section.getByteArray("Data") : section.getByteArray("BlockData");
            BlockState[] palette = new BlockState[names.getSize()];
            for (String k : names.getKeys()) {
                try {
                    palette[names.getInt(k)] = BlockMix.parse(McVersion.blockName(k)).pick(0);
                } catch (IllegalArgumentException e) {
                    palette[names.getInt(k)] = null;
                }
            }
            int w = root.getShort("Width") & 0xFFFF, h = root.getShort("Height") & 0xFFFF, l = root.getShort("Length") & 0xFFFF;
            short[] blocks = new short[w * h * l];
            for (int i = 0, at = 0; i < blocks.length; i++) {
                int v = 0, shift = 0, b;
                do {
                    b = data[at++];
                    v |= (b & 127) << shift;
                    shift += 7;
                } while ((b & 128) != 0);
                blocks[i] = (short) v;
            }
            return new Schematic(w, h, l, palette, blocks);
        } catch (IOException | IndexOutOfBoundsException e) {
            throw new IllegalStateException(t("Unreadable schematic: ", "Schematic illeggibile: ") + file, e);
        }
    }

    /** Stato alla posizione relativa, o null se il blocco non esiste in questa installazione. */
    BlockState at(int x, int y, int z) { return palette[blocks[x + z * width + y * width * length]]; }
}
