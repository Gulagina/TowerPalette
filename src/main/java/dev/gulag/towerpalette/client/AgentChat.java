package dev.gulag.towerpalette.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.client.mcp.McpServer;
import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static dev.gulag.towerpalette.core.Lang.t;

/**
 * /ai: passa la richiesta a Claude Code installato sul PC, collegato solo agli strumenti di questa mod.
 * Nessuno strumento per file o comandi di sistema e' disponibile all'agente.
 */
public final class AgentChat {
    private static final int TIMEOUT_MINUTES = 15;
    @Nullable private static Process running;
    @Nullable private static String session;

    private AgentChat() {}

    public static void ask(String prompt) {
        if (running != null) {
            TowerClient.chat(t("The AI is still working. /ai stop to stop it", "L'IA sta ancora lavorando. /ai stop per fermarla"), false);
            return;
        }
        String error = McpServer.start();
        if (error != null) {
            TowerClient.chat(error, false);
            return;
        }
        Config cfg = Config.get();
        List<String> cmd = new ArrayList<>(cfg.agentCommand);
        Path mcp = Config.dir().resolve("agent-mcp.json");
        // La richiesta passa da stdin, mai dalla riga di comando.
        cmd.addAll(List.of("-p", "--output-format", "json", "--strict-mcp-config", "--mcp-config", mcp.toAbsolutePath().toString(),
                "--tools", "", "--allowedTools", "mcp__towerpalette", "--setting-sources", "project"));
        if (session != null) cmd.addAll(List.of("--resume", session));
        Process p;
        try {
            Files.writeString(mcp, cfg.mcpJson());
            p = new ProcessBuilder(cmd).directory(Config.dir().toFile()).redirectError(Config.dir().resolve("agent-error.log").toFile()).start();
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("Agent did not start", e);
            TowerClient.chat(t("Cannot find \"", "Non trovo \"") + cfg.agentCommand.get(0) + t("\". Install Claude Code or fix agentCommand in config/towerpalette/config.json", "\". Installa Claude Code o correggi agentCommand in config/towerpalette/config.json"), false);
            return;
        }
        running = p;
        TowerClient.chat(t("You: ", "Tu: ") + prompt, true);
        TowerClient.chat(t("The AI is working...", "L'IA sta lavorando..."), true);
        Thread t = new Thread(() -> {
            String out = "";
            try {
                try (var in = p.getOutputStream()) { in.write(prompt.getBytes(StandardCharsets.UTF_8)); }
                p.onExit().orTimeout(TIMEOUT_MINUTES, TimeUnit.MINUTES).exceptionally(e -> { kill(p); return p; });
                out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                p.waitFor();
            } catch (IOException e) {
                TowerPaletteMod.LOGGER.warn("Agent interrupted", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String result = out;
            MinecraftClient.getInstance().execute(() -> finished(p, result));
        }, "TowerPalette AI");
        t.setDaemon(true);
        t.start();
    }

    private static void finished(Process p, String out) {
        if (running != p) return; // fermato
        running = null;
        try {
            JsonObject o = JsonParser.parseString(out).getAsJsonObject();
            boolean failed = o.has("is_error") && o.get("is_error").getAsBoolean();
            if (o.has("session_id") && !failed) session = o.get("session_id").getAsString();
            String answer = o.has("result") ? o.get("result").getAsString() : t("Finished with no answer", "Finito senza risposta");
            for (String line : answer.split("\\R")) if (!line.isBlank()) TowerClient.chat(t("AI: ", "IA: ") + line, !failed);
        } catch (JsonParseException | IllegalStateException e) {
            session = null;
            TowerClient.chat(t("The AI did not answer. Details in config/towerpalette/agent-error.log", "L'IA non ha risposto. Dettagli in config/towerpalette/agent-error.log"), false);
        }
    }

    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    public static void stop() {
        Process p = running;
        if (p == null) return;
        running = null;
        kill(p);
        if (MinecraftClient.getInstance().player != null) TowerClient.chat(t("AI stopped", "IA fermata"), true);
    }

    public static void reset() {
        stop();
        session = null;
        TowerClient.chat(t("New conversation with the AI", "Nuova conversazione con l'IA"), true);
    }
}
