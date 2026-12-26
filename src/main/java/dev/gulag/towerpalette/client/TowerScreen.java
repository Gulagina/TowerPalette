package dev.gulag.towerpalette.client;

import com.google.gson.JsonObject;
import dev.gulag.towerpalette.core.BlockMix;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;
import dev.gulag.towerpalette.core.Tower;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import static dev.gulag.towerpalette.core.Lang.t;

/** Schermata principale: a sinistra lo spaccato della torre tra moduli e segmenti, a destra pattern, colori e opzioni di cio' che e' selezionato. */
public final class TowerScreen extends PlatformScreen {
    private enum Tab { PATTERN, COLORI, OPZIONI, CONTORNO }

    private enum Drag { NONE, MODULE, SEGMENT, TOP, BOTTOM, SCROLL, PAN }

    /** Etichetta accanto alla torre, spostata quanto basta per non coprire le vicine. */
    private record Row<T>(T item, int y) {}

    private static final int TILE = 40, GAP = 4, SIDE = 76;
    private static final double MAX_ZOOM = 12;
    private static final String[] QUICK = {"lava", "slime_block", "end_rod[facing=up]", "glass", "honey_block",
            "magma_block", "cobweb", "red_stained_glass", "orange_stained_glass", "yellow_stained_glass"};

    private static final String[] TRIMS = {"quartz_block", "smooth_quartz", "quartz_bricks", "chiseled_quartz_block", "quartz_stairs",
            "smooth_quartz_stairs", "quartz_slab", "white_concrete", "polished_blackstone_stairs", "prismarine_brick_stairs"};

    // Restano tra un'apertura e l'altra.
    private static String selectedId = "";
    private static Tab tab = Tab.PATTERN;
    /** Parte del segmento su cui si lavora: "" = muri e piani, wall, floor. */
    private static String filter = "";
    private static String spawnPreset = Presets.towers().get(0).id();
    private static int scroll;

    @Nullable private Tower.Segment seg;
    @Nullable private Tower.Module mod;
    @Nullable private SectionView view;
    private boolean dirty, requested;
    private long lastEdit;
    private String status = "";
    private boolean statusOk = true;
    private Drag drag = Drag.NONE;
    private int dragY, dragFrom, dragMouse, seenRevision, blockScroll;
    /** Un clic senza trascinare su un segmento gia' scelto lo deseleziona. */
    private boolean wasSelected;
    private double zoom = 1, viewTop = Double.MAX_VALUE;
    private boolean spawnMenu;
    private String contourId = "", contourBlocks = "", ringBlocks = "";
    private int contourY, contourRadius;
    @Nullable private Text tooltip;

    private int px, py, pw, ph, lx, ly, lw, lh, th, rx, rw, cy, ch;

    public TowerScreen() { super(Text.literal(t("Tower", "Torre"))); }

    public static void select(String id) { selectedId = id; }

    // ---- struttura ----

    @Override
    protected void init() {
        pw = Math.min(width - 10, 510);
        ph = Math.min(height - 8, 290);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        lx = px + 7;
        ly = py + 17;
        lw = pw * 48 / 100;
        lh = ph - 17 - 38;
        th = lh - 36;
        rx = lx + lw + 6;
        rw = px + pw - 7 - rx;
        cy = ly + 19;
        ch = ly + lh - cy;
        if (!requested) {
            requested = true;
            send(TowerClient.op("get"));
        }
        relink();
        Tower t = TowerClient.tower();
        int by = py + ph - 23, bw = (pw - 14 - 12) / 4;
        String apply = mod != null ? t("Place", "Posiziona") : filter.equals("wall") ? t("Apply to walls", "Applica ai muri") : filter.equals("floor") ? t("Apply to floors", "Applica ai piani") : t("Apply segment", "Applica segmento");
        addDrawableChild(Ui.button(apply, lx, by, bw, 17, this::applySelected)).active = seg != null || mod != null;
        addDrawableChild(Ui.button(t("Apply all", "Applica tutto"), lx + bw + 4, by, bw, 17, () -> { if (flush()) send(TowerClient.op("apply", "all")); })).active = t != null;
        addDrawableChild(Ui.button(t("Undo", "Annulla"), lx + 2 * (bw + 4), by, bw, 17, () -> send(TowerClient.op("undo"))));
        addDrawableChild(Ui.button(t("Settings", "Impostazioni"), lx + 3 * (bw + 4), by, bw, 17, () -> client.setScreen(new SettingsScreen(this))));
        int half = (lw - 4) / 2, y1 = ly + th + 3, x2 = lx + half + 4;
        addDrawableChild(Ui.button(t("+ Segment", "+ Segmento"), lx, y1, half, 15, () -> create("setSegment", "segment"))).active = t != null;
        addDrawableChild(Ui.button(t("- Segment", "- Segmento"), x2, y1, half, 15, this::removeSegment)).active = t != null && !t.segments.isEmpty();
        addDrawableChild(Ui.button(t("+ Module", "+ Modulo"), lx, y1 + 17, half, 15, () -> create("setModule", "module"))).active = t != null;
        addDrawableChild(Ui.button(t("Default modules", "Moduli default"), x2, y1 + 17, half, 15, this::resetModules)).active = t != null;
        if (seg != null) initSegment();
        else if (mod != null) initModule();
        else initOverview(t);
    }

    private void initOverview(@Nullable Tower t) {
        int y = ly + lh - 18;
        addDrawableChild(Ui.button(t("Detect tower here", "Rileva torre qui"), rx, y, rw, 17, this::detect));
        if (t != null) return;
        addDrawableChild(Ui.button(t("Spawn ", "Spawna ") + Presets.tower(spawnPreset).name(), rx, y - 20, rw - 20, 17, this::spawnTower));
        addDrawableChild(Ui.button(spawnMenu ? "▲" : "▼", rx + rw - 18, y - 20, 18, 17, () -> { spawnMenu = !spawnMenu; clearAndInit(); }));
        List<Presets.TowerPreset> towers = Presets.towers();
        for (int i = 0; spawnMenu && i < towers.size(); i++) {
            Presets.TowerPreset p = towers.get(i);
            addDrawableChild(Ui.button(p.name(), rx, y - 37 - 16 * (towers.size() - 1 - i), rw, 16, () -> {
                spawnPreset = p.id();
                spawnMenu = false;
                clearAndInit();
            }));
        }
    }

    private static String tabName(Tab tab) {
        return switch (tab) {
            case PATTERN -> "Pattern";
            case COLORI -> t("Colors", "Colori");
            case OPZIONI -> t("Options", "Opzioni");
            case CONTORNO -> t("Contour", "Contorno");
        };
    }

