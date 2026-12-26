package dev.gulag.towerpalette;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;

import java.io.IOException;
import java.io.InputStream;

/** Differenze di Minecraft 1.20.4, uguali per tutti i loader. L'altra versione ha una classe con gli stessi metodi. */
public final class McVersion {
    private McVersion() {}

    public static NbtCompound readNbt(InputStream in) throws IOException { return NbtIo.readCompressed(in, NbtSizeTracker.ofUnlimitedBytes()); }

    /** Le schematic incluse usano i nomi della 1.20.4. */
    public static String blockName(String id) { return id; }
}
