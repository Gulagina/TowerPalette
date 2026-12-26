package dev.gulag.towerpalette.client.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.client.PatternLibrary;
import dev.gulag.towerpalette.client.TowerClient;
import dev.gulag.towerpalette.client.TowerScreen;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;
import dev.gulag.towerpalette.core.Tower;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static dev.gulag.towerpalette.core.Lang.t;

/** Strumenti offerti all'IA. Passano dallo stesso canale e dagli stessi controlli della GUI. */
final class McpTools {
    /** Alcuni client tagliano le istruzioni a 2048 caratteri: qui l'essenziale, il resto in get_guide. */
    static final String INSTRUCTIONS = """
            TowerPalette is a Minecraft mod by Gulag to build and repaint DROPPER TOWERS: round hollow towers a player falls through, dodging obstacles. These tools act live on the world the player has open.
            You can: spawn a ready-made tower or detect an existing one; paint walls and floors with formula patterns; invent patterns from a description; add, move and remove obstacles; restyle hole rings and the spawn contour; fill areas; look around; undo.
            START: call get_guide once (what the mod is, menu, pattern recipes, the one-line /tower pattern command, troubleshooting), then get_state.
            Tower parts: SEGMENTS (height bands, separate wall and floor pattern), MODULES (movable obstacles: lava, slime, end rods, glass), TRIMS (borders that painting never touches: rings around holes, contour of the top segment, Spawn).
            Pattern: {name, kind: wall|floor, coords: center|raw|normal, base, rules:[{when, blocks}]}, max 6 rules, the LAST true rule wins.
            Variables: x y z, r (distance from axis), a (angle, radians), h (0 bottom..1 top), u v (unrolled wall, use periods 2,4,8,16). Blocks: "70%stone,30%andesite".
            set_segment only edits the project: call apply to change blocks. set_module needs place_module. Painting replaces only opaque full cubes.
            Check with view_slice or screenshot before and after. undo reverts the last world change. Ask before replacing a tower, clearing modules or fill mode=all.
            To give the player a pattern to share or paste, write a /tower pattern command as in get_guide.
            Answer in the player's language, briefly.""";

    private static final int TIMEOUT_SECONDS = 180;
    private static final String PATTERN_SCHEMA = """
            {"type":"object","properties":{"id":{"type":"string"},"name":{"type":"string"},"kind":{"type":"string","enum":["wall","floor"]},"coords":{"type":"string","enum":["center","raw","normal"]},"base":{"type":"string","description":"Blocks where no rule matches; empty keeps existing blocks"},"rules":{"type":"array","maxItems":6,"items":{"type":"object","properties":{"when":{"type":"string"},"blocks":{"type":"string"}},"required":["when","blocks"]}}},"required":["name","rules"]}""";

    private static final JsonArray TOOLS = new JsonArray();