    private void initSegment() {
        int third = (rw - 8) / 3;
        boolean spawn = seg == TowerClient.tower().top();
        if (!spawn && tab == Tab.CONTORNO) tab = Tab.PATTERN;
        int tabs = spawn ? 4 : 3, pad = rw - 2 * (tabs - 1), x0 = rx;
        for (Tab x : Tab.values()) if (x != Tab.CONTORNO || spawn) pad -= textRenderer.getWidth(tabName(x));
        for (Tab x : Tab.values()) {
            if (x == Tab.CONTORNO && !spawn) continue;
            int tw = textRenderer.getWidth(tabName(x)) + pad / tabs;
            addDrawableChild(Ui.button(tabName(x), x0, ly, tw, 16, () -> { tab = x; clearAndInit(); })).active = tab != x;
            x0 += tw + 2;
        }
        switch (tab) {
            case PATTERN -> initPatterns(third);
            case COLORI -> {
                boolean same = samePattern();
                String of = filter.equals("floor") ? t("floors", "piani") : filter.isEmpty() && same ? t("walls and floors", "muri e piani") : t("walls", "muri");
                addDrawableChild(Ui.button(t("Colors of: ", "Colori di: ") + of, rx, cy, rw, 16, () -> {
                    filter = filter.equals("floor") ? (same ? "" : "wall") : filter.equals("wall") || !same ? "floor" : "wall";
                    clearAndInit();
                }));
                for (int i = 0; i < pattern().layers(); i++) {
                    int layer = i;
                    addDrawableChild(Ui.field(i == 0 ? t("empty = existing blocks", "vuoto = blocchi esistenti") : t("blocks", "blocchi"), pattern().layer(i), BlockMix.MAX_LENGTH, rx + 32, layerY(i), rw - 32, s -> {
                        colorTargets().forEach(p -> p.setLayer(layer, s));
                        edited();
                    }));
                }
            }
            case CONTORNO -> initContour();
            case OPZIONI -> initOptions();
        }
    }

    /** Il pattern mostrato: quello dei piani solo se si lavora sui piani. */
    private PatternDef pattern() { return filter.equals("floor") ? seg.floorPattern : seg.pattern; }

    private boolean samePattern() { return seg.pattern.id.equals(seg.floorPattern.id) && seg.pattern.layers() == seg.floorPattern.layers(); }

    private List<PatternDef> colorTargets() { return filter.isEmpty() && samePattern() ? List.of(seg.pattern, seg.floorPattern) : List.of(pattern()); }

    /** Con "tutti" il pattern vale per muri e piani, altrimenti solo per la parte scelta. */
    private void setPattern(PatternDef p) {
        if (!filter.equals("floor")) seg.pattern = p.copy();
        if (!filter.equals("wall")) seg.floorPattern = p.copy();
        if (!seg.surface.equals("all") && !seg.surface.equals(filter)) seg.surface = "all";
        edited();
    }

    private void initPatterns(int bw) {
        int y = cy + ch - 16;
        String label = filter.isEmpty() ? t("all", "tutti") : filter.equals("wall") ? t("walls", "muri") : t("floors", "piani");
        addDrawableChild(Ui.button(t("View: ", "Vedi: ") + label, rx, y, bw, 16, () -> {
            filter = filter.isEmpty() ? "wall" : filter.equals("wall") ? "floor" : "";
            scroll = 0;
            clearAndInit();
        }));
        boolean custom = PatternLibrary.isCustom(pattern().id);
        addDrawableChild(Ui.button(custom ? t("Edit", "Modifica") : t("Duplicate", "Duplica"), rx + bw + 4, y, bw, 16, () -> edit(pattern())));
        addDrawableChild(Ui.button(t("Delete", "Elimina"), rx + 2 * (bw + 4), y, bw, 16, () -> ask(t("Delete the preset \"", "Eliminare il preset \"") + pattern().name + "\"?",
                t("Segments that use it do not change.", "I segmenti che lo usano non cambiano."), () -> {
                    PatternLibrary.delete(pattern().id);
                    status(t("Preset deleted", "Preset eliminato"), true);
                }))).active = custom;
    }

    private void initOptions() {
        int half = (rw - 4) / 2, x2 = rx + half + 4;
        addDrawableChild(Ui.field(t("name", "nome"), seg.name, 40, rx, cy, rw, s -> { seg.name = s; edited(); }));
        numberField("Y min", seg.y0, rx + 34, cy + 19, half - 34, v -> seg.y0 = v);
        numberField("Y max", seg.y1, x2 + 34, cy + 19, half - 34, v -> seg.y1 = v);
        addDrawableChild(new Ui.Slider(rx, cy + 38, half, 1, 128, 1, seg.radius, v -> t("Radius ", "Raggio ") + (int) v, v -> { seg.radius = (int) v; edited(); }));
        addDrawableChild(new Ui.Slider(x2, cy + 38, half, 0.25, 4, 0.05, seg.scale, v -> String.format(Locale.ROOT, t("Scale %.2f", "Scala %.2f"), v), v -> { seg.scale = v; edited(); }));
        addDrawableChild(new Ui.Slider(rx, cy + 57, half, 0, 360, 5, seg.rotation, v -> t("Rotation ", "Rotazione ") + (int) v + "°", v -> { seg.rotation = v; edited(); }));
        addDrawableChild(new Ui.Slider(x2, cy + 57, half, 0, 4, 0.1, seg.soft, v -> String.format(Locale.ROOT, t("Edge blur %.1f", "Sfuma bordi %.1f"), v), v -> { seg.soft = v; edited(); }));
        String surface = switch (seg.surface) { case "wall" -> t("walls only", "solo muri"); case "floor" -> t("floors only", "solo piani"); default -> t("everywhere", "ovunque"); };
        addDrawableChild(Ui.button(t("Where: ", "Dove: ") + surface, rx, cy + 76, half, 16, () -> {
            seg.surface = seg.surface.equals("all") ? "wall" : seg.surface.equals("wall") ? "floor" : "all";
            edited();
            clearAndInit();
        }));
        addDrawableChild(Ui.button(t("Shuffle (", "Rimescola (") + seg.seed + ")", x2, cy + 76, half, 16, () -> { seg.seed++; edited(); clearAndInit(); }));
        addDrawableChild(Ui.field(t("mask: empty = full cubes", "maschera: vuoto = cubi pieni"), seg.mask, BlockMix.MAX_LENGTH, rx, cy + 95, rw, s -> { seg.mask = s; edited(); }));
        addDrawableChild(Ui.button(t("Build shell", "Costruisci guscio"), rx, cy + 114, half, 16, () -> {
            if (!flush()) return;
            JsonObject o = TowerClient.op("apply", seg.id);
            o.addProperty("shell", true);
            send(o);
        }));
        List<Tower.Trim> rings = TowerClient.tower().trims(seg, false);
        if (rings.isEmpty()) return;
        ringBlocks = rings.get(0).blocks;
        addDrawableChild(Ui.field(t("ring block", "blocco degli anelli"), ringBlocks, 1000, rx + 34, cy + 133, half - 34, s -> ringBlocks = s));
        addDrawableChild(Ui.button(t("Apply rings (", "Applica anelli (") + rings.size() + ")", x2, cy + 133, half, 16, () -> {
            JsonObject o = TowerClient.op("setTrims");
            o.addProperty("segment", seg.id);
            o.addProperty("blocks", ringBlocks);
            if (flush()) send(o);
        }));
    }

