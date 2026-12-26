package dev.gulag.towerpalette.client.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.gulag.towerpalette.Platform;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.client.Config;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static dev.gulag.towerpalette.core.Lang.t;

/** Server MCP (Streamable HTTP, senza sessioni) raggiungibile solo da questo PC e solo con il token. */
public final class McpServer {
    private static final List<String> VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");
    private static final int MAX_BODY = 1 << 20;
    private static final long BUSY_TAIL_NANOS = 3_000_000_000L;
    private static final AtomicInteger ACTIVE = new AtomicInteger();
    private static volatile long lastCall = System.nanoTime() - BUSY_TAIL_NANOS;

    @Nullable private static HttpServer http;
    @Nullable private static ExecutorService pool;

    private McpServer() {}

    /** @return null se parte, altrimenti il motivo per cui non parte */
    @Nullable
    public static synchronized String start() {
        if (http != null) return null;
        int port = Config.get().mcpPort;
        try {
            http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("MCP did not start on port {}", port, e);
            return t("Port ", "Porta ") + port + t(" is not available: ", " non disponibile: ") + e.getMessage();
        }
        pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "TowerPalette MCP");
            t.setDaemon(true);
            return t;
        });
        http.setExecutor(pool);
        http.createContext("/mcp", McpServer::serve);
        http.start();
        TowerPaletteMod.LOGGER.info("MCP running at {}", Config.get().url());
        return null;
    }

    public static synchronized void stop() {
        if (http != null) http.stop(0);
        if (pool != null) pool.shutdownNow();
        http = null;
        pool = null;
    }

    public static synchronized boolean running() { return http != null; }

    /** Vero mentre l'IA usa uno strumento e per qualche secondo dopo. */
    public static boolean isBusy() { return ACTIVE.get() > 0 || System.nanoTime() - lastCall < BUSY_TAIL_NANOS; }

    private static void serve(HttpExchange x) {
        try (x) {
            String host = x.getRequestHeaders().getFirst("Host");
            // Le pagine web mandano sempre Origin sulle POST: nessun client MCP legittimo qui e' un browser.
            if (host == null || !host.matches("(127\\.0\\.0\\.1|localhost)(:\\d+)?") || x.getRequestHeaders().containsKey("Origin")) {
                send(x, 403, null);
                return;
            }
            String auth = x.getRequestHeaders().getFirst("Authorization");
            byte[] expected = ("Bearer " + Config.get().mcpToken).getBytes(StandardCharsets.UTF_8);
            if (auth == null || !MessageDigest.isEqual(auth.getBytes(StandardCharsets.UTF_8), expected)) {
                send(x, 401, null);
                return;
            }
            if (!x.getRequestMethod().equals("POST")) {
                send(x, 405, null);
                return;
            }
            byte[] body = x.getRequestBody().readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) {
                send(x, 413, null);
                return;
            }
            JsonObject req;
            try {
                req = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (JsonParseException | IllegalStateException e) {
                send(x, 400, error(JsonNull.INSTANCE, -32700, t("Invalid JSON", "JSON non valido")));
                return;
            }
            if (!req.has("id") || !req.has("method")) { // notifica o risposta
                send(x, 202, null);
                return;
            }
            send(x, 200, answer(req));
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.debug("MCP connection closed", e);
        }
    }

    private static JsonObject answer(JsonObject req) {
        JsonElement id = req.get("id");
        JsonObject params = req.has("params") && req.get("params").isJsonObject() ? req.getAsJsonObject("params") : new JsonObject();
        JsonObject result = new JsonObject();
        switch (req.get("method").getAsString()) {
            case "initialize" -> {
                String wanted = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : "";
                result.addProperty("protocolVersion", VERSIONS.contains(wanted) ? wanted : VERSIONS.get(0));
                JsonObject caps = new JsonObject(), info = new JsonObject();
                caps.add("tools", new JsonObject());
                info.addProperty("name", TowerPaletteMod.MOD_ID);
                info.addProperty("version", Platform.modVersion());
                result.add("capabilities", caps);
                result.add("serverInfo", info);
                result.addProperty("instructions", McpTools.INSTRUCTIONS);
            }
            case "ping" -> { }
            case "tools/list" -> result.add("tools", McpTools.list());
            case "tools/call" -> {
                if (!params.has("name")) return error(id, -32602, t("Missing name", "Manca name"));
                JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject() ? params.getAsJsonObject("arguments") : new JsonObject();
                ACTIVE.incrementAndGet();
                try {
                    result = McpTools.call(params.get("name").getAsString(), args);
                } finally {
                    lastCall = System.nanoTime();
                    ACTIVE.decrementAndGet();
                }
            }
            default -> { return error(id, -32601, t("Unknown method", "Metodo sconosciuto")); }
        }
        JsonObject out = new JsonObject();
        out.addProperty("jsonrpc", "2.0");
        out.add("id", id);
        out.add("result", result);
        return out;
    }

    private static JsonObject error(JsonElement id, int code, String message) {
        JsonObject e = new JsonObject(), out = new JsonObject();
        e.addProperty("code", code);
        e.addProperty("message", message);
        out.addProperty("jsonrpc", "2.0");
        out.add("id", id);
        out.add("error", e);
        return out;
    }

    private static void send(HttpExchange x, int code, @Nullable JsonObject body) throws IOException {
        if (body == null) {
            x.sendResponseHeaders(code, -1);
            return;
        }
        byte[] b = body.toString().getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json");
        x.sendResponseHeaders(code, b.length);
        x.getResponseBody().write(b);
    }
}