    static {
        tool("get_guide", "The complete TowerPalette guide: what the mod is and can do, every menu, how to write patterns and /tower pattern commands, examples, common problems, limits. Read it once before helping.", "{}");
        tool("get_state", "Tower, segments, modules, player position and dimension.", "{}");
        tool("detect_tower", "Find center, radius and height of the tower around the player, create starter segments, and recognize existing obstacles as modules and rings/contour as trims. The player must stand inside it. replace=true discards the current segments and modules definitions.",
                "{\"replace\":{\"type\":\"boolean\"}}");
        tool("spawn_tower", "Build a ready-made tower centered on the player, only if this world has none. Presets: " + String.join(", ", Presets.towers().stream().map(p -> p.id() + " (" + p.name() + ")").toList()) + ".",
                "{\"preset\":{\"type\":\"string\"}}", "preset");
        tool("set_tower", "Set tower measures by hand. Creates starter segments if there is no tower.",
                "{\"cx\":{\"type\":\"number\"},\"cz\":{\"type\":\"number\"},\"radius\":{\"type\":\"integer\"},\"yMin\":{\"type\":\"integer\"},\"yMax\":{\"type\":\"integer\"}}");
        tool("list_patterns", "All presets: id, name, kind, custom or built in. With id, the full definition. Also lists color palettes.", "{\"id\":{\"type\":\"string\"}}");
        tool("save_pattern", "Create a custom preset, or update one by passing its id.", "{\"pattern\":" + PATTERN_SCHEMA + "}", "pattern");
        tool("delete_pattern", "Delete a custom preset.", "{\"id\":{\"type\":\"string\"}}", "id");
        tool("set_segment", "Create a segment (no id) or change one. Only the given fields change. Does not touch the world until apply. Segments may overlap: the thinner one wins.",
                "{\"id\":{\"type\":\"string\"},\"name\":{\"type\":\"string\"},\"y0\":{\"type\":\"integer\",\"description\":\"lowest Y\"},\"y1\":{\"type\":\"integer\",\"description\":\"highest Y\"},\"radius\":{\"type\":\"integer\"},"
                        + "\"surface\":{\"type\":\"string\",\"enum\":[\"all\",\"wall\",\"floor\"]},\"scale\":{\"type\":\"number\"},\"rotation\":{\"type\":\"number\",\"description\":\"degrees\"},\"soft\":{\"type\":\"number\",\"description\":\"edge blur in blocks, 0-8\"},\"seed\":{\"type\":\"integer\"},"
                        + "\"mask\":{\"type\":\"string\",\"description\":\"replaceable blocks, comma separated; empty = opaque full cubes\"},\"pattern_id\":{\"type\":\"string\"},\"pattern\":" + PATTERN_SCHEMA + ","
                        + "\"part\":{\"type\":\"string\",\"enum\":[\"all\",\"wall\",\"floor\"],\"description\":\"which pattern pattern_id, pattern, palette and layer_blocks change; default all\"},"
                        + "\"palette\":{\"type\":\"string\",\"description\":\"recolor with a named palette\"},\"layer_blocks\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"recolor: blocks for base, then each rule\"}}");
        tool("remove_segment", "Remove a segment definition; blocks stay.", "{\"id\":{\"type\":\"string\"}}", "id");
        tool("apply", "Paint a segment, or all of them, in the world. surface limits it to walls or floors. shell=true instead builds a new 1-thick cylinder wall in empty air at the segment radius.",
                "{\"id\":{\"type\":\"string\",\"description\":\"segment id or all\"},\"surface\":{\"type\":\"string\",\"enum\":[\"all\",\"wall\",\"floor\"]},\"shell\":{\"type\":\"boolean\"}}", "id");
        tool("set_module", "Create a module (no id) or change one. shape is a formula in normalized coordinates, r=1 at the module edge. Does not touch the world until place_module. To change Y of a placed module use move_module.",
                "{\"id\":{\"type\":\"string\"},\"name\":{\"type\":\"string\"},\"y\":{\"type\":\"integer\"},\"height\":{\"type\":\"integer\"},\"radius\":{\"type\":\"integer\"},\"blocks\":{\"type\":\"string\"},\"shape\":{\"type\":\"string\"}}");
        tool("place_module", "Build or rebuild a module in the world. Only fills air.", "{\"id\":{\"type\":\"string\"}}", "id");
        tool("move_module", "Move a module, and its blocks if placed, to another Y. Refused if the space is occupied.", "{\"id\":{\"type\":\"string\"},\"y\":{\"type\":\"integer\"}}", "id", "y");
        tool("capture_module", "Attach a module to blocks that already exist at its Y, height and radius, so it can be moved.", "{\"id\":{\"type\":\"string\"}}", "id");
        tool("remove_module", "Remove a module. clear=true also removes its blocks.", "{\"id\":{\"type\":\"string\"},\"clear\":{\"type\":\"boolean\"}}", "id");
        tool("reset_modules", "Put the original modules back at their original heights and remove added ones.", "{}");
        tool("set_trim", "Change the blocks of one trim (id) or of all hole rings in a segment (segment), and rebuild it. Stairs are oriented automatically, low step toward the tower center.",
                "{\"id\":{\"type\":\"string\"},\"segment\":{\"type\":\"string\"},\"blocks\":{\"type\":\"string\"}}", "blocks");
        tool("add_contour", "Build a new contour circle in the top segment (Spawn) at a Y and radius from the axis.",
                "{\"y\":{\"type\":\"integer\"},\"radius\":{\"type\":\"integer\"},\"blocks\":{\"type\":\"string\"}}", "y", "radius");
        tool("detect_contour", "Recognize the existing ledge rim of the Spawn as a contour.", "{}");
        tool("remove_trim", "Stop protecting a trim. Blocks it added in empty air are removed.", "{\"id\":{\"type\":\"string\"}}", "id");
        tool("fill", "Fill a box where formula is true (coordinates from box center). mode: air = only empty space (default), solid = only existing blocks, all. Use blocks=air to clear.",
                "{\"x1\":{\"type\":\"integer\"},\"y1\":{\"type\":\"integer\"},\"z1\":{\"type\":\"integer\"},\"x2\":{\"type\":\"integer\"},\"y2\":{\"type\":\"integer\"},\"z2\":{\"type\":\"integer\"},\"blocks\":{\"type\":\"string\"},\"formula\":{\"type\":\"string\"},\"coords\":{\"type\":\"string\",\"enum\":[\"center\",\"raw\",\"normal\"]},\"mode\":{\"type\":\"string\",\"enum\":[\"air\",\"solid\",\"all\"]}}",
                "x1", "y1", "z1", "x2", "y2", "z2", "blocks");
        tool("view_slice", "Text map of the real blocks on a plane. axis z or x = vertical section, y = floor plan. Defaults to the whole tower through its axis. a = horizontal range, b = vertical range (z range for axis y).",
                "{\"axis\":{\"type\":\"string\",\"enum\":[\"x\",\"y\",\"z\"]},\"at\":{\"type\":\"integer\"},\"a0\":{\"type\":\"integer\"},\"a1\":{\"type\":\"integer\"},\"b0\":{\"type\":\"integer\"},\"b1\":{\"type\":\"integer\"},\"step\":{\"type\":\"integer\"}}", "axis");
        tool("screenshot", "Picture of what the player sees. show_menu=true keeps the open menu and HUD in the picture. After teleport use delay_ms 2000 so chunks load.",
                "{\"show_menu\":{\"type\":\"boolean\"},\"delay_ms\":{\"type\":\"integer\"}}");
        tool("teleport", "Move the player, for example to look at the result. yaw: 0 south, 90 west, 180 north, -90 east. pitch: 90 down.",
                "{\"x\":{\"type\":\"number\"},\"y\":{\"type\":\"number\"},\"z\":{\"type\":\"number\"},\"yaw\":{\"type\":\"number\"},\"pitch\":{\"type\":\"number\"}}", "x", "y", "z");
        tool("undo", "Undo the last world change.", "{}");
        tool("open_menu", "Open the tower menu for the player, optionally with a segment or module selected.", "{\"id\":{\"type\":\"string\"}}");
    }