    private void initContour() {
        List<Tower.Trim> list = TowerClient.tower().trims(seg, true);
        Tower.Trim now = contour();
        String id = now == null ? "" : now.id;
        if (!id.equals(contourId) || contourBlocks.isEmpty()) {
            contourId = id;
            contourBlocks = now == null ? TRIMS[0] : now.blocks;
            contourY = now == null ? seg.y0 + 1 : now.y;
            contourRadius = now == null ? Math.max(1, seg.radius - 8) : now.radius;
        }
        int half = (rw - 4) / 2, x2 = rx + half + 4;
        String label = now == null ? t("No contour: detect or create", "Nessun contorno: riconosci o crea") : t("Contour ", "Contorno ") + (list.indexOf(now) + 1) + "/" + list.size() + ": Y " + now.y + t(", radius ", ", raggio ") + now.radius;
        addDrawableChild(Ui.button(label, rx, cy, rw, 16, () -> {
            contourId = list.get((list.indexOf(now) + 1) % list.size()).id;
            contourBlocks = "";
            clearAndInit();
        })).active = list.size() > 1;
        addDrawableChild(Ui.field(t("contour block", "blocco del contorno"), contourBlocks, 1000, rx + 22, cy + 20, rw - 22, s -> contourBlocks = s));
        addDrawableChild(Ui.button(t("Apply contour", "Applica contorno"), rx, cy + 62, half, 16, () -> {
            JsonObject o = TowerClient.op("setTrims", now.id);
            o.addProperty("blocks", contourBlocks);
            send(o);
        })).active = now != null;
        addDrawableChild(Ui.button(t("Detect", "Riconosci"), x2, cy + 62, half, 16, () -> send(TowerClient.op("detectContour"))));
        numberField("Y", contourY, rx + 34, cy + 86, half - 34, v -> contourY = v, false);
        numberField(t("radius", "raggio"), contourRadius, x2 + 40, cy + 86, half - 40, v -> contourRadius = v, false);
        addDrawableChild(Ui.button(t("Create new", "Crea nuovo"), rx, cy + 105, half, 16, () -> {
            JsonObject o = TowerClient.op("addContour");
            o.addProperty("y", contourY);
            o.addProperty("radius", contourRadius);
            o.addProperty("blocks", contourBlocks);
            if (flush()) send(o);
        }));
        addDrawableChild(Ui.button(t("Delete contour", "Elimina contorno"), x2, cy + 105, half, 16, () -> send(TowerClient.op("removeTrim", now.id)))).active = now != null;
    }

    /** Il contorno scelto nella scheda, o il primo. */
    @Nullable
    private Tower.Trim contour() {
        List<Tower.Trim> list = TowerClient.tower().trims(seg, true);
        for (Tower.Trim t : list) if (t.id.equals(contourId)) return t;
        return list.isEmpty() ? null : list.get(0);
    }

    private void initModule() {
        int half = (rw - 4) / 2, x2 = rx + half + 4;
        addDrawableChild(Ui.field(t("name", "nome"), mod.name, 40, rx, ly, half, s -> { mod.name = s; edited(); }));
        addDrawableChild(Ui.field(t("blocks", "blocchi"), mod.blocks, BlockMix.MAX_LENGTH, x2, ly, half, s -> { mod.blocks = s; edited(); }));
        int y = shapesY() + 2 * 30;
        addDrawableChild(Ui.field(t("shape, e.g. r>0.5", "forma, es. r>0.5"), mod.shape, 1000, rx, y, rw, s -> { mod.shape = s; edited(); }));
        addDrawableChild(new Ui.Slider(rx, y + 18, half, 1, 80, 1, mod.radius, v -> t("Radius ", "Raggio ") + (int) v, v -> { mod.radius = (int) v; edited(); }));
        addDrawableChild(new Ui.Slider(x2, y + 18, half, 1, 16, 1, mod.height, v -> t("Height ", "Altezza ") + (int) v, v -> { mod.height = (int) v; edited(); }));
        addDrawableChild(Ui.button(t("Attach existing", "Aggancia esistenti"), rx, y + 37, half, 16, () -> { if (flush()) send(TowerClient.op("captureModule", mod.id)); }));
        addDrawableChild(Ui.button(t("Delete module", "Elimina modulo"), x2, y + 37, half, 16, () -> ask(t("Delete the module \"", "Eliminare il modulo \"") + mod.name + "\"?",
                mod.placed ? t("Also removes its blocks from the world. Can be undone.", "Toglie anche i suoi blocchi dal mondo. Si può annullare.") : "", () -> {
                    dirty = false;
                    JsonObject o = TowerClient.op("removeModule", mod.id);
                    o.addProperty("clear", true);
                    send(o);
                    choose("");
                })));
    }

    private int shapesY() { return ly + 38; }

    private void numberField(String label, int value, int x, int y, int w, IntConsumer set) { numberField(label, value, x, y, w, set, true); }

    private void numberField(String label, int value, int x, int y, int w, IntConsumer set, boolean edits) {
        TextFieldWidget f = Ui.field(label, String.valueOf(value), 5, x, y, w, s -> {
            try {
                set.accept(Integer.parseInt(s));
                if (edits) edited();
            } catch (NumberFormatException ignored) {
                // numero incompleto: resta l'ultimo valido
            }
        });
        f.setTextPredicate(s -> s.matches("-?\\d*"));
        addDrawableChild(f);
    }

    // ---- stato ----

    private void relink() {
        Tower t = TowerClient.tower();
        Tower.Segment oldSeg = seg;
        Tower.Module oldMod = mod;
        seg = null;
        mod = null;
        for (int i = 0; t != null && i < t.segments.size(); i++) {
            if (!t.segments.get(i).id.equals(selectedId)) continue;
            // Le modifiche locali non ancora inviate vincono sulla copia del server.
            if (dirty && oldSeg != null && oldSeg.id.equals(selectedId)) t.segments.set(i, oldSeg);
            seg = t.segments.get(i);
        }
        for (int i = 0; t != null && i < t.modules.size(); i++) {
            if (!t.modules.get(i).id.equals(selectedId)) continue;
            if (dirty && oldMod != null && oldMod.id.equals(selectedId)) t.modules.set(i, oldMod);
            mod = t.modules.get(i);
        }
        if (seg == null && mod == null) dirty = false;
    }

    void towerChanged() {
        boolean hadSeg = seg != null, hadMod = mod != null;
        relink();
        boolean typing = getFocused() instanceof TextFieldWidget;
        if (hadSeg != (seg != null) || hadMod != (mod != null) || !dirty && !typing && !isDragging() && drag == Drag.NONE) clearAndInit();
    }

    private void edited() {
        dirty = true;
        lastEdit = System.currentTimeMillis();
        if (view != null) view.recolor();
        String error = problem();
        status(error == null ? "" : error, error == null);
    }

