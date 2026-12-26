package dev.gulag.towerpalette.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.core.BlockMix;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.CompiledPattern.Frame;
import dev.gulag.towerpalette.core.Lang;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;
import dev.gulag.towerpalette.core.Tower;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.Heightmap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static dev.gulag.towerpalette.core.Lang.t;

/** Tutta la logica che tocca il mondo. Gira solo sul thread del server. */
public final class TowerServer {
    private static final int MAX_RADIUS = 128, MAX_ITEMS = 64, MAX_UNDO = 20;
    private static final int MAX_UNDO_BLOCKS = 4_000_000;
    private static final long MAX_FILL = 4_000_000;
    private static final long TICK_BUDGET_NANOS = 30_000_000;
    private static String busy() { return t("Wait for the current edit to finish", "Aspetta la fine della modifica in corso"); }
    private static final Set<Block> NEVER_TOUCH = Set.of(Blocks.BEDROCK, Blocks.BARRIER);

    private static MinecraftServer server;
    private static Map<String, Tower> towers = new LinkedHashMap<>();
    private static final Deque<EditJob> JOBS = new ArrayDeque<>();
    private static final Deque<EditJob.Undo> UNDO = new ArrayDeque<>();

    private TowerServer() {}

    // ---- ciclo di vita ----

    private static Path file() { return server.getSavePath(WorldSavePath.ROOT).resolve("towerpalette.json"); }

