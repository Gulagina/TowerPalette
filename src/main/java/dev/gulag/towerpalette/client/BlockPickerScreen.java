package dev.gulag.towerpalette.client;

import dev.gulag.towerpalette.core.BlockMix;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import static dev.gulag.towerpalette.core.Lang.t;

/** Elenco di tutti i cubi del gioco, mod comprese: un clic aggiunge o toglie il blocco dalla miscela. */
public final class BlockPickerScreen extends PlatformScreen {
    private static final int CELL = 18;

    private final Screen parent;
    private final Consumer<String> done;
    private final List<Block> all = new ArrayList<>();
    private List<Block> shown = List.of();
    private final Set<Block> chosen = new HashSet<>();
    private String mix, search = "", error = "";
    private int scroll, px, py, pw, ph;

    BlockPickerScreen(Screen parent, String mix, Consumer<String> done) {
        super(Text.literal(t("Choose blocks", "Scegli i blocchi")));
        this.parent = parent;
        this.mix = mix;
        this.done = done;
        for (Block b : Registries.BLOCK) {
            if (b.asItem() == Items.AIR || b.getDefaultState().hasBlockEntity() || b == Blocks.BEDROCK || b == Blocks.BARRIER) continue;
            if (b.getDefaultState().isFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN)) all.add(b);
        }
        mark();
    }

    private void mark() {
        chosen.clear();
        for (String part : BlockMix.parts(mix)) {
            Block b = BlockMix.block(part);
            if (b != null) chosen.add(b);
        }
    }

    @Override
    protected void init() {
        pw = Math.min(width - 10, 400);
        ph = Math.min(height - 8, 270);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        TextFieldWidget f = addDrawableChild(Ui.field(t("search, e.g. wool", "cerca, es. lana o wool"), search, 60, px + 8, py + 18, pw - 16, s -> { search = s; filter(); }));
        setInitialFocus(f);
        addDrawableChild(Ui.button(t("Done", "Fatto"), px + pw - 88, py + ph - 24, 80, 17, this::close));
        filter();
    }

    private void filter() {
        String q = search.trim().toLowerCase(Locale.ROOT);
        shown = all.stream().filter(b -> b.getName().getString().toLowerCase(Locale.ROOT).contains(q)
                || Registries.BLOCK.getId(b).toString().contains(q.replace(' ', '_'))).toList();
        scroll = 0;
    }

    private int columns() { return (pw - 18) / CELL; }

    private int gridY() { return py + 37; }

    private int gridH() { return ph - 37 - 30; }

    private int maxScroll() { return Math.max(0, (shown.size() + columns() - 1) / columns() * CELL + 2 - gridH()); }

    private int cellAt(double mx, double my) {
        if (!Ui.inside(mx, my, px + 9, gridY() + 1, columns() * CELL, gridH() - 2)) return -1;
        int i = ((int) my - gridY() - 1 + scroll) / CELL * columns() + ((int) mx - px - 9) / CELL;
        return i < shown.size() ? i : -1;
    }

    /** Quello che si vede e si clicca: usato anche dal test. */
    public int[] cell(int i) { return new int[]{px + 9 + i % columns() * CELL + 9, gridY() + 1 + i / columns() * CELL - scroll + 9}; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = button == 0 ? cellAt(mx, my) : -1;
        if (i < 0) return super.mouseClicked(mx, my, button);
        String next = BlockMix.toggle(mix, shown.get(i));
        error = next.isEmpty() ? t("At least one block is needed", "Serve almeno un blocco") : next.length() > BlockMix.MAX_LENGTH ? t("Too many blocks", "Troppi blocchi") : "";
        if (error.isEmpty()) {
            mix = next;
            mark();
        }
        return true;
    }

    @Override
    public boolean scrolled(double mx, double my, double v) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) (v * CELL * 2)));
        return true;
    }

    @Override
    public void close() {
        client.setScreen(parent);
        done.accept(mix);
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void drawPanel(DrawContext c) {
        Ui.panel(c, px, py, pw, ph);
        Ui.inset(c, px + 8, gridY(), pw - 16, gridH(), 0xFF8B8B8B);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        c.drawText(textRenderer, title, px + 8, py + 6, Ui.TEXT, false);
        String line = error.isEmpty() ? t("Chosen: ", "Scelti: ") + chosen.size() + t(". Click: add or remove", ". Clic: aggiungi o togli") : error;
        c.drawText(textRenderer, Ui.trim(line, pw - 108), px + 8, py + ph - 19, error.isEmpty() ? Ui.TEXT : Ui.ERROR, false);
        int hover = cellAt(mx, my);
        c.enableScissor(px + 9, gridY() + 1, px + pw - 9, gridY() + gridH() - 1);
        for (int i = scroll / CELL * columns(); i < shown.size(); i++) {
            int x = px + 9 + i % columns() * CELL, y = gridY() + 1 + i / columns() * CELL - scroll;
            if (y > gridY() + gridH()) break;
            if (chosen.contains(shown.get(i))) c.fill(x, y, x + CELL, y + CELL, Ui.PINK);
            else if (i == hover) c.fill(x, y, x + CELL, y + CELL, 0x80FFFFFF);
            c.drawItem(new ItemStack(shown.get(i)), x + 1, y + 1);
        }
        c.disableScissor();
        int max = maxScroll(), track = gridH() - 2;
        if (max > 0) {
            int knob = Math.max(12, track * track / (track + max)), ky = gridY() + 1 + (track - knob) * scroll / max;
            c.fill(px + pw - 12, ky, px + pw - 9, ky + knob, 0xFFFFFFFF);
        }
        if (hover >= 0) c.drawTooltip(textRenderer, shown.get(hover).getName(), mx, my);
    }
}