    private McpTools() {}

    private static void tool(String name, String description, String properties, String... required) {
        JsonObject schema = new JsonObject(), t = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", JsonParser.parseString(properties));
        JsonArray req = new JsonArray();
        for (String r : required) req.add(r);
        if (!req.isEmpty()) schema.add("required", req);
        t.addProperty("name", name);
        t.addProperty("description", description);
        t.add("inputSchema", schema);
        TOOLS.add(t);
    }

    static JsonArray list() { return TOOLS; }

    /** Chiamato dal thread HTTP: esegue sul thread del client e aspetta il risultato. */
    static JsonObject call(String name, JsonObject args) {
        MinecraftClient client = MinecraftClient.getInstance();
        try {
            return client.submit(() -> run(client, name, args)).thenCompose(f -> f).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (!(cause instanceof IllegalArgumentException || cause instanceof IllegalStateException)) TowerPaletteMod.LOGGER.error("Tool {} failed", name, cause);
            return text(String.valueOf(cause.getMessage()), true);
        } catch (TimeoutException e) {
            return text(t("No answer within ", "Nessuna risposta entro ") + TIMEOUT_SECONDS + t(" seconds: the edit may still be running, check with view_slice", " secondi: la modifica puo' essere ancora in corso, controlla con view_slice"), true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return text(t("Interrupted", "Interrotto"), true);
        }
    }

    private static JsonObject text(String s, boolean error) {
        JsonObject c = new JsonObject();
        c.addProperty("type", "text");
        c.addProperty("text", s);
        return content(c, error);
    }

    private static JsonObject content(JsonObject item, boolean error) {
        JsonArray list = new JsonArray();
        list.add(item);
        JsonObject o = new JsonObject();
        o.add("content", list);
        if (error) o.addProperty("isError", true);
        return o;
    }

    private static CompletableFuture<JsonObject> done(String s) { return CompletableFuture.completedFuture(text(s, false)); }

    private static CompletableFuture<JsonObject> server(String op, JsonObject args) {
        JsonObject o = args.deepCopy();
        o.addProperty("op", op);
        return TowerClient.request(o).thenApply(r -> {
            boolean ok = r.get("ok").getAsBoolean();
            if (r.has("text")) return text(r.get("text").getAsString(), false);
            String message = r.get("message").getAsString();
            return text(ok && r.has("id") ? message + " (id " + r.get("id").getAsString() + ")" : message, !ok);
        });
    }

    private static CompletableFuture<JsonObject> wrapped(String op, String key, JsonObject args) {
        JsonObject o = new JsonObject();
        o.add(key, args);
        return server(op, o);
    }

    private static String string(JsonObject o, String k) {
        if (!o.has(k)) throw new IllegalArgumentException(t("Missing ", "Manca ") + k);
        return o.get(k).getAsString();
    }

    private static boolean flag(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }

    private static CompletableFuture<JsonObject> run(MinecraftClient client, String name, JsonObject args) {
        return switch (name) {
            case "get_guide" -> done(guide());
            case "get_state" -> TowerClient.request(TowerClient.op("get")).thenApply(r -> state(client, r));
            case "detect_tower" -> server("detect", args);
            case "set_tower" -> wrapped("setTower", "tower", args);
            case "list_patterns" -> done(patterns(args));
            case "save_pattern" -> {
                PatternDef saved = PatternLibrary.save(pattern(args.get("pattern")));
                yield done(t("Preset saved, id ", "Preset salvato, id ") + saved.id);
            }
            case "delete_pattern" -> {
                PatternLibrary.delete(string(args, "id"));
                yield done(t("Preset deleted", "Preset eliminato"));
            }
            case "set_segment" -> TowerClient.request(TowerClient.op("get")).thenCompose(r -> segment(args));
            case "remove_segment" -> server("removeSegment", args);
            case "apply" -> server("apply", args);
            case "set_module" -> wrapped("setModule", "module", args);
            case "place_module" -> server("placeModule", args);
            case "move_module" -> server("moveModule", args);
            case "capture_module" -> server("captureModule", args);
            case "remove_module" -> server("removeModule", args);
            case "spawn_tower" -> server("spawnTower", args);
            case "reset_modules" -> server("resetModules", args);
            case "set_trim" -> server("setTrims", args);
            case "add_contour" -> server("addContour", args);
            case "detect_contour" -> server("detectContour", args);
            case "remove_trim" -> server("removeTrim", args);
            case "fill" -> server("fill", args);
            case "view_slice" -> server("slice", args);
            case "teleport" -> server("teleport", args);
            case "undo" -> server("undo", args);
            case "screenshot" -> screenshot(client, flag(args, "show_menu"), args.has("delay_ms") ? args.get("delay_ms").getAsInt() : 300);
            case "open_menu" -> {
                if (client.world == null) throw new IllegalStateException(t("The player is not in a world", "Il giocatore non e' in un mondo"));
                TowerScreen.select(args.has("id") ? args.get("id").getAsString() : "");
                client.setScreen(new TowerScreen());
                yield done(t("Menu opened", "Menu aperto"));
            }
            default -> throw new IllegalArgumentException(t("Unknown tool: ", "Strumento sconosciuto: ") + name);
        };
    }

    private static String guide() {
        try (InputStream in = McpTools.class.getResourceAsStream("/towerpalette/AI_GUIDE.md")) {
            return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("AI_GUIDE.md: " + e.getMessage());
        }
    }

    private static JsonObject state(MinecraftClient client, JsonObject r) {
        if (!r.get("ok").getAsBoolean()) return text(r.get("message").getAsString(), true);
        JsonObject o = new JsonObject();
        if (r.has("tower")) o.add("tower", r.get("tower")); else o.addProperty("tower", t("none: use spawn_tower, detect_tower or set_tower", "nessuna: usa detect_tower o set_tower"));
        if (client.player != null && client.world != null) {
            JsonObject p = new JsonObject();
            p.addProperty("x", Math.round(client.player.getX() * 10) / 10.0);
            p.addProperty("y", Math.round(client.player.getY() * 10) / 10.0);
            p.addProperty("z", Math.round(client.player.getZ() * 10) / 10.0);
            p.addProperty("yaw", Math.round(client.player.getYaw()));
            p.addProperty("pitch", Math.round(client.player.getPitch()));
            o.add("player", p);
            o.addProperty("dimension", client.world.getRegistryKey().getValue().toString());
            o.addProperty("worldY", client.world.getBottomY() + ".." + (client.world.getTopY() - 1));
        }
        return text(o.toString(), false);
    }

    private static PatternDef pattern(JsonElement e) {
        if (e == null || !e.isJsonObject()) throw new IllegalArgumentException(t("Missing pattern", "Manca pattern"));
        PatternDef p = Presets.GSON.fromJson(e, PatternDef.class);
        if (p.id == null) p.id = "";
        if (p.rules == null) throw new IllegalArgumentException(t("Missing rules", "Mancano le regole"));
        return p;
    }

    private static String patterns(JsonObject args) {
        if (args.has("id")) return Presets.GSON.toJson(PatternLibrary.get(args.get("id").getAsString()));
        StringBuilder s = new StringBuilder();
        for (PatternDef p : PatternLibrary.all()) {
            s.append(p.id).append(" | ").append(p.name).append(" | ").append(p.kind).append(PatternLibrary.isCustom(p.id) ? " | custom\n" : "\n");
        }
        s.append("Palettes: ");
        for (Presets.Palette p : Presets.palettes()) s.append(p.name()).append(' ').append(p.blocks()).append("; ");
        return s.toString();
    }

    private static CompletableFuture<JsonObject> segment(JsonObject args) {
        JsonObject patch = args.deepCopy();
        String part = args.has("part") ? args.get("part").getAsString() : "all";
        if (!List.of("all", "wall", "floor").contains(part)) throw new IllegalArgumentException(t("part must be all, wall or floor", "part deve essere all, wall o floor"));
        if (!part.equals("floor")) recolored(args, false, patch);
        if (!part.equals("wall")) recolored(args, true, patch);
        List.of("pattern_id", "palette", "layer_blocks", "part").forEach(patch::remove);
        if (part.equals("floor")) patch.remove("pattern");
        return wrapped("setSegment", "segment", patch);
    }

    /** Mette nella richiesta il pattern di muri o piani, se la chiamata lo cambia. */
    private static void recolored(JsonObject args, boolean floor, JsonObject patch) {
        PatternDef p = null;
        if (args.has("pattern")) p = pattern(args.get("pattern"));
        else if (args.has("pattern_id")) p = PatternLibrary.get(args.get("pattern_id").getAsString()).copy();
        if (args.has("palette") || args.has("layer_blocks")) {
            if (p == null) {
                Tower t = TowerClient.tower();
                if (t == null || !args.has("id")) throw new IllegalArgumentException(t("Recoloring needs id or pattern_id", "Per ricolorare serve id o pattern_id"));
                Tower.Segment s = t.segment(args.get("id").getAsString());
                p = (floor ? s.floorPattern : s.pattern).copy();
            }
            if (args.has("palette")) {
                p.applyPalette(Presets.palette(args.get("palette").getAsString()).blocks());
            } else {
                JsonArray blocks = args.getAsJsonArray("layer_blocks");
                if (blocks.size() != p.layers()) throw new IllegalArgumentException(t("layer_blocks must have ", "layer_blocks deve avere ") + p.layers() + t(" entries: base, then every rule", " voci: base e poi ogni regola"));
                for (int i = 0; i < blocks.size(); i++) p.setLayer(i, blocks.get(i).getAsString());
            }
        }
        if (p != null) patch.add(floor ? "floorPattern" : "pattern", Presets.GSON.toJsonTree(p));
    }

    private static CompletableFuture<JsonObject> screenshot(MinecraftClient client, boolean menu, int delay) {
        if (client.world == null) throw new IllegalStateException(t("The player is not in a world", "Il giocatore non e' in un mondo"));
        Screen screen = client.currentScreen;
        boolean hud = client.options.hudHidden, pause = client.options.pauseOnLostFocus;
        if (!menu) {
            // Senza finestra attiva il gioco riaprirebbe subito il menu di pausa sopra la scena.
            client.options.pauseOnLostFocus = false;
            client.options.hudHidden = true;
            if (screen != null) client.setScreen(null);
        }
        Executor later = CompletableFuture.delayedExecutor(Math.max(100, Math.min(5000, delay)), TimeUnit.MILLISECONDS, client);
        return CompletableFuture.supplyAsync(() -> {
            try (NativeImage full = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                int w = Math.min(1280, full.getWidth()), h = Math.max(1, full.getHeight() * w / full.getWidth());
                try (NativeImage small = new NativeImage(w, h, false)) {
                    full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
                    JsonObject c = new JsonObject();
                    c.addProperty("type", "image");
                    c.addProperty("data", Base64.getEncoder().encodeToString(small.getBytes()));
                    c.addProperty("mimeType", "image/png");
                    return content(c, false);
                }
            } catch (IOException e) {
                throw new IllegalStateException(t("Screenshot failed: ", "Immagine non riuscita: ") + e.getMessage());
            } finally {
                if (!menu) {
                    client.options.pauseOnLostFocus = pause;
                    client.options.hudHidden = hud;
                    if (screen != null && client.currentScreen == null && client.world != null) client.setScreen(screen);
                }
            }
        }, later);
    }
}