    public static void start(MinecraftServer s) {
        server = s;
        towers = new LinkedHashMap<>();
        JOBS.clear();
        UNDO.clear();
        if (!Files.exists(file())) return;
        try {
            Map<String, Tower> read = Presets.GSON.fromJson(Files.readString(file()), new TypeToken<LinkedHashMap<String, Tower>>() {}.getType());
            if (read != null) towers = read;
            towers.values().forEach(t -> t.segments.forEach(Tower.Segment::upgrade));
        } catch (IOException | JsonParseException e) {
            TowerPaletteMod.LOGGER.error("towerpalette.json is unreadable, keeping it as .bak", e);
            try {
                Files.move(file(), file().resolveSibling("towerpalette.json.bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e2) {
                TowerPaletteMod.LOGGER.error("Backup failed", e2);
            }
        }
    }

    public static void stop() {
        JOBS.clear();
        UNDO.clear();
    }

    private static void save() {
        try {
            Path tmp = file().resolveSibling("towerpalette.json.tmp");
            Files.writeString(tmp, Presets.GSON.toJson(towers));
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("Could not save the tower", e);
        }
    }

    public static void tick() {
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        while (!JOBS.isEmpty() && System.nanoTime() < deadline) {
            EditJob job = JOBS.peek();
            try {
                if (job.step(deadline)) JOBS.poll();
            } catch (RuntimeException e) {
                JOBS.poll();
                TowerPaletteMod.LOGGER.error("Edit aborted", e);
            }
        }
    }

    // ---- richieste ----

    public static void handle(ServerPlayerEntity player, JsonObject req, Consumer<JsonObject> reply) {
        // I client fino alla 1.0.5 non mandano la lingua: erano in italiano.
        Lang.request(!req.has("lang") || req.get("lang").getAsString().equals("it"));
        if (!player.hasPermissionLevel(2) && !server.isHost(player.getGameProfile())) {
            reply.accept(result(false, t("Operator permission is needed", "Serve il permesso da operatore"), null));
            return;
        }
        try {
            dispatch(player, req, reply);
        } catch (IllegalArgumentException | IllegalStateException | JsonParseException | UnsupportedOperationException e) {
            reply.accept(result(false, e.getMessage() == null ? t("Invalid request", "Richiesta non valida") : e.getMessage(), towers.get(key(player.getServerWorld()))));
        } catch (RuntimeException e) {
            TowerPaletteMod.LOGGER.error("Error in request {}", req, e);
            reply.accept(result(false, t("Internal error: ", "Errore interno: ") + e, towers.get(key(player.getServerWorld()))));
        }
    }

    private static String key(ServerWorld w) { return w.getRegistryKey().getValue().toString(); }

    private static JsonObject result(boolean ok, String message, Tower tower) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", ok);
        o.addProperty("message", message);
        if (tower != null) o.add("tower", Presets.GSON.toJsonTree(tower));
        return o;
    }

    private static String str(JsonObject o, String k) {
        if (!o.has(k) || o.get(k).isJsonNull()) throw new IllegalArgumentException(t("Missing field ", "Manca il campo ") + k);
        return o.get(k).getAsString();
    }

    private static int num(JsonObject o, String k) {
        str(o, k);
        return o.get(k).getAsInt();
    }

    private static void dispatch(ServerPlayerEntity player, JsonObject req, Consumer<JsonObject> reply) {
        ServerWorld world = player.getServerWorld();
        String op = str(req, "op");
        Tower tower = towers.get(key(world));
        // Le modifiche in corso tengono riferimenti a torre e moduli: non vanno sostituiti sotto di loro.
        check(JOBS.isEmpty() || !Set.of("detect", "setTower", "setModule", "removeModule", "captureModule",
                "addContour", "setTrims", "removeTrim", "detectContour", "resetModules", "spawnTower").contains(op), busy());
        switch (op) {
            case "get" -> {
                if (tower != null && !tower.scanned && JOBS.isEmpty()) {
                    scan(world, tower);
                    save();
                }
                reply.accept(result(true, "", tower));
                return;
            }
            case "spawnTower" -> {
                check(tower == null, t("This world already has a tower", "In questo mondo c'e' gia' una torre"));
                spawnTower(player, Presets.tower(str(req, "preset")), reply);
                return;
            }
            case "detect" -> {
                check(tower == null || (req.has("replace") && req.get("replace").getAsBoolean()),
                        t("A tower already exists: replace=true replaces the current segments and modules", "Esiste gia' una torre: con replace=true segmenti e moduli attuali vengono sostituiti"));
                Tower found = detect(world, player.getX(), player.getBlockY(), player.getZ());
                scan(world, found);
                towers.put(key(world), found);
                save();
                reply.accept(result(true, t("Tower detected: center ", "Torre rilevata: centro ") + fmt(found.cx) + ", " + fmt(found.cz) + ", Y " + found.yMin + ".." + found.yMax, found));
                return;
            }
            case "undo" -> { undo(world, reply); return; }
            case "fill" -> { fill(world, tower, req, reply); return; }
            case "slice" -> { reply.accept(slice(world, tower, req)); return; }
            case "teleport" -> {
                player.teleport(world, req.get("x").getAsDouble(), req.get("y").getAsDouble(), req.get("z").getAsDouble(),
                        req.has("yaw") ? req.get("yaw").getAsFloat() : player.getYaw(),
                        req.has("pitch") ? req.get("pitch").getAsFloat() : player.getPitch());
                reply.accept(result(true, t("Teleported", "Teletrasportato"), tower));
                return;
            }
            case "setTower" -> {
                Tower next = merge(tower == null ? new Tower() : tower, req.getAsJsonObject("tower"), Tower.class);
                if (tower == null && next.segments.isEmpty()) template(world, next);
                validate(world, next);
                if (!next.scanned) scan(world, next);
                towers.put(key(world), next);
                save();
                reply.accept(result(true, t("Tower updated", "Torre aggiornata"), next));
                return;
            }
            default -> { }
        }
        if (tower == null) throw new IllegalArgumentException(t("No tower: stand in the center and press Detect tower", "Nessuna torre: mettiti al centro e premi Rileva torre"));
        String message = t("Saved", "Salvato");
        switch (op) {
            case "setSegment" -> {
                JsonObject patch = req.getAsJsonObject("segment");
                boolean fresh = !patch.has("id") || patch.get("id").getAsString().isEmpty();
                Tower.Segment old = fresh ? newSegment(tower) : tower.segment(str(patch, "id"));
                Tower.Segment next = merge(old, patch, Tower.Segment.class);
                next.id = old.id;
                next.applied = old.applied;
                next.upgrade();
                validate(world, next);
                if (fresh) {
                    if (tower.segments.size() >= MAX_ITEMS) throw new IllegalArgumentException(t("Too many segments", "Troppi segmenti"));
                    tower.segments.add(next);
                } else {
                    tower.segments.set(tower.segments.indexOf(old), next);
                }
                tower.segments.sort(Comparator.comparingInt((Tower.Segment s) -> -s.y1));
                req.addProperty("id", next.id);
            }
            case "removeSegment" -> { tower.segments.remove(tower.segment(str(req, "id"))); message = t("Segment removed", "Segmento eliminato"); }
            case "apply" -> {
                List<Tower.Segment> targets = str(req, "id").equals("all") ? List.copyOf(tower.segments) : List.of(tower.segment(str(req, "id")));
                String surface = req.has("surface") ? str(req, "surface") : "";
                check(Set.of("", "all", "wall", "floor").contains(surface), t("surface must be all, wall or floor", "surface deve essere all, wall o floor"));
                apply(world, tower, targets, surface, req.has("shell") && req.get("shell").getAsBoolean(), reply);
                return;
            }
            case "setModule" -> {
                JsonObject patch = req.getAsJsonObject("module");
                boolean fresh = !patch.has("id") || patch.get("id").getAsString().isEmpty();
                Tower.Module old = fresh ? newModule(world, tower) : tower.module(str(patch, "id"));
                Tower.Module next = merge(old, patch, Tower.Module.class);
                next.id = old.id;
                next.placed = old.placed;
                next.whole = old.whole;
                next.placedBlocks = old.placedBlocks;
                next.placedHeight = old.placedHeight;
                next.placedRadius = old.placedRadius;
                if (old.placed) next.y = old.y;
                validate(world, next);
                if (fresh) {
                    if (tower.modules.size() >= MAX_ITEMS) throw new IllegalArgumentException(t("Too many modules", "Troppi moduli"));
                    tower.modules.add(next);
                } else {
                    tower.modules.set(tower.modules.indexOf(old), next);
                }
                req.addProperty("id", next.id);
            }
            case "placeModule" -> { place(world, tower, tower.module(str(req, "id")), reply); return; }
            case "moveModule" -> { move(world, tower, tower.module(str(req, "id")), num(req, "y"), reply); return; }
            case "resetModules" -> { resetModules(world, tower, reply); return; }
            case "detectContour" -> {
                check(new TowerScan(world, tower).contour(), t("No other contour found in the spawn", "Nessun altro contorno trovato nello spawn"));
                message = t("Contour detected", "Contorno riconosciuto");
            }
            case "addContour" -> { addContour(world, tower, req, reply); return; }
            case "setTrims" -> { setTrims(world, tower, req, reply); return; }
            case "removeTrim" -> { removeTrim(world, tower, tower.trim(str(req, "id")), reply); return; }
            case "captureModule" -> {
                Tower.Module m = capture(world, tower, tower.module(str(req, "id")));
                message = t("Attached: ", "Agganciati: ") + m.placedBlocks;
            }
            case "removeModule" -> {
                Tower.Module m = tower.module(str(req, "id"));
                if (m.placed && req.has("clear") && req.get("clear").getAsBoolean()) {
                    List<Tower.Trim> trims = trimsIn(world, tower, m);
                    Predicate<BlockPos> mine = owner(world, tower, m);
                    EditJob job = new EditJob(world, slab(tower, m.y, m.placedHeight, m.placedRadius), restore(world, List.of(m), trims),
                            pos -> mine.test(pos) ? Blocks.AIR.getDefaultState() : null, finish(tower, reply, t("Module removed", "Modulo rimosso")));
                    tower.modules.remove(m);
                    tower.trims.removeAll(trims);
                    save();
                    run(job);
                    return;
                }
                tower.modules.remove(m);
                message = t("Module removed from the list", "Modulo tolto dalla lista");
            }
            default -> throw new IllegalArgumentException(t("Unknown operation: ", "Operazione sconosciuta: ") + op);
        }
        save();
        JsonObject out = result(true, message, tower);
        if (req.has("id")) out.add("id", req.get("id"));
        reply.accept(out);
    }

    /** Copia di base con sopra i campi presenti in patch. */
    private static <T> T merge(T base, JsonObject patch, Class<T> type) {
        if (patch == null) throw new IllegalArgumentException(t("Missing data", "Dati mancanti"));
        JsonObject o = Presets.GSON.toJsonTree(base).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : patch.entrySet()) o.add(e.getKey(), e.getValue());
        return Presets.GSON.fromJson(o, type);
    }

    static String newId() { return UUID.randomUUID().toString().substring(0, 8); }