    @Nullable
    private String problem() {
        try {
            if (seg != null) {
                new CompiledPattern(seg.pattern);
                new CompiledPattern(seg.floorPattern);
                if (!seg.mask.isBlank()) BlockMix.parse(seg.mask);
                if (seg.y0 > seg.y1) return t("Y min is above Y max", "Y min supera Y max");
            } else if (mod != null) {
                new CompiledPattern(shape(mod.shape));
            }
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    /** Invia le modifiche in sospeso. @return false se non sono valide */
    private boolean flush() {
        if (!dirty || seg == null && mod == null) return true;
        String error = problem();
        if (error != null) { status(error, false); return false; }
        dirty = false;
        JsonObject o = TowerClient.op(seg != null ? "setSegment" : "setModule");
        JsonObject data = Presets.GSON.toJsonTree(seg != null ? seg : mod).getAsJsonObject();
        data.remove("applied"); // lo tiene il server
        o.add(seg != null ? "segment" : "module", data);
        send(o);
        return true;
    }

    private void send(JsonObject o) {
        String op = o.get("op").getAsString();
        if (List.of("apply", "undo", "placeModule", "moveModule", "resetModules", "spawnTower", "setTrims", "addContour", "removeTrim").contains(op)) status(t("Working...", "In corso..."), true);
        TowerClient.request(o).thenAccept(r -> {
            boolean ok = r.get("ok").getAsBoolean();
            if (!ok || !List.of("get", "setSegment", "setModule").contains(op)) status(r.get("message").getAsString(), ok);
        });
    }

    private void status(String s, boolean ok) { status = s; statusOk = ok; }

    private void choose(String id) {
        if (!flush()) { // modifiche non valide: si torna alla copia del server
            dirty = false;
            send(TowerClient.op("get"));
        }
        selectedId = id;
        relink();
        if (view != null) view.recolor();
        clearAndInit();
    }

    private void create(String op, String key) {
        JsonObject o = TowerClient.op(op);
        o.add(key, new JsonObject());
        TowerClient.request(o).thenAccept(r -> {
            if (r.get("ok").getAsBoolean()) choose(r.get("id").getAsString());
            else status(r.get("message").getAsString(), false);
        });
    }

    private void detect() {
        Runnable go = () -> {
            JsonObject o = TowerClient.op("detect");
            o.addProperty("replace", true);
            send(o);
        };
        if (TowerClient.tower() == null) go.run();
        else ask(t("Detect the tower again?", "Rilevare di nuovo la torre?"), t("Current segments and modules are replaced. Blocks stay.", "Segmenti e moduli attuali vengono sostituiti. I blocchi restano."), go);
    }

    private void ask(String title, String message, Runnable yes) {
        client.setScreen(new ConfirmScreen(ok -> {
            client.setScreen(this);
            if (ok) yes.run();
            clearAndInit();
        }, Text.literal(title), Text.literal(message)));
    }

    private void spawnTower() {
        Presets.TowerPreset p = Presets.tower(spawnPreset);
        ask(t("Place \"", "Piazzare \"") + p.name() + t("\" here?", "\" qui?"), t("The center is your position. Blocks in the area are replaced. Can be undone.", "Il centro è la tua posizione. I blocchi nell'area vengono sostituiti. Si può annullare."), () -> {
            JsonObject o = TowerClient.op("spawnTower");
            o.addProperty("preset", p.id());
            send(o);
        });
    }

    private void removeSegment() {
        if (seg == null) {
            status(t("First choose the segment to remove", "Scegli prima il segmento da togliere"), false);
            return;
        }
        String id = seg.id;
        ask(t("Remove the segment \"", "Togliere il segmento \"") + seg.name + "\"?", t("Blocks in the world stay.", "I blocchi nel mondo restano."), () -> {
            dirty = false;
            send(TowerClient.op("removeSegment", id));
            choose("");
        });
    }

    private void resetModules() {
        ask(t("Reset modules to default?", "Riportare i moduli al default?"), t("The original ones return at their original height. Added modules are removed. Can be undone.", "Tornano quelli di partenza, alla loro altezza originale. I moduli aggiunti vengono tolti. Si può annullare."), () -> {
            dirty = false;
            send(TowerClient.op("resetModules"));
        });
    }

    private void applySelected() {
        if (!flush()) return;
        if (seg != null) {
            JsonObject o = TowerClient.op("apply", seg.id);
            if (!filter.isEmpty()) o.addProperty("surface", filter);
            send(o);
        } else if (mod.whole) {
            String id = mod.id;
            ask(t("Rebuild \"", "Ricostruire \"") + mod.name + "\"?", t("Its current blocks are replaced using the blocks, shape and radius chosen here.", "I suoi blocchi attuali vengono sostituiti da blocchi, forma e raggio scelti qui."), () -> send(TowerClient.op("placeModule", id)));
        } else {
            send(TowerClient.op("placeModule", mod.id));
        }
    }

    private void edit(PatternDef p) {
        client.setScreen(new PatternEditorScreen(this, p, saved -> {
            if (seg != null) {
                setPattern(saved);
            }
            clearAndInit();
        }));
    }

    @Override
    public void tick() {
        if (dirty && drag == Drag.NONE && System.currentTimeMillis() - lastEdit > 500 && problem() == null) flush();
        if (view != null && client.world != null && client.world.getTime() % 40 == 0) view.rescan();
    }

    @Override
    public void removed() {
        flush();
        if (view != null) { view.close(); view = null; }
    }

    @Override public boolean shouldPause() { return false; }

    // ---- geometria della torre ----

    private double scaleY(Tower t) { return (th - 12.0) / (t.yMax - t.yMin + 1) * zoom; }

    private double scaleX(Tower t) { return Math.min((lw - 2.0 * SIDE) / view.width, scaleY(t) / zoom * 2.5); }

    private int towerX() { return lx + SIDE; }

    /** Quota sul bordo alto del disegno: con lo zoom si vede solo una parte della torre. */
    private double top(Tower t) {
        double visible = (t.yMax - t.yMin + 1) / zoom;
        return viewTop = Math.max(t.yMin + visible, Math.min(t.yMax + 1, viewTop));
    }

    private int screenY(Tower t, double y) { return (int) Math.round(ly + 6 + (top(t) - y) * scaleY(t)); }

    private double exactY(Tower t, double my) { return top(t) - (my - ly - 6) / scaleY(t); }

    private int worldY(Tower t, double my) { return (int) Math.floor(exactY(t, my)); }

    private void zoom(Tower t, double my, double steps) {
        double at = exactY(t, my);
        zoom = Math.max(1, Math.min(MAX_ZOOM, zoom * Math.pow(1.25, steps)));
        viewTop = at + (my - ly - 6) / scaleY(t);
    }

    /** {sinistra, alto, destra, basso} sullo schermo per una fascia della torre. */
    private int[] box(Tower t, int y0, int y1, int radius) {
        double s = scaleX(t);
        int top = screenY(t, y1 + 1);
        return new int[]{(int) Math.round(towerX() + (t.cx - radius - view.x0) * s), top,
                (int) Math.round(towerX() + (t.cx + radius + 1 - view.x0) * s), Math.max(screenY(t, y0), top + 2)};
    }

    private int labelX(Tower t) { return towerX() + (int) (view.width * scaleX(t)) + 6; }

    /** Punta della freccia di un modulo, a sinistra della torre. */
    private int arrowX() { return towerX() - 4; }

    private int middle(Tower t, Tower.Module m) {
        int[] b = box(t, moduleY(m), moduleY(m) + m.height - 1, m.radius);
        return (b[1] + b[3]) / 2;
    }

    /** Dove afferrare un segmento sullo schermo: {x, y}. */
    public int[] segmentHandle(String id) {
        Tower t = TowerClient.tower();
        Tower.Segment s = t.segment(id);
        int[] b = box(t, s.y0, s.y1, s.radius);
        return new int[]{(b[0] + b[2]) / 2, (b[1] + b[3]) / 2};
    }

    /** Dove afferrare un modulo sullo schermo: {x, y}. */
    public int[] handle(String moduleId) {
        Tower t = TowerClient.tower();
        return new int[]{arrowX() - 2, middle(t, t.module(moduleId))};
    }

    /** Righe delle etichette dall'alto verso il basso, senza sovrapposizioni e dentro il riquadro. */
    private <T> List<Row<T>> rows(List<T> items, java.util.function.ToIntFunction<T> middle) {
        List<T> shown = new ArrayList<>(items);
        shown.removeIf(i -> middle.applyAsInt(i) < ly || middle.applyAsInt(i) > ly + th);
        shown.sort(Comparator.comparingInt(middle));
        int[] y = new int[shown.size()];
        for (int i = 0; i < y.length; i++) y[i] = Math.max(i == 0 ? ly + 3 : y[i - 1] + 9, middle.applyAsInt(shown.get(i)) - 4);
        List<Row<T>> out = new ArrayList<>();
        for (int i = 0; i < y.length; i++) out.add(new Row<>(shown.get(i), Math.min(y[i], ly + th - 10 - 9 * (y.length - 1 - i))));
        return out;
    }

    private List<Row<Tower.Segment>> segmentRows(Tower t) {
        return rows(t.segments, s -> {
            int[] b = box(t, s.y0, s.y1, s.radius);
            // Con lo zoom l'etichetta segue la parte visibile del segmento.
            int a = Math.max(b[1], ly + 2), z = Math.min(b[3], ly + th - 2);
            return a > z ? -1 : (a + z) / 2;
        });
    }

    private List<Row<Tower.Module>> moduleRows(Tower t) { return rows(t.modules, m -> middle(t, m)); }

    private static String delta(int now, int from) { return "Y" + now + (now == from ? "" : String.format(" (%+d)", now - from)); }

    private int moduleY(Tower.Module m) { return drag == Drag.MODULE && m == mod ? dragY : m.y; }

    // ---- disegno ----

    @Override
    protected void drawPanel(DrawContext c) {
        Ui.panel(c, px, py, pw, ph);
        Ui.inset(c, lx, ly, lw, th, 0xFF14171F);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        tooltip = null;
        super.render(c, mx, my, delta);
        c.drawText(textRenderer, title, lx + 1, py + 6, Ui.TEXT, false);
        String head = seg != null ? seg.name + "  Y " + seg.y0 + ".." + seg.y1
                : mod != null ? mod.name + "  Y " + moduleY(mod) + (mod.placed ? "" : t(" (not placed)", " (non posizionato)")) : "";
        c.drawText(textRenderer, Ui.trim(head, rw), rx, py + 6, 0xFFA01878, false);
        c.drawText(textRenderer, Ui.trim(status, pw - 16), lx + 1, py + ph - 34, statusOk ? Ui.TEXT : Ui.ERROR, false);
        if (Ui.inside(mx, my, lx, py + ph - 35, pw - 14, 10) && textRenderer.getWidth(status) > pw - 16) tooltip = Text.literal(status);
        Tower t = TowerClient.tower();
        if (t != null) drawTower(c, t, mx, my);
        if (seg != null) {
            switch (tab) {
                case PATTERN -> drawGrid(c, mx, my);
                case COLORI -> drawColors(c, mx, my);
                case CONTORNO -> drawContour(c, mx, my);
                case OPZIONI -> {
                    if (!TowerClient.tower().trims(seg, false).isEmpty()) c.drawText(textRenderer, t("Rings", "Anelli"), rx + 1, cy + 137, Ui.TEXT, false);
                    c.drawText(textRenderer, "Y min", rx + 1, cy + 23, Ui.TEXT, false);
                    c.drawText(textRenderer, "Y max", rx + (rw - 4) / 2 + 5, cy + 23, Ui.TEXT, false);
                }
            }
        } else if (mod != null) {
            drawModule(c, mx, my);
        } else {
            String hint = t == null
                    ? t("Stand inside the tower, near the center, and press \"Detect tower here\". It finds sizes, segments, modules and rings.\n\nOr spawn a ready-made tower: the arrow opens the list.", "Mettiti dentro la torre, vicino al centro, e premi \"Rileva torre qui\". Trova misure, segmenti, moduli e anelli.\n\nOppure spawna una torre pronta: la freccia apre l'elenco.")
                    : t("Segments are on the right: click one to choose its pattern, drag it to move it, drag the edges of the selected one to stretch it.\n\nModules are on the left: drag the name or arrow to change height.\n\nWheel: zoom. Right-button drag: scroll.", "A destra i segmenti: clicca per scegliere il pattern, trascinalo per spostarlo, trascina i bordi di quello scelto per allungarlo.\n\nA sinistra i moduli: trascina nome o freccia per cambiare altezza.\n\nRotella: zoom. Tasto destro trascinato: scorri.");
            if (!spawnMenu || t != null) c.drawTextWrapped(textRenderer, Text.literal(hint), rx, ly + 4, rw, Ui.TEXT);
        }
        if (tooltip != null) c.drawTooltip(textRenderer, tooltip, mx, my);
    }

    private void drawTower(DrawContext c, Tower t, int mx, int my) {
        if (view == null || !view.matches(t)) {
            if (view != null) view.close();
            view = new SectionView(t);
        }
        if (seenRevision != TowerClient.revision()) {
            seenRevision = TowerClient.revision();
            view.rescan();
            view.recolor();
        }
        c.enableScissor(lx + 1, ly + 1, lx + lw - 1, ly + th - 1);
        String surface = seg == null ? "" : filter.isEmpty() ? seg.surface : filter;
        view.draw(c, t, seg, surface, towerX(), screenY(t, t.yMax + 1), (int) (view.width * scaleX(t)), (int) Math.round((th - 12) * zoom));
        int hoverModule = moduleAt(t, mx, my), labelX = labelX(t);
        Tower.Segment hover = hoverModule >= 0 || drag != Drag.NONE ? null : segmentAt(t, mx, my);
        for (Tower.Segment s : t.segments) {
            int[] b = box(t, s.y0, s.y1, s.radius);
            c.drawBorder(b[0] - 3, b[1], b[2] - b[0] + 6, b[3] - b[1], s == hover ? 0xFFFFFFFF : Ui.CYAN);
            if (s == hover) c.fill(b[0] - 2, b[1] + 1, b[2] + 2, b[3] - 1, 0x30FFFFFF);
        }
        for (Row<Tower.Segment> r : segmentRows(t)) {
            int color = r.item == seg ? Ui.PINK : r.item == hover ? 0xFFFFFFFF : Ui.CYAN;
            c.drawText(textRenderer, Ui.trim(r.item.name, lx + lw - 3 - labelX), labelX, r.y, color, false);
        }
        if (seg != null) { // sopra ai vicini
            int[] b = box(t, seg.y0, seg.y1, seg.radius);
            c.drawBorder(b[0] - 4, b[1] - 1, b[2] - b[0] + 8, b[3] - b[1] + 2, Ui.PINK);
        }
        for (Row<Tower.Module> r : moduleRows(t)) {
            Tower.Module m = r.item;
            int y = moduleY(m), color = moduleColor(m), ax = arrowX(), ay = middle(t, m);
            int[] b = box(t, y, y + m.height - 1, m.radius);
            boolean hovered = hoverModule >= 0 && t.modules.get(hoverModule) == m;
            int text = m == mod ? Ui.PINK : hovered ? 0xFFFFFFFF : m.placed ? 0xFFFFC85A : 0xFF8C8C8C;
            if (!m.placed || m == mod && drag == Drag.MODULE) c.fill(b[0], b[1], b[2], b[3], color & 0xFFFFFF | 0xB0000000);
            if (m == mod || hovered) c.drawBorder(b[0] - 1, b[1] - 1, b[2] - b[0] + 2, b[3] - b[1] + 2, text);
            for (int k = 0; k <= 5; k++) c.fill(ax - k - 1, ay - k - 1, ax - k + 1, ay + k + 2, m == mod || hovered ? text : 0xFF000000);
            for (int k = 0; k <= 4; k++) c.fill(ax - k - 1, ay - k, ax - k, ay + k + 1, color);
            int end = ax - 9;
            String name = Ui.trim(m.name, end - lx - 3);
            c.drawText(textRenderer, name, end - textRenderer.getWidth(name), r.y, text, false);
            if (hovered && drag == Drag.NONE) tooltip = Text.literal(m.name + ", Y" + m.y + t(": drag to move", ": trascina per spostare"));
        }
        c.disableScissor();
        if (zoom > 1) c.drawText(textRenderer, String.format(Locale.ROOT, "x%.1f", zoom), lx + lw - 26, ly + th - 11, 0xFFFFFFFF, true);
        if (drag == Drag.MODULE && mod != null) tooltip = Text.literal(delta(dragY, dragFrom));
        if (drag == Drag.SEGMENT && seg != null && seg.y0 != dragFrom) tooltip = Text.literal("Y" + seg.y0 + ".." + seg.y1 + String.format(" (%+d)", seg.y0 - dragFrom));
        if ((drag == Drag.TOP || drag == Drag.BOTTOM) && seg != null) tooltip = Text.literal(delta(drag == Drag.TOP ? seg.y1 : seg.y0, dragFrom));
    }

    private static int moduleColor(Tower.Module m) {
        try {
            return BlockColors.argb(BlockMix.parse(m.blocks).pick(0));
        } catch (IllegalArgumentException e) {
            return 0xFFFF00FF;
        }
    }

    private List<PatternDef> visiblePatterns() {
        List<PatternDef> out = new ArrayList<>(PatternLibrary.all());
        if (!filter.isEmpty()) out.removeIf(p -> !filter.equals(p.kind) && !p.isRandom());
        return out;
    }

    private int columns() { return Math.max(1, (rw - 14 - GAP) / (TILE + GAP)); }

    private int gridH() { return ch - 19; }

    private int maxScroll() {
        int rows = (visiblePatterns().size() + columns()) / columns(); // conta anche la casella "aggiungi"
        return Math.max(0, rows * (TILE + GAP) + GAP - gridH() + 2);
    }

    private void drawGrid(DrawContext c, int mx, int my) {
        int h = gridH(), max = maxScroll();
        scroll = Math.max(0, Math.min(scroll, max));
        // Come nello schizzo: barra di scorrimento con frecce a sinistra della griglia.
        Ui.inset(c, rx, cy, 12, h, 0xFF8B8B8B);
        for (int k = 0; k < 4; k++) {
            c.fill(rx + 5 - k, cy + 3 + k, rx + 7 + k, cy + 4 + k, 0xFFFFFFFF);
            c.fill(rx + 5 - k, cy + h - 4 - k, rx + 7 + k, cy + h - 3 - k, 0xFFFFFFFF);
        }
        int track = h - 20, knob = max == 0 ? track : Math.max(12, track * h / (h + max));
        int ky = cy + 10 + (max == 0 ? 0 : (track - knob) * scroll / max);
        c.fill(rx + 1, ky, rx + 11, ky + knob, 0xFFFFFFFF);
        c.fill(rx + 2, ky + 1, rx + 11, ky + knob, 0xFF555555);
        c.fill(rx + 2, ky + 1, rx + 10, ky + knob - 1, 0xFFC6C6C6);
        int gx = rx + 14;
        Ui.inset(c, gx, cy, rw - 14, h, 0xFF8B8B8B);
        c.enableScissor(gx + 1, cy + 1, rx + rw - 1, cy + h - 1);
        List<PatternDef> list = visiblePatterns();
        int hover = tileAt(mx, my);
        for (int i = 0; i <= list.size(); i++) {
            int x = gx + GAP + i % columns() * (TILE + GAP), y = cy + GAP + i / columns() * (TILE + GAP) - scroll;
            if (y + TILE < cy || y > cy + h) continue;
            boolean chosen = i > 0 && !used(list.get(i - 1)).isEmpty();
            if (chosen) c.fill(x - 2, y - 2, x + TILE + 2, y + TILE + 2, Ui.PINK);
            else c.fill(x - 1, y - 1, x + TILE + 1, y + TILE + 1, i == hover ? 0xFFFFFFFF : 0xFF373737);
            if (i == 0) {
                c.fill(x, y, x + TILE, y + TILE, 0xFF6E6E6E);
                c.fill(x + 18, y + 8, x + 22, y + 32, 0xFF80FF60);
                c.fill(x + 8, y + 18, x + 32, y + 22, 0xFF80FF60);
            } else {
                PatternPreview.draw(c, list.get(i - 1), x, y, TILE);
            }
        }
        c.disableScissor();
        if (hover == 0) tooltip = Text.literal(t("New preset from a formula", "Nuovo preset con formula"));
        else if (hover > 0) tooltip = Text.literal(list.get(hover - 1).name + used(list.get(hover - 1)));
    }

    /** Dove il segmento usa gia' questo pattern, tra parentesi. Vuoto = da nessuna parte. */
    private String used(PatternDef p) {
        boolean wall = !filter.equals("floor") && seg.pattern.id.equals(p.id), floor = !filter.equals("wall") && seg.floorPattern.id.equals(p.id);
        return wall && floor ? t(" (walls and floors)", " (muri e piani)") : wall ? t(" (walls)", " (muri)") : floor ? t(" (floors)", " (piani)") : "";
    }

    /** Indice della casella: 0 = aggiungi, da 1 i pattern, -1 = nessuna. */
    private int tileAt(double mx, double my) {
        int gx = rx + 14;
        if (!Ui.inside(mx, my, gx + 1, cy + 1, rw - 16, gridH() - 2)) return -1;
        int x = (int) mx - gx - GAP, y = (int) my - cy - GAP + scroll;
        if (x < 0 || y < 0 || x % (TILE + GAP) >= TILE || y % (TILE + GAP) >= TILE || x / (TILE + GAP) >= columns()) return -1;
        int i = y / (TILE + GAP) * columns() + x / (TILE + GAP);
        return i <= visiblePatterns().size() ? i : -1;
    }

    private void drawColors(DrawContext c, int mx, int my) {
        for (int i = 0; i < pattern().layers(); i++) {
            int y = layerY(i);
            c.drawText(textRenderer, i == 0 ? "B" : String.valueOf(i), rx + 2, y + 4, Ui.TEXT, false);
            Ui.inset(c, rx + 12, y, 18, 17, 0xFF8B8B8B);
            icon(c, pattern().layer(i), rx + 13, y);
        }
        if (pattern().isRandom()) drawBlocks(c, mx, my);
        List<Presets.Palette> palettes = Presets.palettes();
        for (int i = 0; i < palettes.size(); i++) {
            int x = paletteX(i), y = paletteY(i);
            boolean hover = Ui.inside(mx, my, x, y, 32, 12);
            c.fill(x, y, x + 32, y + 12, hover ? 0xFFFFFFFF : 0xFF373737);
            List<String> blocks = palettes.get(i).blocks();
            for (int k = 0; k < 5; k++) {
                c.fill(x + 1 + k * 6, y + 1, x + 7 + k * 6, y + 11, BlockColors.argb(BlockMix.parse(blocks.get(k)).pick(0)));
            }
            if (hover) tooltip = Text.literal("Palette " + palettes.get(i).name());
        }
    }

    /** Pattern casuale: griglia dei suoi blocchi, la prima casella ne aggiunge. */
    private void drawBlocks(DrawContext c, int mx, int my) {
        List<String> parts = BlockMix.parts(pattern().base);
        int y0 = blocksY(), h = blocksH(), hover = blockAt(mx, my);
        blockScroll = Math.max(0, Math.min(blockScroll, (parts.size() / blockColumns() + 1) * 20 + 2 - h));
        Ui.inset(c, rx, y0, rw, h, 0xFF8B8B8B);
        c.enableScissor(rx + 1, y0 + 1, rx + rw - 1, y0 + h - 1);
        for (int i = 0; i <= parts.size(); i++) {
            int x = rx + 2 + i % blockColumns() * 20, y = y0 + 2 + i / blockColumns() * 20 - blockScroll;
            if (y + 18 < y0 || y > y0 + h) continue;
            c.fill(x, y, x + 18, y + 18, i == hover ? 0xFFFFFFFF : 0xFF6E6E6E);
            if (i == 0) {
                c.fill(x + 8, y + 3, x + 10, y + 15, 0xFF80FF60);
                c.fill(x + 3, y + 8, x + 15, y + 10, 0xFF80FF60);
            } else {
                icon(c, parts.get(i - 1), x + 1, y + 1);
            }
        }
        c.disableScissor();
        if (hover == 0) tooltip = Text.literal(t("Add blocks", "Aggiungi blocchi"));
        else if (hover > 0) tooltip = Text.literal(parts.get(hover - 1) + t(": click to remove", ": clic per togliere"));
    }

    private int blockColumns() { return Math.max(1, (rw - 2) / 20); }

    private int blocksY() { return layerY(0) + 19; }

    private int blocksH() { return paletteY(0) - 4 - blocksY(); }

    /** 0 = aggiungi, da 1 i blocchi, -1 = niente. */
    private int blockAt(double mx, double my) {
        if (!Ui.inside(mx, my, rx + 2, blocksY() + 1, blockColumns() * 20, blocksH() - 2)) return -1;
        int y = (int) my - blocksY() - 2 + blockScroll;
        int i = y < 0 ? -1 : y / 20 * blockColumns() + ((int) mx - rx - 2) / 20;
        return i <= BlockMix.parts(pattern().base).size() ? i : -1;
    }

    /** Centro di una casella dei blocchi, per il test. */
    public int[] blockTile(int i) { return new int[]{rx + 11 + i % blockColumns() * 20, blocksY() + 11 + i / blockColumns() * 20 - blockScroll}; }

    private void clickBlock(int i) {
        if (i == 0) {
            client.setScreen(new BlockPickerScreen(this, pattern().base, mix -> {
                if (seg != null && !mix.equals(pattern().base)) setBlocks(mix);
            }));
            return;
        }
        List<String> parts = BlockMix.parts(pattern().base);
        if (parts.size() == 1) {
            status(t("At least one block is needed", "Serve almeno un blocco"), false);
            return;
        }
        parts.remove(i - 1);
        setBlocks(String.join(",", parts));
    }

    private void setBlocks(String mix) {
        colorTargets().forEach(p -> p.setLayer(0, mix));
        edited();
        clearAndInit();
    }

    private int perRow() { return Math.max(1, rw / 35); }

    private int paletteX(int i) { return rx + i % perRow() * 35; }

    private int layerY(int i) { return cy + 19 + i * Math.min(17, (ch - 53) / pattern().layers()); }

    private int paletteY(int i) {
        if (pattern().isRandom()) return cy + ch - 15 * ((Presets.palettes().size() + perRow() - 1) / perRow()) + i / perRow() * 15;
        return layerY(pattern().layers()) + 4 + i / perRow() * 15;
    }

    private void drawContour(DrawContext c, int mx, int my) {
        Ui.inset(c, rx, cy + 19, 18, 18, 0xFF8B8B8B);
        icon(c, contourBlocks, rx + 1, cy + 20);
        for (int i = 0; i < trimCount(); i++) {
            int x = rx + i * 20, y = cy + 40;
            Ui.inset(c, x, y, 18, 18, contourBlocks.equals(TRIMS[i]) ? Ui.PINK : 0xFF8B8B8B);
            icon(c, TRIMS[i], x + 1, y + 1);
            if (Ui.inside(mx, my, x, y, 18, 18)) tooltip = Text.literal(TRIMS[i]);
        }
        c.drawText(textRenderer, "Y", rx + 1, cy + 90, Ui.TEXT, false);
        c.drawText(textRenderer, t("Radius", "Raggio"), rx + (rw - 4) / 2 + 5, cy + 90, Ui.TEXT, false);
        c.drawTextWrapped(textRenderer, Text.literal(t("Stairs turn by themselves, with the step toward the center.", "Le scale si girano da sole, con il gradino verso il centro.")), rx, cy + 126, rw, Ui.TEXT);
    }

    private int trimCount() { return Math.min(TRIMS.length, rw / 20); }

    private void icon(DrawContext c, String blocks, int x, int y) {
        if (blocks.isBlank()) return;
        try {
            BlockState s = BlockMix.parse(blocks).pick(0);
            c.drawItem(s.isOf(Blocks.LAVA) ? new ItemStack(Items.LAVA_BUCKET) : s.isOf(Blocks.WATER) ? new ItemStack(Items.WATER_BUCKET) : new ItemStack(s.getBlock()), x, y);
        } catch (IllegalArgumentException e) {
            c.drawText(textRenderer, "?", x + 5, y + 4, 0xFFFF4040, true);
        }
    }

    private void drawModule(DrawContext c, int mx, int my) {
        for (int i = 0; i < quickCount(); i++) {
            int x = rx + i * 20, y = ly + 18;
            Ui.inset(c, x, y, 18, 18, mod.blocks.equals(QUICK[i]) ? Ui.PINK : 0xFF8B8B8B);
            icon(c, QUICK[i], x + 1, y + 1);
            if (Ui.inside(mx, my, x, y, 18, 18)) tooltip = Text.literal(QUICK[i]);
        }
        List<Presets.Shape> shapes = Presets.shapes();
        for (int i = 0; i < shapes.size(); i++) {
            int x = rx + i % 6 * 30, y = shapesY() + i / 6 * 30;
            boolean chosen = shapes.get(i).formula().equals(mod.shape), hover = Ui.inside(mx, my, x, y, 28, 28);
            c.fill(x, y, x + 28, y + 28, chosen ? Ui.PINK : hover ? 0xFFFFFFFF : 0xFF373737);
            PatternPreview.draw(c, shape(shapes.get(i).formula()), x + 1, y + 1, 26);
            if (hover) tooltip = Text.literal(shapes.get(i).name());
        }
    }

    private int quickCount() { return Math.min(QUICK.length, rw / 20); }

    private PatternDef shape(String formula) {
        PatternDef p = new PatternDef();
        p.kind = "floor";
        p.coords = "normal";
        p.rules.add(new PatternDef.Rule(formula, mod.blocks));
        return p;
    }

    // ---- mouse ----

    private int moduleAt(Tower t, double mx, double my) {
        if (view == null || !Ui.inside(mx, my, lx, ly, SIDE, th)) return -1;
        // Le frecce prima dei nomi: quando i nomi sono spostati la freccia indica la quota vera.
        for (int i = t.modules.size() - 1; i >= 0; i--) {
            if (Ui.inside(mx, my, arrowX() - 7, middle(t, t.modules.get(i)) - 5, 10, 11)) return i;
        }
        for (Row<Tower.Module> r : moduleRows(t)) if (mx < arrowX() - 7 && my >= r.y && my < r.y + 9) return t.modules.indexOf(r.item);
        return -1;
    }

    /** Il segmento piu' sottile sotto il mouse, sulla torre o sulla riga della sua etichetta. */
    @Nullable
    private Tower.Segment segmentAt(Tower t, double mx, double my) {
        if (view == null || !Ui.inside(mx, my, lx, ly, lw, th)) return null;
        if (mx >= labelX(t)) {
            for (Row<Tower.Segment> r : segmentRows(t)) if (my >= r.y && my < r.y + 9) return r.item;
        }
        Tower.Segment best = null;
        for (Tower.Segment s : t.segments) {
            int[] b = box(t, s.y0, s.y1, s.radius);
            if (mx >= arrowX() && mx < labelX(t) && my >= b[1] && my < b[3] && (best == null || s.y1 - s.y0 < best.y1 - best.y0)) best = s;
        }
        return best;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Tower t = TowerClient.tower();
        if (button <= 1 && t != null && view != null && Ui.inside(mx, my, lx, ly, lw, th)) {
            if (button == 1) drag = Drag.PAN; else clickTower(t, mx, my);
            return true;
        }
        if (button == 0 && seg != null && tab == Tab.PATTERN && clickGrid(mx, my)) return true;
        if (button == 0 && seg != null && tab == Tab.COLORI) {
            int block = pattern().isRandom() ? blockAt(mx, my) : -1;
            if (block >= 0) {
                clickBlock(block);
                return true;
            }
            for (int i = 0; i < Presets.palettes().size(); i++) {
                if (!Ui.inside(mx, my, paletteX(i), paletteY(i), 32, 12)) continue;
                List<String> colors = Presets.palettes().get(i).blocks();
                colorTargets().forEach(p -> p.applyPalette(colors));
                edited();
                clearAndInit();
                return true;
            }
        }
        if (button == 0 && seg != null && tab == Tab.CONTORNO) {
            for (int i = 0; i < trimCount(); i++) {
                if (!Ui.inside(mx, my, rx + i * 20, cy + 40, 18, 18)) continue;
                contourBlocks = TRIMS[i];
                clearAndInit();
                return true;
            }
        }
        if (button == 0 && mod != null) {
            boolean hit = false;
            for (int i = 0; i < quickCount(); i++) {
                if (Ui.inside(mx, my, rx + i * 20, ly + 18, 18, 18)) { mod.blocks = QUICK[i]; hit = true; }
            }
            for (int i = 0; i < Presets.shapes().size(); i++) {
                if (Ui.inside(mx, my, rx + i % 6 * 30, shapesY() + i / 6 * 30, 28, 28)) { mod.shape = Presets.shapes().get(i).formula(); hit = true; }
            }
            if (hit) {
                edited();
                clearAndInit();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void clickTower(Tower t, double mx, double my) {
        int arrow = moduleAt(t, mx, my);
        if (arrow >= 0) {
            String id = t.modules.get(arrow).id;
            if (mod == null || !mod.id.equals(id)) choose(id);
            if (mod == null) return;
            dragY = dragFrom = mod.y;
            dragMouse = worldY(t, my);
            drag = Drag.MODULE;
            return;
        }
        if (seg != null) {
            int[] b = box(t, seg.y0, seg.y1, seg.radius);
            // Su un segmento basso il bordo si prende solo da fuori: dentro resta spazio per spostarlo tutto.
            int in = b[3] - b[1] < 10 ? 0 : 2;
            boolean top = my >= b[1] - 2 && my <= b[1] + in, bottom = my >= b[3] - in && my <= b[3] + 2;
            if (mx > b[0] - 5 && mx < b[2] + 5 && (top || bottom) && flush()) {
                drag = top ? Drag.TOP : Drag.BOTTOM;
                dragFrom = top ? seg.y1 : seg.y0;
                dragMouse = worldY(t, my);
                return;
            }
        }
        Tower.Segment s = segmentAt(t, mx, my);
        if (s == null) {
            choose("");
            return;
        }
        String id = s.id;
        wasSelected = s == seg;
        if (!wasSelected) choose(id);
        else if (!flush()) return;
        if (seg == null) return;
        drag = Drag.SEGMENT;
        dragFrom = seg.y0;
        dragMouse = worldY(t, my);
    }

    private boolean clickGrid(double mx, double my) {
        if (Ui.inside(mx, my, rx, cy, 12, gridH())) {
            if (my < cy + 10) scroll -= TILE + GAP;
            else if (my > cy + gridH() - 10) scroll += TILE + GAP;
            else {
                drag = Drag.SCROLL;
                scrollTo(my);
            }
            return true;
        }
        int i = tileAt(mx, my);
        if (i < 0) return false;
        if (i == 0) {
            edit(new PatternDef());
        } else {
            setPattern(visiblePatterns().get(i - 1));
            clearAndInit();
        }
        return true;
    }

    private void scrollTo(double my) { scroll = (int) Math.round((my - cy - 16) / Math.max(1, gridH() - 32) * maxScroll()); }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        Tower t = TowerClient.tower();
        if (drag == Drag.NONE || t == null) return super.mouseDragged(mx, my, button, dx, dy);
        // Conta lo spostamento dal punto afferrato, cosi' niente salta al primo movimento.
        int y = Math.max(t.yMin, Math.min(t.yMax, dragFrom + worldY(t, my) - dragMouse));
        if (drag == Drag.SCROLL) scrollTo(my);
        else if (drag == Drag.PAN) viewTop += dy / scaleY(t);
        else if (drag == Drag.MODULE && mod != null) dragY = Math.max(t.yMin, Math.min(y, t.yMax - mod.height + 1));
        else if (drag == Drag.SEGMENT && seg != null) {
            int height = seg.y1 - seg.y0;
            seg.y0 = Math.max(t.yMin, Math.min(y, t.yMax - height));
            seg.y1 = seg.y0 + height;
            if (view != null) view.recolor();
        } else if (seg != null) dragEdge(t, y, drag == Drag.TOP);
        return true;
    }

    /** Il segmento attaccato segue il bordo trascinato. */
    private void dragEdge(Tower t, int y, boolean top) {
        Tower.Segment near = null;
        for (Tower.Segment s : t.segments) if (s != seg && (top ? s.y0 == seg.y1 + 1 : s.y1 == seg.y0 - 1)) near = s;
        if (top) {
            seg.y1 = Math.max(seg.y0, near == null ? y : Math.min(y, near.y1 - 1));
            if (near != null) near.y0 = seg.y1 + 1;
        } else {
            seg.y0 = Math.min(seg.y1, near == null ? y : Math.max(y, near.y0 + 1));
            if (near != null) near.y1 = seg.y0 - 1;
        }
        if (view != null) view.recolor();
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        Drag was = drag;
        drag = Drag.NONE;
        Tower t = TowerClient.tower();
        if (was == Drag.NONE || t == null) return super.mouseReleased(mx, my, button);
        if (was == Drag.MODULE && mod != null && dragY != mod.y && flush()) {
            JsonObject o = TowerClient.op("moveModule", mod.id);
            o.addProperty("y", dragY);
            send(o);
        }
        if (was == Drag.SEGMENT && seg != null && seg.y0 == dragFrom) {
            if (wasSelected) choose("");
            return true;
        }
        if ((was == Drag.TOP || was == Drag.BOTTOM || was == Drag.SEGMENT) && seg != null) {
            Tower.Segment moved = seg;
            for (Tower.Segment s : List.copyOf(t.segments)) {
                if (s != moved && was == Drag.SEGMENT) continue;
                if (s != moved && s.y0 != moved.y1 + 1 && s.y1 != moved.y0 - 1) continue;
                JsonObject patch = new JsonObject();
                patch.addProperty("id", s.id);
                patch.addProperty("y0", s.y0);
                patch.addProperty("y1", s.y1);
                JsonObject o = TowerClient.op("setSegment");
                o.add("segment", patch);
                send(o);
            }
        }
        return true;
    }

    @Override
    public boolean scrolled(double mx, double my, double v) {
        Tower t = TowerClient.tower();
        if (t != null && view != null && Ui.inside(mx, my, lx, ly, lw, th)) {
            if (drag == Drag.NONE) zoom(t, my, v);
            return true;
        }
        if (seg != null && tab == Tab.COLORI && pattern().isRandom() && Ui.inside(mx, my, rx, blocksY(), rw, blocksH())) {
            blockScroll -= (int) (v * 20);
            return true;
        }
        if (seg != null && tab == Tab.PATTERN && Ui.inside(mx, my, rx, cy, rw, gridH())) {
            scroll -= (int) (v * (TILE + GAP) / 2);
            return true;
        }
        return false;
    }
}
