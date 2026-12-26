package dev.gulag.towerpalette;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.io.InputStream;

/** Differenze di Minecraft 1.20.1, uguali per tutti i loader. L'altra versione ha una classe con gli stessi metodi. */
public final class McVersion {
    private McVersion() {}

    public static NbtCompound readNbt(InputStream in) throws IOException { return NbtIo.readCompressed(in); }

    /** Le schematic incluse usano i nomi della 1.20.4: l'erba bassa ha cambiato nome dopo la 1.20.1. */
    public static String blockName(String id) { return id.equals("minecraft:short_grass") ? "minecraft:grass" : id; }
}
