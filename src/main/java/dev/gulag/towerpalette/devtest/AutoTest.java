package dev.gulag.towerpalette.devtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gulag.towerpalette.client.AgentChat;
import dev.gulag.towerpalette.client.BlockPickerScreen;
import dev.gulag.towerpalette.client.Config;
import dev.gulag.towerpalette.client.PatternLibrary;
import dev.gulag.towerpalette.client.PlatformScreen;
import dev.gulag.towerpalette.client.TowerClient;
import dev.gulag.towerpalette.client.TowerScreen;
import dev.gulag.towerpalette.client.mcp.McpServer;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;
import dev.gulag.towerpalette.core.Tower;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.StairsBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.dimension.DimensionOptionsRegistryHolder;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** SOLO SVILUPPO (escluso dal jar): ./gradlew runClient -Pautotest. Esercita la mod dal connettore MCP e dalla GUI. */
public final class AutoTest {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final List<String> FAILED = new ArrayList<>();
    private static boolean started;
    private static final MinecraftClient MC = MinecraftClient.getInstance();

    /** Chiamato quando appare il titolo. Aprire un mondo cambia tra le versioni, quindi lo fa chi chiama. */
    public static void start(Runnable create, java.util.function.Consumer<String> open) {
        if (started) return;
        started = true;
        String world = System.getenv("TP_WORLD"); // prova il passaggio di un salvataggio vecchio
        MC.send(() -> { if (world != null) open.accept(world); else create.run(); });
        Thread t = new Thread(() -> {
            try {
                if (world != null) legacy(); else script();
            } catch (Throwable e) {
                e.printStackTrace();
                FAILED.add("eccezione " + e);
            }
            System.out.println("[TP-TEST] RISULTATO: " + (FAILED.isEmpty() ? "TUTTO OK" : "FALLITI " + FAILED));
            MC.execute(MC::scheduleStop);
        });
        t.setDaemon(true);
        t.start();
    }

    public static String worldName() { return "tp_test_" + System.currentTimeMillis(); }

    public static LevelInfo level() { return new LevelInfo("tp_test", GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DataConfiguration.SAFE_MODE); }

    public static DimensionOptionsRegistryHolder flat(DynamicRegistryManager r) {
        return r.get(RegistryKeys.WORLD_PRESET).entryOf(WorldPresets.FLAT).value().createDimensionsRegistryHolder();
    }

    private static void check(boolean ok, String what) {
        System.out.println("[TP-TEST] " + (ok ? "OK " : "FAIL ") + what);
        if (!ok) FAILED.add(what);
    }

    private static <T> T onClient(Supplier<T> s) { return MC.submit(s).join(); }

    private static void sleep(int ms) throws InterruptedException { Thread.sleep(ms); }

