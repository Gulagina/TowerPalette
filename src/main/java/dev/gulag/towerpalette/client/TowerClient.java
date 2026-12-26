package dev.gulag.towerpalette.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import dev.gulag.towerpalette.Platform;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.client.mcp.McpServer;
import dev.gulag.towerpalette.core.Lang;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;
import dev.gulag.towerpalette.core.Tower;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static dev.gulag.towerpalette.core.Lang.t;

/** Lato client: tasto, comandi e canale richiesta/risposta. Tutto sul thread del client. */
public final class TowerClient {
    private static final Map<Integer, CompletableFuture<JsonObject>> PENDING = new HashMap<>();
    private static int nextId;
    @Nullable private static Tower tower;
    /** Cresce a ogni risposta: le viste sanno quando ridisegnarsi. */
    private static int revision;

    /** Il tasto, da registrare all'avvio. Il nome e' la chiave in assets/towerpalette/lang e in options.txt: cambiarlo fa perdere il tasto scelto. */
    public static final KeyBinding OPEN = new KeyBinding("Apri editor torre", GLFW.GLFW_KEY_K, "TowerPalette");

    private TowerClient() {}

    public static void started() {
        Lang.client(Config.get().italian());
        if (Config.get().mcpEnabled) McpServer.start(); }

    public static void stopping() {
        AgentChat.stop();
        McpServer.stop();
    }

    public static void tick() {
        Lang.client(Config.get().italian()); // segue anche la lingua di Minecraft
        while (OPEN.wasPressed()) MinecraftClient.getInstance().setScreen(new TowerScreen()); }

    /** Risposta del server. Va chiamata sul thread del client, come tutto il resto qui. */
    public static void receive(String text) { receive(JsonParser.parseString(text).getAsJsonObject()); }

    public static void disconnected() {
        tower = null;
        revision++;
        List<CompletableFuture<JsonObject>> open = List.copyOf(PENDING.values());
        PENDING.clear();
        open.forEach(f -> f.complete(failure(t("World closed", "Mondo chiuso"))));
        AgentChat.stop();
    }

    /** Comandi del client. S e' il tipo di sorgente usato dal loader. */
    public static <S> void commands(CommandDispatcher<S> dispatcher) {
        // Lo schermo va aperto al tick dopo: la chat si chiude appena inviato il comando.
        dispatcher.register(TowerClient.<S>literal("tower")
                .executes(c -> { MinecraftClient.getInstance().send(() -> MinecraftClient.getInstance().setScreen(new TowerScreen())); return 1; })
                .then(TowerClient.<S>literal("undo").executes(c -> { command("undo"); return 1; }))
                .then(TowerClient.<S>literal("detect").executes(c -> { command("detect"); return 1; }))
                .then(TowerClient.<S>literal("apply").executes(c -> { command("apply"); return 1; }))
                .then(TowerClient.<S>literal("pattern").then(RequiredArgumentBuilder.<S, String>argument("name;base;rules;!", StringArgumentType.greedyString())
                        .executes(c -> { addPattern(StringArgumentType.getString(c, "name;base;rules;!")); return 1; }))));
        dispatcher.register(TowerClient.<S>literal("ai")
                .then(TowerClient.<S>literal("reset").executes(c -> { AgentChat.reset(); return 1; }))
                .then(TowerClient.<S>literal("stop").executes(c -> { AgentChat.stop(); return 1; }))
                .then(RequiredArgumentBuilder.<S, String>argument("request", StringArgumentType.greedyString())
                        .executes(c -> { AgentChat.ask(StringArgumentType.getString(c, "request")); return 1; })));
    }

    private static <S> LiteralArgumentBuilder<S> literal(String name) { return LiteralArgumentBuilder.literal(name); }

    private static void addPattern(String text) {
        try {
            int before = PatternLibrary.custom().size();
            PatternDef p = PatternLibrary.addCompact(text);
            boolean added = PatternLibrary.custom().size() > before;
            chat("Pattern \"" + p.name + "\" " + (added ? t("added", "aggiunto") : t("already there", "già presente")) + t(": press K, choose a segment and open Pattern", ": premi K, scegli un segmento e apri Pattern"), true);
        } catch (IllegalArgumentException | IllegalStateException e) {
            chat(t("Pattern not added. ", "Pattern non aggiunto. ") + e.getMessage(), false);
        }
    }

    private static void command(String op) {
        JsonObject o = op(op);
        if (op.equals("apply")) o.addProperty("id", "all");
        request(o).thenAccept(r -> chat(r.get("message").getAsString(), r.get("ok").getAsBoolean()));
    }

    private static void receive(JsonObject o) {
        if (o.has("tower")) tower = Presets.GSON.fromJson(o.get("tower"), Tower.class);
        else if (o.get("ok").getAsBoolean() && !o.has("text")) tower = null;
        revision++;
        CompletableFuture<JsonObject> f = PENDING.remove(o.get("req").getAsInt());
        if (f != null) f.complete(o);
        if (MinecraftClient.getInstance().currentScreen instanceof TowerScreen s) s.towerChanged();
    }

    @Nullable public static Tower tower() { return tower; }

    public static int revision() { return revision; }

    public static JsonObject op(String name) {
        JsonObject o = new JsonObject();
        o.addProperty("op", name);
        return o;
    }

    public static JsonObject op(String name, String id) {
        JsonObject o = op(name);
        o.addProperty("id", id);
        return o;
    }

    private static JsonObject failure(String message) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("message", message);
        return o;
    }

    /** Invia un'operazione al server. Il risultato arriva sempre, anche per gli errori, con ok e message. */
    public static CompletableFuture<JsonObject> request(JsonObject req) {
        if (MinecraftClient.getInstance().player == null) return CompletableFuture.completedFuture(failure(t("Join a world first", "Entra prima in un mondo")));
        if (!Platform.serverHasMod()) {
            return CompletableFuture.completedFuture(failure(t("This server does not have the TowerPalette mod", "Questo server non ha la mod TowerPalette")));
        }
        int id = nextId++;
        req.addProperty("req", id);
        req.addProperty("lang", Lang.italian() ? "it" : "en");
        String text = req.toString();
        if (text.getBytes(StandardCharsets.UTF_8).length > TowerPaletteMod.MAX_REQUEST) {
            return CompletableFuture.completedFuture(failure(t("Request too large", "Richiesta troppo grande")));
        }
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        PENDING.put(id, f);
        Platform.sendToServer(text);
        return f;
    }

    public static void chat(String message, boolean ok) {
        MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(Text.literal("[TowerPalette] ").formatted(Formatting.AQUA)
                .append(Text.literal(message).formatted(ok ? Formatting.WHITE : Formatting.RED)));
    }
}