    private static String fmt(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    // ---- validazione ----

    private static void check(boolean ok, String message) { if (!ok) throw new IllegalArgumentException(message); }

    private static void checkRange(ServerWorld w, int y0, int y1) {
        check(y0 <= y1, t("Min Y is above max Y", "La Y minima supera la massima"));
        check(y0 >= w.getBottomY() && y1 < w.getTopY(), t("Y outside the world (", "Y fuori dal mondo (") + w.getBottomY() + ".." + (w.getTopY() - 1) + ")");
    }

    private static void checkRadius(int r) { check(r >= 1 && r <= MAX_RADIUS, t("Radius must be 1 to ", "Raggio tra 1 e ") + MAX_RADIUS); }

    private static void checkName(String s) { check(s != null && s.length() <= 40, t("Name missing or too long", "Nome mancante o troppo lungo")); }

    private static void validate(ServerWorld w, Tower t) {
        check(t.segments != null && t.modules != null && t.trims != null && t.segments.size() <= MAX_ITEMS && t.modules.size() <= MAX_ITEMS, t("Invalid tower", "Torre non valida"));
        check(Math.abs(t.cx) < 29_000_000 && Math.abs(t.cz) < 29_000_000, t("Center outside the world", "Centro fuori dal mondo"));
        checkRange(w, t.yMin, t.yMax);
        checkRadius(t.radius);
        t.segments.forEach(s -> validate(w, s));
        t.modules.forEach(m -> validate(w, m));
    }

    private static void validate(ServerWorld w, Tower.Segment s) {
        checkName(s.name);
        checkRange(w, s.y0, s.y1);
        checkRadius(s.radius);
        check(s.surface != null && Set.of("all", "wall", "floor").contains(s.surface), t("surface must be all, wall or floor", "surface deve essere all, wall o floor"));
        check(s.scale >= 0.1 && s.scale <= 10, t("Scale must be 0.1 to 10", "Scala tra 0.1 e 10"));
        check(Double.isFinite(s.rotation), t("Invalid rotation", "Rotazione non valida"));
        check(s.soft >= 0 && s.soft <= 8, t("Edge blur must be 0 to 8", "Sfumatura tra 0 e 8"));
        if (s.mask != null && !s.mask.isBlank()) BlockMix.parse(s.mask);
        new CompiledPattern(s.pattern);
        new CompiledPattern(s.floorPattern);
    }

    private static void validate(ServerWorld w, Tower.Module m) {
        checkName(m.name);
        check(m.height >= 1 && m.height <= 32, t("Module height must be 1 to 32", "Altezza modulo tra 1 e 32"));
        checkRange(w, m.y, m.y + m.height - 1);
        checkRadius(m.radius);
        new CompiledPattern(shape(m));
    }

    // ---- rilevamento ----

    private static boolean wall(BlockView w, BlockPos pos) { return w.getBlockState(pos).isOpaqueFullCube(w, pos); }

    /** Distanza del primo cubo pieno dal centro lungo un angolo, o -1. */
    private static int ray(ServerWorld w, double cx, double cz, int y, double angle, int max) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int d = 1; d <= max; d++) {
            pos.set((int) Math.floor(cx + 0.5 + Math.cos(angle) * d), y, (int) Math.floor(cz + 0.5 + Math.sin(angle) * d));
            if (wall(w, pos)) return d;
        }
        return -1;
    }

    /** Raggio interno mediano a una certa Y, o -1 se meno del 60% dei raggi incontra un muro. */
    private static int innerRadius(ServerWorld w, double cx, double cz, int y, int max) {
        int[] hits = new int[32];
        int n = 0;
        for (int i = 0; i < 32; i++) {
            int d = ray(w, cx, cz, y, i * Math.PI / 16, max);
            if (d > 0) hits[n++] = d;
        }
        if (n < 20) return -1;
        Arrays.sort(hits, 0, n);
        return hits[n / 2];
    }

    private static Tower detect(ServerWorld w, double px, int py, double pz) {
        int max = 80;
        double cx = Math.floor(px), cz = Math.floor(pz);
        int y = Math.max(w.getBottomY(), Math.min(w.getTopY() - 1, py));
        for (int i = 0; i < 2; i++) {
            int e = ray(w, cx, cz, y, 0, max), o = ray(w, cx, cz, y, Math.PI, max);
            int s = ray(w, cx, cz, y, Math.PI / 2, max), n = ray(w, cx, cz, y, -Math.PI / 2, max);
            if (e > 0 && o > 0) cx += (e - o) / 2.0;
            if (s > 0 && n > 0) cz += (s - n) / 2.0;
        }
        Tower t = new Tower();
        t.cx = cx;
        t.cz = cz;
        t.yMin = t.yMax = y;
        int radius = 0;
        for (int dir : new int[]{1, -1}) {
            // Tollera 4 livelli senza muro, per finestre e pavimenti trasparenti.
            for (int yy = y, miss = 0; miss < 5 && yy >= w.getBottomY() && yy < w.getTopY(); yy += dir) {
                int r = innerRadius(w, cx, cz, yy, max);
                if (r < 3) { miss++; continue; } // -1 = aperto, 1-2 = pavimento pieno o terreno
                miss = 0;
                radius = Math.max(radius, r);
                t.yMin = Math.min(t.yMin, yy);
                t.yMax = Math.max(t.yMax, yy);
            }
        }
        check(radius > 0, t("No wall around you. Stand inside the tower, or type center and radius in Settings", "Nessun muro attorno a te. Mettiti dentro la torre, oppure scrivi centro e raggio in Impostazioni"));
        if (t.yMin > w.getBottomY() && wall(w, BlockPos.ofFloored(cx, t.yMin - 1, cz))) t.yMin--;
        t.radius = Math.min(MAX_RADIUS, radius + 2);
        template(w, t);
        return t;
    }

    /** Segmenti di partenza dello schizzo: spawn, tre layer, end rod, vetri, finale. */
    private static void template(ServerWorld w, Tower t) {
        String[] names = {"Spawn", "Layer 1", "Layer 2", "Layer 3", "End rod", t("Glass", "Vetri"), t("Final", "Finale")};
        String[] patterns = {"raggi_magma", "onde_ciliegia", "rombi_rame", "fiamme_magma", "viola_oro", "abisso_pareti", "aurora"};
        double[] ends = {0.14, 0.20, 0.26, 0.32, 0.40, 0.65, 1};
        int height = t.yMax - t.yMin + 1, top = t.yMax;
        for (int i = 0; i < names.length && top >= t.yMin; i++) {
            Tower.Segment s = new Tower.Segment();
            s.id = newId();
            s.name = names[i];
            s.y1 = top;
            s.y0 = i == names.length - 1 ? t.yMin : Math.max(t.yMin, Math.min(top, t.yMax + 1 - (int) Math.round(height * ends[i])));
            int r = 0;
            for (int k = 0; k <= 4; k++) r = Math.max(r, innerRadius(w, t.cx, t.cz, s.y0 + (s.y1 - s.y0) * k / 4, t.radius));
            s.radius = r > 0 ? Math.min(t.radius, r + 2) : t.radius;
            s.pattern = Presets.pattern(patterns[i]).copy();
            s.upgrade();
            t.segments.add(s);
            top = s.y0 - 1;
        }
    }

    /** Moduli da posizionare per una torre senza ostacoli. */
    private static void starterModules(ServerWorld w, Tower t) {
        String[][] modules = {{"Lava", "lava", "r>0.45"}, {"Slime", "slime_block", "r<0.6+sin(a*5)*0.3"}};
        for (int i = 0; i < modules.length; i++) {
            Tower.Module m = newModule(w, t);
            m.name = modules[i][0];
            m.blocks = modules[i][1];
            m.shape = modules[i][2];
            m.y = Math.max(t.yMin, t.yMax - (int) Math.round((t.yMax - t.yMin + 1) * (0.23 + i * 0.06)));
            t.modules.add(m);
        }
    }

    // ---- riconoscimento e valori di partenza ----

    /** Moduli e anelli com'erano al primo riconoscimento, per "Moduli default". Resta sul server. */
    private static final class Defaults {
        List<Tower.Module> modules = new ArrayList<>();
        List<Tower.Trim> trims = new ArrayList<>();
        List<String> palette = new ArrayList<>();
        /** x, y, z, indice nella palette */
        int[] cells = {};
    }

    private static Path defaultsFile(ServerWorld w) {
        return server.getSavePath(WorldSavePath.ROOT).resolve("towerpalette_default_" + key(w).replaceAll("[^a-z0-9_.-]", "_") + ".json");
    }

    private static void scan(ServerWorld world, Tower t) {
        // I moduli d'esempio della 1.0.0 mai posizionati lasciano il posto agli ostacoli veri.
        t.modules.removeIf(m -> !m.placed && (m.blocks.equals("lava") && m.shape.equals("r>0.45")
                || m.blocks.equals("slime_block") && m.shape.equals("r<0.6+sin(a*5)*0.3")));
        new TowerScan(world, t).run();
        if (t.modules.isEmpty()) starterModules(world, t);
        t.scanned = true;
        Defaults d = new Defaults();
        d.modules = t.modules;
        t.trims.stream().filter(x -> !x.isContour()).forEach(d.trims::add);
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        IntArrayList cells = new IntArrayList();
        for (Tower.Module m : t.modules) {
            forOwned(world, t, m, p -> {
                cells.add(p.getX());
                cells.add(p.getY());
                cells.add(p.getZ());
                cells.add(palette.computeIfAbsent(world.getBlockState(p), k -> palette.size()).intValue());
            });
        }
        palette.keySet().forEach(s -> d.palette.add(BlockArgumentParser.stringifyBlockState(s)));
        d.cells = cells.toIntArray();
        try {
            Files.writeString(defaultsFile(world), Presets.GSON.toJson(d));
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("Starting modules not saved", e);
        }
    }

    private static void resetModules(ServerWorld world, Tower tower, Consumer<JsonObject> reply) {
        check(Files.exists(defaultsFile(world)), t("No saved default: press Detect tower", "Nessun default salvato: premi Rileva torre"));
        Defaults d;
        try {
            d = Presets.GSON.fromJson(Files.readString(defaultsFile(world)), Defaults.class);
        } catch (IOException | JsonParseException e) {
            throw new IllegalStateException(t("Unreadable default: ", "Default illeggibile: ") + e.getMessage());
        }
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        for (Tower.Module m : tower.modules) forOwned(world, tower, m, p -> changes.put(p.toImmutable(), Blocks.AIR.getDefaultState()));
        List<BlockState> palette = d.palette.stream().map(s -> BlockMix.parse(s).pick(0)).toList();
        for (int i = 0; i + 3 < d.cells.length; i += 4) {
            changes.put(new BlockPos(d.cells[i], d.cells[i + 1], d.cells[i + 2]), palette.get(d.cells[i + 3]));
        }
        // Gli anelli tornano del loro blocco anche se erano gia' dipinti quando la torre e' stata riconosciuta.
        for (Tower.Trim t : d.trims) trimStates(world, tower, t).forEach((p, s) -> { if (changes.containsKey(p)) changes.put(p, s); });
        List<Tower.Module> oldModules = tower.modules.stream().map(TowerServer::copy).toList();
        List<Tower.Trim> oldTrims = tower.trims.stream().map(TowerServer::copy).toList();
        Runnable restore = () -> {
            Tower t = towers.get(key(world));
            if (t == null) return;
            t.modules = new ArrayList<>(oldModules);
            t.trims = new ArrayList<>(oldTrims);
        };
        run(new EditJob(world, cells(changes.keySet()), restore, changes::get, (undo, changed) -> {
            tower.modules = new ArrayList<>(d.modules);
            tower.trims.removeIf(x -> !x.isContour());
            tower.trims.addAll(d.trims);
            finish(tower, reply, t("Modules reset to default", "Moduli riportati al default")).accept(undo, changed);
        }));
    }

    private static EditJob.Cells cells(Iterable<BlockPos> positions) {
        var it = positions.iterator();
        return () -> it.hasNext() ? it.next() : null;
    }

    private static Tower.Module copy(Tower.Module m) { return merge(m, new JsonObject(), Tower.Module.class); }

    private static Tower.Trim copy(Tower.Trim t) { return merge(t, new JsonObject(), Tower.Trim.class); }

    /** Per l'annullamento: rimette questi moduli e bordi com'erano, al posto di quelli con lo stesso id. */
    private static Runnable restore(ServerWorld world, List<Tower.Module> modules, List<Tower.Trim> trims) {
        List<Tower.Module> savedModules = modules.stream().map(TowerServer::copy).toList();
        List<Tower.Trim> savedTrims = trims.stream().map(TowerServer::copy).toList();
        return () -> {
            Tower t = towers.get(key(world));
            if (t == null) return;
            for (Tower.Module m : savedModules) {
                t.modules.removeIf(x -> x.id.equals(m.id));
                t.modules.add(m);
            }
            for (Tower.Trim r : savedTrims) {
                t.trims.removeIf(x -> x.id.equals(r.id));
                t.trims.add(r);
            }
        };
    }

    // ---- torri pronte ----

    private static void spawnTower(ServerPlayerEntity player, Presets.TowerPreset preset, Consumer<JsonObject> reply) {
        ServerWorld world = player.getServerWorld();
        Schematic s = Schematic.load(preset.file());
        check(s.height() <= world.getHeight(), t("The tower is ", "La torre e' alta ") + s.height() + t(" blocks tall: this world has ", " blocchi: questo mondo ne ha ") + world.getHeight());
        int cx = player.getBlockX(), cz = player.getBlockZ();
        int ox = cx - (int) preset.cx(), oz = cz - (int) preset.cz();
        // Il primo livello della schematic prende il posto del terreno.
        int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, cx, cz) - 1;
        int oy = Math.max(world.getBottomY(), Math.min(ground, world.getTopY() - s.height()));
        Tower t = new Tower();
        t.cx = ox + preset.cx();
        t.cz = oz + preset.cz();
        t.radius = preset.radius();
        t.yMin = oy + preset.yMin();
        t.yMax = oy + preset.yMax();
        for (Presets.Band b : preset.segments()) {
            Tower.Segment seg = new Tower.Segment();
            seg.id = newId();
            seg.name = b.name();
            seg.y0 = oy + b.y0();
            seg.y1 = oy + b.y1();
            seg.radius = b.radius();
            seg.pattern = Presets.pattern(b.pattern()).copy();
            seg.upgrade();
            t.segments.add(seg);
        }
        validate(world, t);
        run(new EditJob(world, EditJob.box(ox, oy, oz, ox + s.width() - 1, oy + s.height() - 1, oz + s.length() - 1), () -> towers.remove(key(world)), pos -> {
            BlockState next = s.at(pos.getX() - ox, pos.getY() - oy, pos.getZ() - oz);
            if (next != null && !next.isAir()) return next;
            // Dentro la torre si libera lo spazio, fuori il terreno resta.
            return pos.getY() >= t.yMin && distance(t, pos) < t.radius + 0.5 ? Blocks.AIR.getDefaultState() : null;
        }, (undo, changed) -> {
            towers.put(key(world), t);
            scan(world, t);
            double[] at = preset.spawn();
            if (!player.isDisconnected() && player.getServerWorld() == world) {
                player.teleport(world, ox + at[0] + 0.5, oy + at[1], oz + at[2] + 0.5, 90, 20);
            }
            finish(t, reply, preset.name() + t(" placed", " piazzata")).accept(undo, changed);
        }));
    }

    // ---- bordi ----

    /** Stato voluto per ogni cella del bordo. */
    private static Map<BlockPos, BlockState> trimStates(ServerWorld world, Tower tower, Tower.Trim t) {
        LongSet cells = TowerScan.cells(t);
        BlockMix mix = BlockMix.parse(t.blocks);
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (int i = 0; i < t.size(); i++) {
            BlockPos p = new BlockPos(t.x(i), t.y, t.z(i));
            out.put(p, TowerScan.state(world, tower, cells, mix, p));
        }
        return out;
    }

    private static void buildTrims(ServerWorld world, Tower tower, List<Tower.Trim> trims, Runnable restore, String label, Consumer<JsonObject> reply) {
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        trims.forEach(t -> changes.putAll(trimStates(world, tower, t)));
        run(new EditJob(world, cells(changes.keySet()), restore, changes::get, finish(tower, reply, label)));
    }

    private static void addContour(ServerWorld world, Tower tower, JsonObject req, Consumer<JsonObject> reply) {
        int y = num(req, "y"), radius = num(req, "radius");
        String blocks = req.has("blocks") ? str(req, "blocks") : "quartz_block";
        Tower.Segment top = tower.top();
        check(top != null, t("The spawn segment is needed", "Serve il segmento dello spawn"));
        check(y >= top.y0 && y <= top.y1, t("The contour goes in the spawn: Y between ", "Il contorno va nello spawn: Y tra ") + top.y0 + t(" and ", " e ") + top.y1);
        checkRadius(radius);
        check(tower.trims.size() < MAX_ITEMS, t("Too many trims", "Troppi bordi"));
        BlockMix.parse(blocks);
        Tower.Trim t = new TowerScan(world, tower).newContour(y, radius, blocks);
        tower.trims.add(t);
        buildTrims(world, tower, List.of(t), () -> {
            Tower now = towers.get(key(world));
            if (now != null) now.trims.removeIf(x -> x.id.equals(t.id));
        }, t("Contour created", "Contorno creato"), reply);
    }

    /** Cambia blocco a un bordo (id) o a tutti gli anelli di un segmento (segment) e li ricostruisce. */
    private static void setTrims(ServerWorld world, Tower tower, JsonObject req, Consumer<JsonObject> reply) {
        String blocks = str(req, "blocks");
        BlockMix.parse(blocks);
        List<Tower.Trim> targets = req.has("segment") ? tower.trims(tower.segment(str(req, "segment")), false) : List.of(tower.trim(str(req, "id")));
        check(!targets.isEmpty(), t("No rings in this segment", "Nessun anello in questo segmento"));
        Runnable restore = restore(world, List.of(), targets);
        targets.forEach(t -> t.blocks = blocks);
        buildTrims(world, tower, targets, restore, targets.get(0).isContour() ? t("Contour updated", "Contorno aggiornato") : t("Rings updated", "Anelli aggiornati"), reply);
    }

    /** Toglie la protezione. I blocchi che il contorno aveva messo nel vuoto spariscono, gli altri tornano dipingibili. */
    private static void removeTrim(ServerWorld world, Tower tower, Tower.Trim t, Consumer<JsonObject> reply) {
        List<BlockPos> added = new ArrayList<>();
        for (int i : t.added) added.add(new BlockPos(t.x(i), t.y, t.z(i)));
        Runnable restore = restore(world, List.of(), List.of(t));
        tower.trims.remove(t);
        run(new EditJob(world, cells(added), restore, p -> Blocks.AIR.getDefaultState(), finish(tower, reply, t("Contour removed", "Contorno tolto"))));
    }

    /** Bordi fatti di blocchi del modulo: si spostano e si cancellano con lui. */
    private static List<Tower.Trim> trimsIn(ServerWorld world, Tower tower, Tower.Module m) {
        Predicate<BlockPos> mine = owner(world, tower, m);
        return tower.trims.stream().filter(t -> t.size() > 0 && mine.test(new BlockPos(t.x(0), t.y, t.z(0)))).toList();
    }

    // ---- proprieta' dei blocchi ----

    /** Riconosce i blocchi del modulo com'e' posizionato adesso nel mondo. */
    private static Predicate<BlockPos> owner(ServerWorld w, Tower t, Tower.Module m) {
        if (!m.placed) return pos -> false;
        int y0 = m.y, y1 = m.y + m.placedHeight, radius = Math.min(m.placedRadius, new TowerScan(w, t).moduleLimit(m.y));
        boolean whole = m.whole;
        Set<Block> blocks = blockSet(m.placedBlocks);
        return pos -> {
            if (pos.getY() < y0 || pos.getY() >= y1 || distance(t, pos) >= radius + 0.5) return false;
            BlockState s = w.getBlockState(pos);
            return !s.isAir() && !s.hasBlockEntity() && !s.isOf(Blocks.BEDROCK) && (whole || blocks.contains(s.getBlock()));
        };
    }

    private static void forOwned(ServerWorld w, Tower t, Tower.Module m, Consumer<BlockPos> action) {
        if (!m.placed) return;
        Predicate<BlockPos> mine = owner(w, t, m);
        EditJob.Cells slab = slab(t, m.y, m.placedHeight, m.placedRadius);
        for (BlockPos p = slab.next(); p != null; p = slab.next()) if (mine.test(p)) action.accept(p);
    }

    /** Un modulo intero possiede tutto il suo volume: nessun altro puo' entrarci. */
    private static void checkFree(Tower t, Tower.Module m, int y, int height) {
        for (Tower.Module o : t.modules) {
            if (o.id.equals(m.id) || !o.placed || !o.whole && !m.whole) continue;
            check(y + height <= o.y || y >= o.y + o.placedHeight,
                    t("Space taken by module \"", "Spazio occupato dal modulo \"") + o.name + "\" (Y " + o.y + ".." + (o.y + o.placedHeight - 1) + ")");
        }
    }

    private static Tower.Segment newSegment(Tower t) {
        Tower.Segment s = new Tower.Segment();
        s.id = newId();
        s.name = t("Segment ", "Segmento ") + (t.segments.size() + 1);
        int mid = (t.yMin + t.yMax) / 2;
        s.y0 = Math.max(t.yMin, mid - 5);
        s.y1 = Math.min(t.yMax, mid + 5);
        s.radius = t.radius;
        s.pattern = Presets.pattern("rombi_ciano").copy();
        s.upgrade();
        return s;
    }

    private static Tower.Module newModule(ServerWorld w, Tower t) {
        Tower.Module m = new Tower.Module();
        m.id = newId();
        m.name = t("Module ", "Modulo ") + (t.modules.size() + 1);
        m.y = (t.yMin + t.yMax) / 2;
        int r = innerRadius(w, t.cx, t.cz, m.y, t.radius);
        m.radius = Math.max(1, r > 0 ? r - 1 : t.radius - 3);
        return m;
    }

    // ---- modifiche al mondo ----

    private static void run(EditJob job) { JOBS.add(job); }

    private static java.util.function.BiConsumer<EditJob.Undo, Integer> finish(Tower tower, Consumer<JsonObject> reply, String label) {
        String blocks = t(" blocks", " blocchi"); // la lingua e' quella di chi ha chiesto, non di chi scrive nel frattempo
        return (undo, changed) -> {
            pushUndo(undo);
            save();
            JsonObject out = result(true, label + ": " + changed + blocks, tower);
            out.addProperty("changed", changed);
            reply.accept(out);
        };
    }

    private static void pushUndo(EditJob.Undo undo) {
        if (undo.positions().isEmpty() && undo.restore() == null) return;
        UNDO.push(undo);
        long total = 0;
        int kept = 0;
        for (EditJob.Undo u : UNDO) {
            total += u.positions().size();
            if (kept > 0 && (total > MAX_UNDO_BLOCKS || kept >= MAX_UNDO)) break;
            kept++;
        }
        while (UNDO.size() > kept) UNDO.removeLast();
    }

    private static void undo(ServerWorld world, Consumer<JsonObject> reply) {
        check(JOBS.isEmpty(), busy());
        check(!UNDO.isEmpty(), t("Nothing to undo", "Niente da annullare"));
        EditJob.Undo last = UNDO.pop();
        run(EditJob.revert(last, (ignored, changed) -> {
            if (last.restore() != null) {
                last.restore().run();
                save();
            }
            reply.accept(result(true, t("Undone: ", "Annullato: ") + changed + t(" blocks", " blocchi"), towers.get(key(world))));
        }));
    }

    private static double distance(Tower t, BlockPos pos) { return Math.hypot(pos.getX() - t.cx, pos.getZ() - t.cz); }

    private static EditJob.Cells slab(Tower t, int y, int height, int radius) {
        return EditJob.box((int) Math.floor(t.cx - radius), y, (int) Math.floor(t.cz - radius),
                (int) Math.ceil(t.cx + radius), y + height - 1, (int) Math.ceil(t.cz + radius));
    }

    /** Un blocco e' pavimento o soffitto se ha un non-cubo sopra o sotto; il resto e' muro. */
    public static boolean isFloor(BlockView w, BlockPos pos) { return !wall(w, pos.up()) || !wall(w, pos.down()); }

    /** Cubi pieni opachi senza dati interni: vetri, lava, slime, end rod e casse restano intatti. */
    public static boolean paintable(BlockView w, BlockPos pos, BlockState state, Set<Block> mask, Set<Block> applied) {
        if (state.isAir() || state.hasBlockEntity() || NEVER_TOUCH.contains(state.getBlock())) return false;
        if (applied.contains(state.getBlock())) return true;
        return mask.isEmpty() ? state.isOpaqueFullCube(w, pos) : mask.contains(state.getBlock());
    }

    public static Set<Block> blockSet(String text) { return text == null || text.isBlank() ? Set.of() : BlockMix.parseAny(text).blocks(); }

    private static String names(Set<Block> blocks) {
        return blocks.stream().map(b -> Registries.BLOCK.getId(b).toString()).collect(Collectors.joining(","));
    }

    private static void apply(ServerWorld world, Tower tower, List<Tower.Segment> targets, String only, boolean shell, Consumer<JsonObject> reply) {
        check(!targets.isEmpty(), t("No segment to apply", "Nessun segmento da applicare"));
        int[] total = {0}, left = {targets.size()};
        EditJob.Undo group = new EditJob.Undo(world, null);
        for (Tower.Segment s : targets) {
            CompiledPattern pattern = new CompiledPattern(s.pattern), floors = new CompiledPattern(s.floorPattern);
            String surface = only.isEmpty() ? s.surface : only;
            Long2ObjectOpenHashMap<BlockState> trims = new Long2ObjectOpenHashMap<>();
            for (Tower.Trim t : tower.trims) {
                if (t.y >= s.y0 && t.y <= s.y1) trimStates(world, tower, t).forEach((p, state) -> trims.put(p.asLong(), state));
            }
            check(!shell || !s.pattern.base.isBlank(), t("To build a shell the pattern needs a base block", "Per costruire il guscio il pattern deve avere un blocco di base"));
            Frame frame = s.frame(tower);
            Set<Block> mask = blockSet(s.mask), applied = blockSet(s.applied);
            List<Tower.Segment> above = tower.above(s).stream().map(o -> merge(o, new JsonObject(), Tower.Segment.class)).toList();
            run(new EditJob(slab(tower, s.y0, s.y1 - s.y0 + 1, s.radius), group, pos -> {
                double d = distance(tower, pos);
                if (d >= s.radius + 0.5) return null;
                BlockState old = world.getBlockState(pos);
                if (shell) return d >= s.radius - 0.5 && old.isAir() ? pattern.sample(frame, pos.getX(), pos.getY(), pos.getZ(), false) : null;
                BlockState trim = trims.get(pos.asLong());
                if (trim != null) return old.isAir() ? null : trim; // anelli e contorno restano del loro blocco
                if (!paintable(world, pos, old, mask, applied)) return null;
                boolean floor = isFloor(world, pos);
                if (floor ? surface.equals("wall") : surface.equals("floor")) return null;
                if (Tower.covered(above, pos.getY(), d, floor)) return null;
                return (floor ? floors : pattern).sample(frame, pos.getX(), pos.getY(), pos.getZ(), floor);
            }, (undo, changed) -> {
                Set<Block> painted = new HashSet<>(pattern.blocks());
                painted.addAll(floors.blocks());
                if (!surface.equals("all")) painted.addAll(applied); // la parte non dipinta conserva i blocchi di prima
                String used = names(painted);
                tower.segments.stream().filter(x -> x.id.equals(s.id)).forEach(x -> x.applied = used);
                total[0] += changed;
                if (--left[0] == 0) {
                    pushUndo(undo);
                    save();
                    JsonObject out = result(true, (shell ? t("Shell built: ", "Guscio costruito: ") : t("Applied: ", "Applicato: ")) + total[0] + t(" blocks", " blocchi"), tower);
                    out.addProperty("changed", total[0]);
                    reply.accept(out);
                }
            }));
        }
    }

    private static PatternDef shape(Tower.Module m) {
        PatternDef p = new PatternDef();
        p.coords = "normal";
        p.rules.add(new PatternDef.Rule(m.shape, m.blocks));
        return p;
    }

    private static void place(ServerWorld world, Tower tower, Tower.Module m, Consumer<JsonObject> reply) {
        check(JOBS.isEmpty(), busy());
        checkFree(tower, m, m.y, m.height);
        Tower.Module before = copy(m);
        before.radius = Math.min(m.radius, new TowerScan(world, tower).moduleLimit(m.y));
        List<Tower.Trim> trims = trimsIn(world, tower, m);
        Predicate<BlockPos> own = owner(world, tower, before);
        CompiledPattern pattern = new CompiledPattern(shape(m));
        Frame frame = new Frame(tower.cx, tower.cz, m.y, m.y + m.height - 1, before.radius, 1, 0, 0, 0);
        // Un solo passaggio sull'area vecchia e nuova: libera i blocchi del modulo e mette quelli nuovi solo nel vuoto.
        run(new EditJob(world, slab(tower, m.y, Math.max(m.height, before.placedHeight), Math.max(m.radius, before.placedRadius)), restore(world, List.of(m), trims), pos -> {
            boolean mine = own.test(pos);
            if (!mine && !world.getBlockState(pos).isAir()) return null;
            boolean inside = pos.getY() < before.y + before.height && distance(tower, pos) < before.radius + 0.5;
            BlockState next = inside ? pattern.sample(frame, pos.getX(), pos.getY(), pos.getZ(), true) : null;
            return next != null ? next : mine ? Blocks.AIR.getDefaultState() : null;
        }, (undo, changed) -> {
            tower.trims.removeAll(trims);
            m.placed = true;
            m.whole = false;
            m.placedBlocks = names(pattern.blocks());
            m.placedHeight = before.height;
            m.radius = m.placedRadius = before.radius;
            finish(tower, reply, t("Module placed", "Modulo posizionato")).accept(undo, changed);
        }));
    }

    private static Tower.Module capture(ServerWorld world, Tower tower, Tower.Module m) {
        Map<Block, Integer> found = new LinkedHashMap<>();
        int radius = Math.min(m.radius, new TowerScan(world, tower).moduleLimit(m.y));
        EditJob.Cells cells = slab(tower, m.y, m.height, radius);
        for (BlockPos pos = cells.next(); pos != null; pos = cells.next()) {
            BlockState s = world.getBlockState(pos);
            if (!s.isAir() && !s.hasBlockEntity() && !NEVER_TOUCH.contains(s.getBlock()) && distance(tower, pos) < radius + 0.5) found.merge(s.getBlock(), 1, Integer::sum);
        }
        check(!found.isEmpty(), t("No blocks at this height within the module radius", "Nessun blocco a questa altezza entro il raggio del modulo"));
        checkFree(tower, m, m.y, m.height);
        m.placed = m.whole = true;
        m.placedBlocks = TowerScan.names(found);
        m.blocks = m.placedBlocks;
        m.placedHeight = m.height;
        m.radius = m.placedRadius = radius;
        return m;
    }

    private static void move(ServerWorld world, Tower tower, Tower.Module m, int y, Consumer<JsonObject> reply) {
        check(JOBS.isEmpty(), busy());
        checkRange(world, y, y + (m.placed ? m.placedHeight : m.height) - 1);
        if (!m.placed || y == m.y) {
            m.y = y;
            save();
            reply.accept(result(true, t("Module at Y ", "Modulo a Y ") + y, tower));
            return;
        }
        checkFree(tower, m, y, m.placedHeight);
        List<Tower.Trim> trims = trimsIn(world, tower, m);
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        Map<BlockPos, BlockState> source = new LinkedHashMap<>();
        forOwned(world, tower, m, pos -> source.put(pos.toImmutable(), world.getBlockState(pos)));
        source.keySet().forEach(p -> changes.put(p, Blocks.AIR.getDefaultState()));
        int blocked = 0;
        for (Map.Entry<BlockPos, BlockState> e : source.entrySet()) {
            BlockPos to = e.getKey().up(y - m.y);
            if (!source.containsKey(to) && !world.getBlockState(to).isAir()) blocked++;
            changes.put(to, e.getValue());
        }
        check(blocked == 0, t("Space taken at Y ", "Spazio occupato a Y ") + y + " (" + blocked + t(" blocks): choose another height", " blocchi): scegli un'altra altezza"));
        int from = m.y;
        run(new EditJob(world, cells(changes.keySet()), restore(world, List.of(m), trims), changes::get, (undo, changed) -> {
            m.y = y;
            trims.forEach(t -> t.y += y - from);
            finish(tower, reply, t("Module moved to Y ", "Modulo spostato a Y ") + y).accept(undo, changed);
        }));
    }

    /** Riempimento libero di una regione, usato dall'IA. */
    private static void fill(ServerWorld world, Tower tower, JsonObject req, Consumer<JsonObject> reply) {
        int x0 = Math.min(num(req, "x1"), num(req, "x2")), x1 = Math.max(num(req, "x1"), num(req, "x2"));
        int y0 = Math.min(num(req, "y1"), num(req, "y2")), y1 = Math.max(num(req, "y1"), num(req, "y2"));
        int z0 = Math.min(num(req, "z1"), num(req, "z2")), z1 = Math.max(num(req, "z1"), num(req, "z2"));
        checkRange(world, y0, y1);
        check(Math.abs((long) x0) < 29_000_000 && Math.abs((long) x1) < 29_000_000 && Math.abs((long) z0) < 29_000_000 && Math.abs((long) z1) < 29_000_000, t("Region outside the world", "Regione fuori dal mondo"));
        check((x1 - x0 + 1L) * (y1 - y0 + 1L) * (z1 - z0 + 1L) <= MAX_FILL, t("Region too large (max ", "Regione troppo grande (max ") + MAX_FILL + t(" blocks)", " blocchi)"));
        PatternDef def = new PatternDef();
        def.coords = req.has("coords") ? str(req, "coords") : "center";
        def.rules.add(new PatternDef.Rule(req.has("formula") ? str(req, "formula") : "1", str(req, "blocks")));
        CompiledPattern pattern = new CompiledPattern(def);
        String mode = req.has("mode") ? str(req, "mode") : "air";
        check(Set.of("air", "solid", "all").contains(mode), t("mode must be air, solid or all", "mode deve essere air, solid o all"));
        Frame frame = new Frame((x0 + x1) / 2.0, (z0 + z1) / 2.0, y0, y1, Math.max(0.5, Math.max(x1 - x0, z1 - z0) / 2.0), 1, 0, 0, 0);
        run(new EditJob(world, EditJob.box(x0, y0, z0, x1, y1, z1), null, pos -> {
            BlockState old = world.getBlockState(pos);
            if (old.hasBlockEntity() || NEVER_TOUCH.contains(old.getBlock())) return null;
            if (!mode.equals("all") && old.isAir() != mode.equals("air")) return null;
            return pattern.sample(frame, pos.getX(), pos.getY(), pos.getZ(), true);
        }, finish(tower, reply, t("Fill", "Riempimento"))));
    }

    /** Sezione testuale del mondo: un carattere per blocco, con legenda. */
    private static JsonObject slice(ServerWorld world, Tower tower, JsonObject req) {
        String axis = str(req, "axis");
        check(Set.of("x", "y", "z").contains(axis), t("axis must be x, y or z", "axis deve essere x, y o z"));
        check(tower != null || (req.has("a1") && req.has("b1")), t("Without a tower at, a0, a1, b0, b1 are needed", "Senza una torre servono at, a0, a1, b0, b1"));
        boolean flat = axis.equals("y");
        int at = req.has("at") ? num(req, "at") : (int) (axis.equals("x") ? tower.cx : axis.equals("z") ? tower.cz : (tower.yMin + tower.yMax) / 2);
        int r = tower == null ? 0 : tower.radius + 1;
        double ca = tower == null ? 0 : axis.equals("x") ? tower.cz : tower.cx;
        int a0 = req.has("a0") ? num(req, "a0") : (int) ca - r, a1 = req.has("a1") ? num(req, "a1") : (int) ca + r;
        int b0 = req.has("b0") ? num(req, "b0") : flat ? (int) tower.cz - r : tower.yMin;
        int b1 = req.has("b1") ? num(req, "b1") : flat ? (int) tower.cz + r : tower.yMax;
        check(a0 <= a1 && b0 <= b1 && (long) a1 - a0 < 400 && (long) b1 - b0 < 400, t("Slice empty or larger than 400x400", "Sezione vuota o piu' grande di 400x400"));
        int step = req.has("step") ? Math.max(1, num(req, "step")) : Math.max(1, (Math.max(a1 - a0, b1 - b0) + 1) / 100 + 1);
        String symbols = "#OXABCDEFGHIJKLMNPQRSTUVWYZabcdefghijklmnopqrstuvwxyz0123456789@%&*+=~";
        Map<Block, Character> legend = new LinkedHashMap<>();
        StringBuilder text = new StringBuilder();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int i = 0; i <= (b1 - b0) / step; i++) {
            // Sezioni verticali: riga in alto = Y piu' alta. Pianta: riga in alto = Z minima (nord).
            int b = flat ? b0 + i * step : b1 - i * step;
            text.append(String.format("%6d ", b));
            for (int a = a0; a <= a1; a += step) {
                switch (axis) {
                    case "x" -> pos.set(at, b, a);
                    case "z" -> pos.set(a, b, at);
                    default -> pos.set(a, at, b);
                }
                BlockState s = world.getBlockState(pos);
                text.append(s.isAir() ? '.' : legend.computeIfAbsent(s.getBlock(), k -> legend.size() < symbols.length() ? symbols.charAt(legend.size()) : '?'));
            }
            text.append('\n');
        }
        List<String> keys = new ArrayList<>();
        legend.forEach((b, c) -> keys.add(c + "=" + Registries.BLOCK.getId(b).getPath()));
        JsonObject out = result(true, "", null);
        out.addProperty("text", t("Slice ", "Sezione ") + axis + "=" + at + t(", step ", ", passo ") + step + t(" blocks, columns ", " blocchi, colonne ") + (axis.equals("x") ? "z " : "x ") + a0 + ".." + a1
                + t(", rows ", ", righe ") + (flat ? "z" : "y") + "\n" + text + t("Legend: .=air ", "Legenda: .=aria ") + String.join(" ", keys));
        return out;
    }
}
