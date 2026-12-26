package dev.gulag.towerpalette.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.gulag.towerpalette.Platform;
import dev.gulag.towerpalette.TowerPaletteMod;

import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/** config/towerpalette/config.json */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static Config instance;

    /** "en" o "it". Vuoto = quella di Minecraft, finche' non si sceglie. */
    public String language = "";
    public boolean mcpEnabled = false;
    public int mcpPort = 25599;
    /** Chi conosce il token puo' modificare il mondo. */
    public String mcpToken = newToken();
    /** Programma usato da /ai. */
    public List<String> agentCommand = List.of("claude");

    public static Path dir() { return Platform.configDir().resolve(TowerPaletteMod.MOD_ID); }

    public static Config get() {
        if (instance == null) {
            instance = new Config();
            Path file = dir().resolve("config.json");
            if (Files.exists(file)) {
                try {
                    Config read = GSON.fromJson(Files.readString(file), Config.class);
                    if (read != null) instance = read;
                } catch (IOException | JsonParseException e) {
                    TowerPaletteMod.LOGGER.error("config.json is unreadable, using defaults", e);
                }
            }
            if (instance.mcpToken == null || instance.mcpToken.length() < 16) instance.mcpToken = newToken();
            if (instance.mcpPort < 1024 || instance.mcpPort > 65535) instance.mcpPort = 25599;
            if (instance.agentCommand == null || instance.agentCommand.isEmpty()) instance.agentCommand = List.of("claude");
            instance.save();
        }
        return instance;
    }

    public void save() {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve("config.json"), GSON.toJson(this));
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("Could not save config", e);
        }
    }

    public boolean italian() {
        return language == null || language.isEmpty() ? MinecraftClient.getInstance().options.language.startsWith("it") : language.equals("it");
    }

    public static String newToken() {
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public String url() { return "http://127.0.0.1:" + mcpPort + "/mcp"; }

    public String claudeCommand() {
        return "claude mcp add --transport http towerpalette " + url() + " --header \"Authorization: Bearer " + mcpToken + "\"";
    }

    public String mcpJson() {
        return "{\"mcpServers\":{\"towerpalette\":{\"type\":\"http\",\"url\":\"" + url() + "\",\"headers\":{\"Authorization\":\"Bearer " + mcpToken + "\"}}}}";
    }
}