    private static HttpResponse<String> post(String body, String token, String origin) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(Config.get().url())).POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (origin != null) b.header("Origin", origin);
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonObject tool(String name, String args) throws Exception {
        String body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"" + name + "\",\"arguments\":" + args + "}}";
        return JsonParser.parseString(post(body, Config.get().mcpToken, null).body()).getAsJsonObject().getAsJsonObject("result");
    }

    private static String text(JsonObject r) { return r.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }

    private static String ok(String name, String args) throws Exception {
        JsonObject r = tool(name, args);
        String s = text(r);
        check(!r.has("isError"), name + " " + args + " -> " + (s.length() > 160 ? s.substring(0, 160) + "..." : s));
        return s;
    }

    private static void fails(String name, String args) throws Exception {
        JsonObject r = tool(name, args);
        check(r.has("isError"), "rifiutato: " + name + " " + args + " -> " + text(r));
    }

    private static Block at(int x, int y, int z) {
        var s = MC.getServer();
        return s.submit(() -> s.getOverworld().getBlockState(new BlockPos(x, y, z)).getBlock()).join();
    }

    private static BlockState state(int x, int y, int z) {
        var s = MC.getServer();
        return s.submit(() -> s.getOverworld().getBlockState(new BlockPos(x, y, z))).join();
    }

    private static Tower tower() { return onClient(TowerClient::tower); }

    /** Torre inclusa nella mod: spawn, moduli, anelli, contorno con scale, muri e piani separati, default. */
    private static void gulag() throws Exception {
        ok("teleport", "{\"x\":600.5,\"y\":-60,\"z\":0.5}");
        sleep(2500);
        MC.execute(() -> MC.player.getAbilities().flying = true);
        onClient(() -> { MC.setScreen(new TowerScreen()); return null; });
        shot("g0_senza_torre");
        clickButton("▼");
        shot("g0_tendina");
        clickButton("Torre di Gulag");
        clickButton("Spawna Torre di Gulag");
        shot("g0_conferma");
        onClient(() -> { MC.setScreen(null); return null; });
        ok("spawn_tower", "{\"preset\":\"gulag\"}");
        check(tower() != null && at(630, 0, 0) != Blocks.AIR, "torre piazzata, muro " + at(630, 0, 0));
        ok("undo", "{}");
        ok("get_state", "{}");
        check(tower() == null && at(630, 0, 0) == Blocks.AIR && at(600, -61, 0) == Blocks.GRASS_BLOCK, "torre annullata del tutto");
        ok("teleport", "{\"x\":600.5,\"y\":-60,\"z\":0.5}");
        ok("spawn_tower", "{\"preset\":\"gulag\"}");
        fails("spawn_tower", "{\"preset\":\"gulag\"}");
        Tower t = tower();
        List<String> names = t.modules.stream().map(m -> m.name + "@" + m.y + "+" + m.height).toList();
        System.out.println("[TP-TEST] moduli " + names + " bordi " + t.trims.stream().map(r -> r.kind + "@" + r.y + ":" + r.size() + " " + r.blocks).toList());
        Tower.Module beams = t.modules.stream().filter(m -> m.name.equals("Travi")).findFirst().orElseThrow();
        check(beams.y == -18 && beams.height == 13, "le 4 travi sono un modulo solo");
        check(t.trims.stream().filter(r -> !r.isContour()).mapToInt(r -> r.y).distinct().sorted().boxed().toList().equals(List.of(-37, -36, -26, 5, 25, 44, 58)), "anelli riconosciuti");
        Tower.Trim contour = t.trims.stream().filter(Tower.Trim::isContour).findFirst().orElseThrow();
        check(contour.y == 161 && contour.radius == 27 && contour.size() == 160, "contorno dello spawn Y " + contour.y + " r" + contour.radius + " celle " + contour.size());
        MC.execute(() -> MC.player.getAbilities().flying = true);
        shot("g1_spawn");

        // Dipingere tutto non tocca anelli e contorno.
        ok("apply", "{\"id\":\"all\"}");
        boolean quartz = true;
        for (Tower.Trim r : t.trims) for (int i = 0; i < r.size(); i++) quartz &= state(r.x(i), r.y, r.z(i)).getBlock().getTranslationKey().contains("quartz");
        check(quartz, "anelli e contorno ancora di quarzo dopo Applica tutto");

        // Scale: lato alto verso fuori, gradino verso il centro.
        ok("set_trim", "{\"id\":\"" + contour.id + "\",\"blocks\":\"quartz_stairs\"}");
        BlockState e = state(627, 161, 0), s = state(600, 161, 27), w = state(573, 161, 0), n = state(600, 161, -27);
        check(e.isOf(Blocks.QUARTZ_STAIRS) && e.get(StairsBlock.FACING).asString().equals("east") && s.get(StairsBlock.FACING).asString().equals("south")
                && w.get(StairsBlock.FACING).asString().equals("west") && n.get(StairsBlock.FACING).asString().equals("north"), "scale orientate: " + e + " " + s);
        ok("apply", "{\"id\":\"" + t.top().id + "\"}");
        check(state(627, 161, 0).equals(e), "le scale resistono ad Applica");
        ok("teleport", "{\"x\":600.5,\"y\":167,\"z\":0.5,\"yaw\":-90,\"pitch\":20}");
        MC.execute(() -> MC.player.getAbilities().flying = true);
        shot("g2_scale");
        ok("teleport", "{\"x\":616.5,\"y\":166,\"z\":16.5,\"yaw\":-45,\"pitch\":45}");
        shot("g2_scale_angolo");
        ok("undo", "{}");
        ok("undo", "{}");
        check(state(627, 161, 0).isOf(Blocks.QUARTZ_BLOCK) && tower().trim(contour.id).blocks.equals("quartz_block"), "contorno annullato");

        // Contorno nuovo.
        fails("add_contour", "{\"y\":20,\"radius\":10}");
        ok("add_contour", "{\"y\":150,\"radius\":29,\"blocks\":\"quartz_stairs\"}");
        check(state(629, 150, 0).isOf(Blocks.QUARTZ_STAIRS), "contorno nuovo a Y 150");
        String made = tower().trims.get(tower().trims.size() - 1).id;
        ok("remove_trim", "{\"id\":\"" + made + "\"}");
        check(state(629, 150, 0).isAir(), "contorno nuovo tolto");

        // Muri e piani separati: Layer 1 ha il muro a raggio 30 e un pavimento a Y 112.
        Tower.Segment layer = t.segments.get(1);
        Block wall = at(630, 120, 0);
        ok("set_segment", "{\"id\":\"" + layer.id + "\",\"part\":\"floor\",\"pattern\":{\"name\":\"p\",\"base\":\"lime_concrete\",\"rules\":[]}}");
        ok("apply", "{\"id\":\"" + layer.id + "\",\"surface\":\"floor\"}");
        int[] lime = {0, 0};
        for (int x = 570; x <= 630; x++) if (at(x, 112, 0) == Blocks.LIME_CONCRETE || at(x, 112, 5) == Blocks.LIME_CONCRETE) lime[0]++;
        for (int y = 114; y <= 133; y++) if (at(630, y, 0) == Blocks.LIME_CONCRETE) lime[1]++;
        check(lime[0] > 10 && lime[1] == 0 && at(630, 120, 0) == wall, "dipinto solo il piano: " + lime[0] + " piano, " + lime[1] + " muro");

        // Moduli: il vetro si porta dietro l'anello, le travi restano insieme, il default rimette tutto.
        Tower.Module glass = t.modules.stream().filter(m -> m.y == 25).findFirst().orElseThrow();
        Tower.Trim ring = t.trims.stream().filter(r -> r.y == 25).findFirst().orElseThrow();
        ok("move_module", "{\"id\":\"" + glass.id + "\",\"y\":30}");
        check(state(ring.x(0), 30, ring.z(0)).isOf(Blocks.QUARTZ_BLOCK) && state(ring.x(0), 25, ring.z(0)).isAir() && tower().trim(ring.id).y == 30, "anello spostato con il vetro");
        fails("move_module", "{\"id\":\"" + glass.id + "\",\"y\":-15}");
        ok("move_module", "{\"id\":\"" + beams.id + "\",\"y\":-20}");
        check(at(600, -20, -2) == Blocks.LIME_STAINED_GLASS && at(600, -18, -2) == Blocks.AIR, "travi spostate insieme");
        ok("remove_module", "{\"id\":\"" + t.modules.get(0).id + "\",\"clear\":true}");
        ok("reset_modules", "{}");
        List<String> after = tower().modules.stream().map(m -> m.name + "@" + m.y + "+" + m.height).toList();
        check(after.equals(names) && tower().trim(ring.id).y == 25 && at(600, -18, -2) == Blocks.LIME_STAINED_GLASS && state(ring.x(0), 25, ring.z(0)).isOf(Blocks.QUARTZ_BLOCK), "moduli default " + after);
        ok("undo", "{}");
        check(tower().modules.size() == names.size() - 1 && tower().module(beams.id).y == -20 && at(600, -20, -2) == Blocks.LIME_STAINED_GLASS, "default annullato");
        ok("reset_modules", "{}");

        // Schermata.
        onClient(() -> { MC.setScreen(null); return null; });
        ok("teleport", "{\"x\":600.5,\"y\":20,\"z\":-10.5,\"yaw\":0,\"pitch\":50}");
        shot("g3_vetri");
        ok("teleport", "{\"x\":600.5,\"y\":-22,\"z\":-25.5,\"yaw\":0,\"pitch\":15}");
        shot("g3_finale");
        ok("open_menu", "{}");
        sleep(1500);
        shot("g4_panoramica");
        ok("open_menu", "{\"id\":\"" + t.top().id + "\"}");
        clickButton("Contorno");
        sleep(1000);
        shot("g5_contorno");
        clickButton("Opzioni");
        ok("open_menu", "{\"id\":\"" + t.segments.get(4).id + "\"}");
        shot("g6_opzioni_anelli");
        clickButton("Pattern");
        clickButton("Vedi: tutti");
        shot("g7_muri");
        clickButton("Vedi: muri");
        clickButton("Vedi: piani");
        ok("open_menu", "{\"id\":\"" + beams.id + "\"}");
        sleep(500);
        int[] h = onClient(() -> ((TowerScreen) MC.currentScreen).handle(beams.id));
        onClient(() -> { MC.currentScreen.mouseClicked(h[0], h[1], 0); MC.currentScreen.mouseDragged(h[0], h[1] - 10, 0, 0, -10); return null; });
        shot("g8_trascina");
        onClient(() -> { MC.currentScreen.mouseDragged(h[0], h[1] + 1, 0, 0, 0); return null; });
        onClient(() -> { MC.currentScreen.mouseDragged(h[0], h[1], 0, 0, 10); MC.currentScreen.mouseReleased(h[0], h[1], 0); return null; });
        onClient(() -> { for (int i = 0; i < 6; i++) ((PlatformScreen) MC.currentScreen).scrolled(h[0] + 40, h[1], 1); return null; });
        shot("g9_zoom");
        int[] h2 = onClient(() -> ((TowerScreen) MC.currentScreen).handle(beams.id));
        check(Math.abs(h2[1] - h[1]) <= 12, "lo zoom resta sotto il mouse: " + h[1] + " -> " + h2[1]);
        clickButton("- Segmento");
        sleep(300);
        check(onClient(() -> MC.currentScreen instanceof TowerScreen), "- Segmento senza selezione non apre la conferma");
        onClient(() -> { MC.setScreen(null); return null; });
    }

    /** Modulo con raggio troppo grande, segmento libero sopra agli altri, blocchi casuali. */
    private static void overlay() throws Exception {
        ok("undo", "{}");
        ok("reset_modules", "{}");
        Tower.Module lime = tower().modules.stream().filter(m -> m.name.equals("Anello lime")).findFirst().orElseThrow();
        int wall = at(630, -37, 0) == Blocks.AIR ? 0 : 1;
        ok("set_module", "{\"id\":\"" + lime.id + "\",\"radius\":37}");
        ok("capture_module", "{\"id\":\"" + lime.id + "\"}");
        check(wall == 1 && tower().module(lime.id).placedRadius == 29, "il modulo si ferma al muro: raggio " + tower().module(lime.id).placedRadius);
        // Un salvataggio della 1.0.1 puo' avere gia' il raggio sbagliato.
        var f = dev.gulag.towerpalette.server.TowerServer.class.getDeclaredField("towers");
        f.setAccessible(true);
        for (Object x : ((java.util.Map<?, ?>) f.get(null)).values()) ((Tower) x).module(lime.id).placedRadius = 31;
        ok("move_module", "{\"id\":\"" + lime.id + "\",\"y\":-32}");
        check(at(630, -37, 0) != Blocks.AIR && at(-30 + 600, -37, 0) != Blocks.AIR && at(605, -37, 5) == Blocks.AIR && tower().module(lime.id).y == -32, "anello lime spostato, muro intatto");

        ok("set_segment", "{\"name\":\"Sopra\",\"y0\":20,\"y1\":30,\"radius\":32,\"pattern\":{\"name\":\"p\",\"base\":\"lime_concrete\",\"rules\":[]}}");
        String id = tower().segments.stream().filter(s -> s.name.equals("Sopra")).findFirst().orElseThrow().id;
        ok("apply", "{\"id\":\"all\"}");
        check(at(630, 24, 0) == Blocks.LIME_CONCRETE && at(630, 35, 0) != Blocks.LIME_CONCRETE && at(630, 15, 0) != Blocks.LIME_CONCRETE, "il segmento sottile vince su quello sotto");
        ok("open_menu", "{\"id\":\"" + id + "\"}");
        sleep(800);
        int[] h = onClient(() -> ((TowerScreen) MC.currentScreen).segmentHandle(id));
        onClient(() -> { MC.currentScreen.mouseClicked(h[0], h[1], 0); MC.currentScreen.mouseDragged(h[0], h[1] - 60, 0, 0, -60); return null; });
        shot("h1_segmento");
        onClient(() -> { MC.currentScreen.mouseReleased(h[0], h[1] - 60, 0); return null; });
        sleep(800);
        Tower.Segment moved = tower().segment(id);
        check(moved.y0 > 60 && moved.y1 - moved.y0 == 10, "segmento trascinato intero: Y " + moved.y0 + ".." + moved.y1);
        check(tower().segments.stream().filter(s -> s.name.equals("Vetri")).allMatch(s -> s.y0 == 8 && s.y1 == 58), "i vicini restano fermi");
        ok("apply", "{\"id\":\"all\"}");
        check(at(630, moved.y0 + 5, 0) == Blocks.LIME_CONCRETE && at(630, 24, 0) != Blocks.LIME_CONCRETE, "la vecchia posizione torna del pattern sotto");

        ok("set_segment", "{\"id\":\"" + id + "\",\"pattern_id\":\"casuale\"}");
        clickButton("Colori");
        sleep(500);
        shot("h2_casuali");
        int[] add = onClient(() -> ((TowerScreen) MC.currentScreen).blockTile(0));
        click(add[0], add[1]);
        check(onClient(() -> MC.currentScreen instanceof BlockPickerScreen), "elenco dei blocchi aperto");
        shot("h3_elenco");
        for (String name : new String[]{"diamond_block", "red_wool"}) {
            onClient(() -> { ((net.minecraft.client.gui.widget.TextFieldWidget) MC.currentScreen.children().get(0)).setText(name); return null; });
            int[] c = onClient(() -> ((BlockPickerScreen) MC.currentScreen).cell(0));
            click(c[0], c[1]);
        }
        shot("h4_cerca");
        clickButton("Fatto");
        sleep(1200);
        String base = tower().segment(id).pattern.base;
        check(base.endsWith(",diamond_block,red_wool") && tower().segment(id).floorPattern.base.equals(base), "blocchi aggiunti: " + base);
        int[] first = onClient(() -> ((TowerScreen) MC.currentScreen).blockTile(1));
        click(first[0], first[1]);
        sleep(1200);
        check(!tower().segment(id).pattern.base.startsWith("stone,"), "blocco tolto: " + tower().segment(id).pattern.base);
        shot("h5_colori");
        clickButton("Applica segmento");
        sleep(1500);
        java.util.Set<Block> seen = new java.util.HashSet<>();
        for (int y = moved.y0; y <= moved.y1; y++) for (int z = -3; z <= 3; z++) seen.add(at(630, y, z));
        check(seen.contains(Blocks.DIAMOND_BLOCK) && seen.contains(Blocks.RED_WOOL) && !seen.contains(Blocks.STONE) && !seen.contains(Blocks.LIME_CONCRETE), "muro a blocchi casuali: " + seen);
        // Lista lunga: deve passare intera dalla rete e restare ridipingibile.
        String many = net.minecraft.registry.Registries.BLOCK.stream().filter(b -> b.getDefaultState().isFullCube(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN) && !b.getDefaultState().hasBlockEntity())
                .map(b -> net.minecraft.registry.Registries.BLOCK.getId(b).getPath()).filter(n -> !n.contains("sand") && !n.contains("gravel") && !n.contains("powder") && !n.equals("bedrock") && !n.equals("barrier")).limit(300).collect(java.util.stream.Collectors.joining(","));
        ok("set_segment", "{\"id\":\"" + id + "\",\"pattern\":{\"name\":\"tanti\",\"base\":\"" + many + "\",\"rules\":[]}}");
        ok("apply", "{\"id\":\"" + id + "\"}");
        ok("apply", "{\"id\":\"" + id + "\"}");
        onClient(() -> { MC.setScreen(null); return null; });
        ok("teleport", "{\"x\":605.5,\"y\":" + (moved.y0 + 3) + ",\"z\":0.5,\"yaw\":-90,\"pitch\":0}");
        shot("h6_mondo");
    }

    private static void shot(String name) throws Exception {
        sleep(700);
        onClient(() -> { ScreenshotRecorder.saveScreenshot(MC.runDirectory, name + ".png", MC.getFramebuffer(), t -> {}); return null; });
        sleep(300);
    }

    private static void click(double x, double y) { onClient(() -> { Screen s = MC.currentScreen; s.mouseClicked(x, y, 0); if (MC.currentScreen == s) s.mouseReleased(x, y, 0); return null; }); }

    private static void clickButton(String label) {
        boolean found = onClient(() -> {
            for (var e : MC.currentScreen.children()) {
                if (e instanceof net.minecraft.client.gui.widget.ButtonWidget b && b.getMessage().getString().startsWith(label)) { b.onPress(); return true; }
            }
            return false;
        });
        check(found, "pulsante " + label);
    }

    /** Tasto vero, dal messaggio di Windows: Ctrl+V si legge dallo stato della tastiera di GLFW. */
    private static void key(int vk, int scan, boolean down) {
        long window = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(MC.getWindow().getHandle());
        org.lwjgl.system.windows.User32.PostMessage(window, down ? 0x100 : 0x101, vk, 1L | (long) scan << 16 | (down ? 0 : 0xC0000000L));
    }

    private static String chatText() { return onClient(() -> ((net.minecraft.client.gui.widget.TextFieldWidget) MC.currentScreen.children().get(0)).getText()); }

    private static void paste(String text) throws Exception {
        onClient(() -> { MC.setScreen(new net.minecraft.client.gui.screen.ChatScreen("")); MC.keyboard.setClipboard(text); return null; });
        key(0x11, 0x1D, true);
        key(0x56, 0x2F, true);
        key(0x56, 0x2F, false);
        key(0x11, 0x1D, false);
        sleep(500);
        // Il Ctrl simulato non esiste per Windows, che quindi scrive anche una "v": con quello vero non succede.
        if (chatText().endsWith("v")) press(259);
    }

    private static void press(int key) { onClient(() -> { MC.currentScreen.keyPressed(key, 0, 0); return null; }); }

    /** Il comando d'esempio della guida, incollato in chat come farebbe una persona. */
    private static void patternCommand() throws Exception {
        java.nio.file.Path guide = MC.runDirectory.toPath().toAbsolutePath().normalize().getParent().resolve("docs/AI_GUIDE.md");
        if (!java.nio.file.Files.exists(guide)) guide = guide.getParent().getParent().getParent().resolve("docs/AI_GUIDE.md");
        String command = java.nio.file.Files.readAllLines(guide).stream().filter(l -> l.startsWith("/tower pattern Spirale")).findFirst().orElseThrow();
        // Gli appunti sono di tutto il PC: se girano piu' test insieme, uno alla volta.
        try (var lock = new java.io.RandomAccessFile(System.getProperty("java.io.tmpdir") + "/tp_test_clipboard.lock", "rw")) {
            lock.getChannel().lock();
            pasteCommand(command);
        }
        ok("delete_pattern", "{\"id\":\"custom_spirale_arcobaleno\"}");
        if (!"comando".equals(System.getenv("TP_PART"))) return;
        rainbow();
    }

    private static void pasteCommand(String command) throws Exception {
        String clipboard = onClient(() -> MC.keyboard.getClipboard());
        for (PatternDef p : List.copyOf(PatternLibrary.custom())) if (p.name.equals("Spirale arcobaleno")) onClient(() -> { PatternLibrary.delete(p.id); return null; });
        int before = PatternLibrary.custom().size();
        try {
            paste(command);
            check(chatText().equals(command), "comando incollato intero: " + chatText().length() + " di " + command.length());
            shot("c1_incollato");
            press(257);
            PatternDef made = PatternLibrary.get("custom_spirale_arcobaleno"), builtIn = Presets.pattern("spirale_arcobaleno").copy();
            builtIn.id = made.id;
            check(Presets.GSON.toJson(made).equals(Presets.GSON.toJson(builtIn)), "pattern aggiunto, uguale a quello incluso");
            paste(command);
            press(257);
            check(PatternLibrary.custom().size() == before + 1, "ripetuto: nessun doppione");
            for (String bad : new String[]{command.substring(0, command.indexOf(";$p<8") + 1), command.replace("$p=", "$q="), "/tower pattern x;stone;r<3;!", "/tower pattern x;@muro;stone;!"}) {
                paste(bad);
                press(257);
            }
            check(PatternLibrary.custom().size() == before + 1, "comandi rotti rifiutati");
            PatternDef floor = onClient(() -> PatternLibrary.addCompact("Prova compatta;@floor;@raw;$p=mod(x, 4);;$p==0 stone, dirt;!"));
            check(floor.kind.equals("floor") && floor.coords.equals("raw") && floor.base.isEmpty() && floor.rules.get(0).when.equals("mod(x,4)==0") && floor.rules.get(0).blocks.equals("stone,dirt"), "opzioni, base vuota e sigla con ==");
            onClient(() -> { PatternLibrary.delete(floor.id); return null; });
            shot("c2_risposta");
        } finally {
            onClient(() -> { MC.keyboard.setClipboard(clipboard); return null; });
        }
    }

    private static void rainbow() throws Exception {
        ok("teleport", "{\"x\":600.5,\"y\":-60,\"z\":0.5}");
        sleep(2500);
        MC.execute(() -> MC.player.getAbilities().flying = true);
        ok("spawn_tower", "{\"preset\":\"gulag\"}");
        String id = tower().segments.stream().max(java.util.Comparator.comparingInt(s -> s.y1 - s.y0)).orElseThrow().id;
        ok("set_segment", "{\"id\":\"" + id + "\",\"pattern_id\":\"spirale_arcobaleno\",\"scale\":1,\"rotation\":0}");
        ok("apply", "{\"id\":\"" + id + "\"}");
        Tower.Segment s = tower().segment(id);
        for (int[] v : new int[][]{{0, 35}, {180, 35}, {90, 0}}) { // 90: di fronte alla giunta di atan2
            ok("teleport", "{\"x\":" + (v[0] == 90 ? 625.5 : 600.5) + ",\"y\":" + (s.y0 + 38) + ",\"z\":" + (v[0] == 0 ? -25.5 : v[0] == 180 ? 25.5 : 0.5) + ",\"yaw\":" + v[0] + ",\"pitch\":" + v[1] + "}");
            MC.execute(() -> MC.player.getAbilities().flying = true);
            sleep(2500);
            shot("c3_arcobaleno_" + v[0]);
        }
    }

    /** Selettore, nomi, messaggi del server e guida per l'IA. */
    private static void language() throws Exception {
        String init = post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}", Config.get().mcpToken, null).body();
        String instructions = JsonParser.parseString(init).getAsJsonObject().getAsJsonObject("result").get("instructions").getAsString();
        check(instructions.length() <= 2048 && instructions.contains("get_guide"), "istruzioni MCP: " + instructions.length() + " caratteri");
        String guide = text(tool("get_guide", "{}"));
        check(guide.startsWith("# TowerPalette") && guide.contains("/tower pattern"), "guida dal connettore: " + guide.length() + " caratteri");
        List<String> commands = guide.lines().filter(l -> l.startsWith("/tower pattern ") && !l.contains("FORMULA ")).toList();
        for (String c : commands) {
            boolean had = c.length() <= 256;
            List<PatternDef> before = onClient(() -> List.copyOf(PatternLibrary.custom()));
            PatternDef p = onClient(() -> PatternLibrary.addCompact(c.substring("/tower pattern ".length())));
            if (before.stream().noneMatch(x -> x.id.equals(p.id))) onClient(() -> { PatternLibrary.delete(p.id); return null; });
            check(had, "comando della guida: " + p.name + ", " + c.length() + " caratteri");
        }
        check(commands.size() >= 3, "esempi nella guida: " + commands.size());

        onClient(() -> { MC.setScreen(new dev.gulag.towerpalette.client.SettingsScreen(new TowerScreen())); return null; });
        clickButton("Lingua: Italiano");
        shot("l1_settings");
        clickButton("Back");
        shot("l2_tower");
        clickButton("Detect tower here");
        check(text(tool("list_patterns", "{}")).contains("piano_anguria | Watermelon floor | floor"), "pattern in inglese");
        String none = text(tool("undo", "{}"));
        check(none.equals("Nothing to undo"), "messaggio del server in inglese: " + none);
        onClient(() -> { MC.setScreen(new dev.gulag.towerpalette.client.SettingsScreen(null)); return null; });
        clickButton("Language: English");
        onClient(() -> { MC.setScreen(null); return null; });
        none = text(tool("undo", "{}"));
        check(none.equals("Niente da annullare") && text(tool("list_patterns", "{}")).contains("Piano anguria"), "di nuovo in italiano: " + none);
    }

    private static void view(String name, double x, double y, double z, int yaw, int pitch) throws Exception {
        ok("teleport", "{\"x\":" + x + ",\"y\":" + y + ",\"z\":" + z + ",\"yaw\":" + yaw + ",\"pitch\":" + pitch + "}");
        MC.execute(() -> MC.player.getAbilities().flying = true);
        sleep(1500);
        shot(name);
    }

    private static String segment(String json) throws Exception {
        ok("set_segment", json);
        return tower().segments.stream().filter(s -> json.contains("\"" + s.name + "\"")).findFirst().orElseThrow().id;
    }

    /** Immagini del README: TP_PART=foto, in run/screenshots/d_*.png. */
    private static void photos() throws Exception {
        onClient(() -> { Config.get().language = "en"; return null; });
        sleep(200);
        onClient(() -> { MC.getWindow().setWindowedSize(1280, 720); MC.options.hudHidden = true; return null; });
        var server = MC.getServer();
        server.submit(() -> server.getCommandManager().executeWithPrefix(server.getCommandSource(), "effect give @a minecraft:night_vision infinite 0 true")).join();
        ok("teleport", "{\"x\":600.5,\"y\":-60,\"z\":0.5}");
        sleep(2500);
        MC.execute(() -> MC.player.getAbilities().flying = true);
        ok("spawn_tower", "{\"preset\":\"gulag\"}");
        view("d_gulag_vetri", 600.5, 54, -24.5, 0, 50);
        view("d_gulag_finale", 600.5, -22, -25.5, 0, 15);
        view("d_gulag_spawn", 600.5, 170, -24.5, 0, 35);
        ok("open_menu", "{\"id\":\"" + tower().segments.get(4).id + "\"}");
        sleep(1500);
        shot("d_menu");
        clickButton("Colors");
        sleep(800);
        shot("d_colori");
        PatternDef edit = Presets.pattern("spirale_arcobaleno");
        ok("set_segment", "{\"id\":\"" + tower().segments.get(4).id + "\",\"pattern_id\":\"" + edit.id + "\"}");
        clickButton("Pattern");
        clickButton("Duplicate");
        sleep(800);
        shot("d_editor");
        onClient(() -> { MC.setScreen(null); return null; });
        ok("undo", "{}");
        check(tower() == null, "torre tolta");

        String box = "\"x1\":569,\"z1\":-31,\"x2\":631,\"z2\":31,\"blocks\":\"white_concrete\"";
        ok("fill", "{" + box + ",\"y1\":-60,\"y2\":60,\"formula\":\"r>=29.5&&r<31\"}");
        ok("fill", "{" + box + ",\"y1\":-60,\"y2\":-60,\"formula\":\"r<29.5\"}");
        ok("set_tower", "{\"cx\":600,\"cz\":0,\"radius\":30,\"yMin\":-60,\"yMax\":60}");
        for (Tower.Segment s : List.copyOf(tower().segments)) ok("remove_segment", "{\"id\":\"" + s.id + "\"}");
        String wall = segment("{\"name\":\"Muro\",\"y0\":-59,\"y1\":60,\"radius\":30,\"pattern_id\":\"spirale_arcobaleno\"}");
        segment("{\"name\":\"Fondo\",\"y0\":-60,\"y1\":-60,\"radius\":30,\"surface\":\"floor\",\"pattern_id\":\"gorgo\"}");
        ok("apply", "{\"id\":\"all\"}");
        view("d_arcobaleno", 600.5, 45, 0.5, 0, 90);
        view("d_arcobaleno_lato", 600.5, 10, -26.5, 0, 25);
        for (String id : new String[]{"aurora", "vene_plasma", "onde_ciliegia", "onde_smeraldo", "rombi_ciano", "viola_oro", "doppia_elica", "montagne", "zigzag"}) {
            ok("set_segment", "{\"id\":\"" + wall + "\",\"pattern_id\":\"" + id + "\"}");
            ok("apply", "{\"id\":\"" + wall + "\"}");
            view("d_p_" + id, 600.5, 10, -20.5, 0, 0);
        }
        ok("set_segment", "{\"id\":\"" + wall + "\",\"pattern_id\":\"spirale_arcobaleno\"}");
        ok("fill", "{" + box + ",\"y1\":-10,\"y2\":-10,\"formula\":\"r<29.5&&x<0\"}");
        ok("fill", "{" + box + ",\"y1\":-35,\"y2\":-35,\"formula\":\"r<29.5&&x>=0\"}");
        PatternDef melon = Presets.pattern("piano_anguria");
        PatternDef orange = Presets.pattern("piano_arancia");
        segment("{\"name\":\"Anguria\",\"y0\":-10,\"y1\":-10,\"radius\":30,\"surface\":\"floor\",\"pattern_id\":\"" + melon.id + "\"}");
        segment("{\"name\":\"Arancia\",\"y0\":-35,\"y1\":-35,\"radius\":30,\"surface\":\"floor\",\"pattern_id\":\"" + orange.id + "\"}");
        ok("apply", "{\"id\":\"all\"}");
        view("d_frutta", 600.5, 36, 0.5, 180, 90);
        view("d_frutta_lato", 600.5, 30, 20.5, 180, 60);
    }

    private static void legacy() throws Exception {
        while (MC.player == null || MC.world == null) sleep(500);
        sleep(3000);
        McpServer.start();
        ok("get_state", "{}");
        Tower t = tower();
        check(t.scanned && t.segments.stream().allMatch(s -> s.floorPattern != null && s.floorPattern.id.equals(s.pattern.id)), "salvataggio 1.0.0 convertito");
        System.out.println("[TP-TEST] moduli " + t.modules.stream().map(m -> m.name + "@" + m.y + "+" + m.height).toList()
                + " bordi " + t.trims.stream().map(r -> r.kind + "@" + r.y + ":" + r.size() + " " + r.blocks).toList());
        ok("apply", "{\"id\":\"all\"}");
        ok("undo", "{}");
    }

    private static void script() throws Exception {
        while (MC.player == null || MC.world == null) sleep(500);
        sleep(3000);
        for (PatternDef p : PatternLibrary.all()) {
            try { new CompiledPattern(p); } catch (IllegalArgumentException e) { check(false, "preset " + p.id + ": " + e.getMessage()); }
        }
        onClient(() -> { Config.get().language = "it"; dev.gulag.towerpalette.core.Lang.client(true); return null; }); // i pulsanti nel test sono in italiano
        PatternDef we = PatternLibrary.fromWorldEdit("//gmask red_wool\n//set 50%prismarine_bricks,50%oxidized_cut_copper\n//g -c diamond_block sin(sqrt(x^2+z^2)*0.35+atan2(z,x)*2)>0.2\n//gmask");
        check(we.coords.equals("center") && we.rules.size() == 1 && we.rules.get(0).blocks.equals("diamond_block"), "importa WorldEdit");

        check(McpServer.start() == null, "MCP avviato");
        String init = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}";
        check(post(init, null, null).statusCode() == 401, "senza token: 401");
        check(post(init, "sbagliato", null).statusCode() == 401, "token errato: 401");
        check(post(init, Config.get().mcpToken, "http://evil.example").statusCode() == 403, "Origin web: 403");
        check(post(init, Config.get().mcpToken, null).body().contains("towerpalette"), "initialize");
        check(post("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", Config.get().mcpToken, null).statusCode() == 202, "notifica: 202");

        language();
        if ("foto".equals(System.getenv("TP_PART"))) { photos(); return; }
        patternCommand();
        if ("comando".equals(System.getenv("TP_PART"))) return;

        // TP_PART=torre o canna: le due parti non dipendono l'una dall'altra e possono girare insieme.
        String part = System.getenv("TP_PART");
        if (!"canna".equals(part)) { gulag(); overlay(); }
        if ("torre".equals(part)) return;

        // Torre di prova: canna di raggio 20, spawn a T, vetri con buco, lava fatta a mano.
        ok("teleport", "{\"x\":0.5,\"y\":100,\"z\":0.5}");
        MC.execute(() -> MC.player.getAbilities().flying = true);
        ok("fill", "{\"x1\":-22,\"y1\":-59,\"z1\":-22,\"x2\":22,\"y2\":60,\"z2\":22,\"blocks\":\"white_concrete\",\"formula\":\"r>=19.5&&r<21.5\"}");
        ok("fill", "{\"x1\":-30,\"y1\":45,\"z1\":-30,\"x2\":30,\"y2\":60,\"z2\":30,\"blocks\":\"air\",\"formula\":\"r<29.5\",\"mode\":\"all\"}");
        ok("fill", "{\"x1\":-30,\"y1\":45,\"z1\":-30,\"x2\":30,\"y2\":60,\"z2\":30,\"blocks\":\"white_concrete\",\"formula\":\"r>=27.5&&r<29.5\"}");
        ok("fill", "{\"x1\":-30,\"y1\":44,\"z1\":-30,\"x2\":30,\"y2\":44,\"z2\":30,\"blocks\":\"white_concrete\",\"formula\":\"r>=11.5&&r<29.5\"}");
        int y = -20;
        for (String glass : new String[]{"red", "orange", "yellow"}) {
            ok("fill", "{\"x1\":-19,\"y1\":" + y + ",\"z1\":-19,\"x2\":19,\"y2\":" + y + ",\"z2\":19,\"blocks\":\"" + glass + "_stained_glass\",\"formula\":\"r<19.5&&(x-6)^2+z^2>16\"}");
            y -= 8;
        }
        ok("fill", "{\"x1\":-19,\"y1\":30,\"z1\":-19,\"x2\":19,\"y2\":30,\"z2\":19,\"blocks\":\"lava\",\"formula\":\"r>12&&r<19.5\"}");
        ok("teleport", "{\"x\":4.5,\"y\":10,\"z\":-3.5}");
        sleep(1500);
        ok("detect_tower", "{\"replace\":true}");
        ok("set_module", "{\"name\":\"Gelatina\",\"blocks\":\"slime_block\",\"shape\":\"r<0.6+sin(a*5)*0.3\",\"y\":10,\"radius\":18}");
        Tower t = onClient(TowerClient::tower);
        System.out.println("[TP-TEST] torre " + Presets.GSON.toJson(t));
        check(t.cx == 0 && t.cz == 0, "centro trovato " + t.cx + "," + t.cz);
        check(t.yMax == 60 && t.yMin >= -61 && t.yMin <= -59, "altezza trovata " + t.yMin + ".." + t.yMax);
        check(t.segments.size() == 7, "7 segmenti");
        check(t.modules.stream().map(m -> m.name + "@" + m.y).toList().equals(List.of("Lava@30", "Vetro rosso@-20", "Vetro arancio@-28", "Vetro giallo@-36", "Gelatina@10")),
                "moduli riconosciuti " + t.modules.stream().map(m -> m.name + "@" + m.y).toList());
        check(t.trims.size() == 1 && t.trims.get(0).isContour() && t.trims.get(0).y == 44 && t.trims.get(0).radius == 12, "contorno riconosciuto");
        fails("detect_tower", "{}");

        // Applicazione, protezione dei blocchi trasparenti, annullamento.
        ok("apply", "{\"id\":\"all\"}");
        check(at(20, 0, 0) != Blocks.WHITE_CONCRETE, "muro dipinto: " + at(20, 0, 0));
        check(at(0, -20, 0) == Blocks.RED_STAINED_GLASS, "vetro intatto");
        check(at(15, 30, 0) == Blocks.LAVA, "lava intatta");
        ok("undo", "{}");
        check(at(20, 0, 0) == Blocks.WHITE_CONCRETE && at(20, -50, 0) == Blocks.WHITE_CONCRETE && at(28, 50, 0) == Blocks.WHITE_CONCRETE, "un solo annulla per tutta la torre");
        fails("apply", "{\"id\":\"inesistente\"}");
        ok("apply", "{\"id\":\"all\"}");
        String last = t.segments.get(6).id;
        ok("set_segment", "{\"id\":\"" + last + "\",\"pattern_id\":\"zigzag\",\"palette\":\"Oro\",\"scale\":2}");
        ok("apply", "{\"id\":\"" + last + "\"}");
        fails("set_segment", "{\"id\":\"" + last + "\",\"pattern\":{\"name\":\"x\",\"coords\":\"center\",\"base\":\"stone\",\"rules\":[{\"when\":\"sin(x\",\"blocks\":\"dirt\"}]}}");
        fails("set_segment", "{\"id\":\"" + last + "\",\"y0\":-500}");
        fails("fill", "{\"x1\":0,\"y1\":0,\"z1\":0,\"x2\":5000,\"y2\":100,\"z2\":5000,\"blocks\":\"stone\"}");

        // Moduli: slime generato, spostato, respinto se occupato; lava fatta a mano agganciata e spostata.
        String slime = t.modules.get(4).id, lava = t.modules.get(0).id;
        ok("move_module", "{\"id\":\"" + slime + "\",\"y\":15}");
        ok("place_module", "{\"id\":\"" + slime + "\"}");
        check(at(0, 15, 0) == Blocks.SLIME_BLOCK, "slime a Y 15");
        ok("move_module", "{\"id\":\"" + slime + "\",\"y\":5}");
        check(at(0, 15, 0) == Blocks.AIR && at(0, 5, 0) == Blocks.SLIME_BLOCK, "slime spostato a Y 5");
        fails("move_module", "{\"id\":\"" + slime + "\",\"y\":-20}");
        check(at(0, 5, 0) == Blocks.SLIME_BLOCK, "slime fermo dopo il rifiuto");
        ok("undo", "{}");
        check(at(0, 15, 0) == Blocks.SLIME_BLOCK && at(0, 5, 0) == Blocks.AIR, "spostamento annullato");
        ok("move_module", "{\"id\":\"" + lava + "\",\"y\":25}");
        sleep(2500);
        check(at(15, 25, 0) == Blocks.LAVA && at(15, 30, 0) == Blocks.AIR && at(15, 24, 0) == Blocks.AIR && at(0, 25, 0) == Blocks.AIR, "lava spostata e ferma");

        ok("save_pattern", "{\"pattern\":{\"name\":\"Prova IA\",\"base\":\"black_concrete\",\"rules\":[{\"when\":\"sin(a*3)>0\",\"blocks\":\"lime_concrete\"}]}}");
        check(onClient(() -> PatternLibrary.isCustom("custom_prova_ia")), "preset personale salvato");
        System.out.println(ok("view_slice", "{\"axis\":\"z\",\"step\":3}"));
        JsonObject pic = tool("screenshot", "{}").getAsJsonArray("content").get(0).getAsJsonObject();
        check(pic.get("type").getAsString().equals("image") && pic.get("data").getAsString().length() > 1000, "screenshot MCP");

        // Il menu di pausa non deve bloccare l'IA.
        onClient(() -> { MC.setScreen(new GameMenuScreen(true)); return null; });
        sleep(5000);
        System.out.println("[TP-TEST] schermo " + MC.currentScreen + " busy " + McpServer.isBusy() + " remoto " + MC.getServer().isRemote() + " pausa " + (MC.currentScreen != null && MC.currentScreen.shouldPause()));
        check(onClient(MC::isPaused), "gioco in pausa");
        ok("teleport", "{\"x\":0.5,\"y\":40,\"z\":0.5,\"yaw\":0,\"pitch\":60}");
        onClient(() -> { MC.setScreen(null); return null; });
        shot("t0_mondo");
        ok("teleport", "{\"x\":0.5,\"y\":-6,\"z\":-14.5,\"yaw\":0,\"pitch\":25}");
        shot("t0_mondo2");

        gui(t);

        ok("delete_pattern", "{\"id\":\"custom_prova_ia\"}");
        if (System.getProperty("tp.agent") != null || System.getenv("TP_AGENT") != null) {
            onClient(() -> { AgentChat.ask("Dimmi in una frase quanti segmenti ha la torre e sposta il modulo slime a Y 10."); return null; });
            for (int i = 0; i < 90 && at(0, 10, 0) != Blocks.SLIME_BLOCK; i++) sleep(1000);
            check(at(0, 10, 0) == Blocks.SLIME_BLOCK, "/ai ha spostato lo slime");
            sleep(8000);
            shot("t9_ai");
        }
    }

    private static void gui(Tower t) throws Exception {
        ok("open_menu", "{}");
        shot("t1_panoramica");
        String vetri = t.segments.get(5).id;
        ok("open_menu", "{\"id\":\"" + vetri + "\"}");
        shot("t2_pattern");
        int w = MC.getWindow().getScaledWidth(), h = MC.getWindow().getScaledHeight();
        int pw = Math.min(w - 10, 510), ph = Math.min(h - 8, 290), px = (w - pw) / 2, py = (h - ph) / 2;
        int rx = px + 7 + pw * 48 / 100 + 6, cy = py + 36;
        click(rx + 14 + 4 + 44 * 3 + 10, cy + 14); // quarta casella: dopo quello personale e quello casuale
        sleep(1200);
        String chosen = onClient(() -> TowerClient.tower().segment(vetri).pattern.id);
        check(chosen.equals("rombi_ciano"), "clic sulla griglia: " + chosen);
        clickButton("Applica segmento");
        shot("t3_scelto");
        clickButton("Colori");
        shot("t4_colori");
        clickButton("Opzioni");
        shot("t5_opzioni");
        ok("open_menu", "{\"id\":\"" + t.modules.get(4).id + "\"}");
        shot("t6_modulo");
        // Trascina la freccia dello slime di 20 pixel verso il basso.
        int[] at = onClient(() -> ((TowerScreen) MC.currentScreen).handle(t.modules.get(4).id));
        int[] arrow = {at[0], at[1], onClient(() -> TowerClient.tower().module(t.modules.get(4).id).y)};
        onClient(() -> { MC.currentScreen.mouseClicked(arrow[0], arrow[1], 0); MC.currentScreen.mouseDragged(arrow[0], arrow[1] + 20, 0, 0, 20); return null; });
        shot("t7_trascina");
        onClient(() -> { MC.currentScreen.mouseReleased(arrow[0], arrow[1] + 20, 0); return null; });
        sleep(1000);
        int now = onClient(() -> TowerClient.tower().module(t.modules.get(4).id).y);
        check(now < arrow[2] && at(0, now, 0) == Blocks.SLIME_BLOCK, "freccia trascinata: Y " + arrow[2] + " -> " + now);
        ok("open_menu", "{\"id\":\"" + vetri + "\"}");
        sleep(300);
        clickButton("Pattern");
        click(rx + 14 + 4 + 10, cy + 14); // casella "+"
        shot("t8_editor");
        clickButton("Indietro");
        clickButton("Impostazioni");
        shot("t8_impostazioni");
        onClient(() -> { MC.setScreen(null); return null; });
    }
}
