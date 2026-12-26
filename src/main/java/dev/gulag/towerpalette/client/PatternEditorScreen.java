package dev.gulag.towerpalette.client;

import dev.gulag.towerpalette.core.BlockMix;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.PatternDef;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

import static dev.gulag.towerpalette.core.Lang.t;

/** Crea o modifica un preset personale, con anteprima dal vivo. */
final class PatternEditorScreen extends PlatformScreen {
    private final Screen parent;
    private final PatternDef def;
    private final Consumer<PatternDef> saved;
    private ButtonWidget save;
    private String error;
    private int px, py, pw, ph;

    PatternEditorScreen(Screen parent, PatternDef source, Consumer<PatternDef> saved) {
        super(Text.literal(t("Custom preset", "Preset personale")));
        this.parent = parent;
        this.saved = saved;
        def = source.copy();
        if (def.name.isEmpty()) {
            def.name = t("My pattern", "Il mio pattern");
            def.base = "white_concrete";
            def.rules.add(new PatternDef.Rule("sin(a*6+y*0.3)>0", "cyan_concrete"));
        } else if (!PatternLibrary.isCustom(def.id)) {
            def.id = "";
            def.name = Ui.trim(def.name, 180) + t(" (copy)", " (copia)");
        }
    }

    @Override
    protected void init() {
        pw = Math.min(width - 10, 470);
        ph = Math.min(height - 8, 236);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int x = px + 8, w = pw - 16 - 88, y = py + 18, third = (w - 8) / 3;
        addDrawableChild(Ui.field(t("name", "nome"), def.name, 40, x, y, w, s -> { def.name = s; check(); }));
        String coords = switch (def.coords) { case "raw" -> t("world (-r)", "mondo (-r)"); case "normal" -> t("-1 to 1", "da -1 a 1"); default -> t("center (-c)", "centro (-c)"); };
        addDrawableChild(Ui.button("XYZ: " + coords, x, y + 18, third + 16, 16, () -> {
            def.coords = switch (def.coords) { case "center" -> "raw"; case "raw" -> "normal"; default -> "center"; };
            clearAndInit();
        }));
        addDrawableChild(Ui.button(def.kind.equals("floor") ? t("Floor", "Piano") : t("Wall", "Muro"), x + third + 20, y + 18, third - 24, 16, () -> {
            def.kind = def.kind.equals("floor") ? "wall" : "floor";
            clearAndInit();
        }));
        addDrawableChild(Ui.button(t("Paste WorldEdit", "Incolla WorldEdit"), x + 2 * third, y + 18, third + 8, 16, this::paste));
        addDrawableChild(Ui.field(t("base: empty = existing blocks", "base: vuoto = blocchi esistenti"), def.base, BlockMix.MAX_LENGTH, x + 34, y + 37, w - 34, s -> { def.base = s; check(); }));
        int blocksW = w * 2 / 5, fw = w - 14 - blocksW - 18;
        for (int i = 0; i < def.rules.size(); i++) {
            PatternDef.Rule r = def.rules.get(i);
            int ry = y + 55 + i * 17;
            addDrawableChild(Ui.field("formula", r.when, 1000, x + 14, ry, fw, s -> { r.when = s; check(); }));
            addDrawableChild(Ui.field(t("blocks", "blocchi"), r.blocks, BlockMix.MAX_LENGTH, x + 14 + fw, ry, blocksW, s -> { r.blocks = s; check(); }));
            addDrawableChild(Ui.button("x", x + w - 16, ry, 16, 16, () -> { def.rules.remove(r); clearAndInit(); }));
        }
        int by = py + ph - 24;
        addDrawableChild(Ui.button(t("+ Rule", "+ Regola"), x, by, 70, 17, () -> { def.rules.add(new PatternDef.Rule("", "")); clearAndInit(); }))
                .active = def.rules.size() < PatternDef.MAX_RULES;
        save = addDrawableChild(Ui.button(t("Save and use", "Salva e usa"), px + pw - 8 - 164, by, 80, 17, this::save));
        addDrawableChild(Ui.button(t("Back", "Indietro"), px + pw - 8 - 80, by, 80, 17, this::close));
        check();
    }

    private void check() {
        error = null;
        try {
            new CompiledPattern(def);
            if (def.name.isBlank()) error = t("A name is needed", "Serve un nome");
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
        if (save != null) save.active = error == null;
    }

    private void paste() {
        try {
            PatternDef p = PatternLibrary.fromWorldEdit(client.keyboard.getClipboard());
            def.coords = p.coords;
            def.base = p.base;
            def.rules = p.rules;
            clearAndInit();
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
    }

    private void save() {
        try {
            PatternDef p = PatternLibrary.save(def);
            client.setScreen(parent);
            saved.accept(p);
        } catch (IllegalArgumentException | IllegalStateException e) {
            error = e.getMessage();
        }
    }

    @Override public void close() { client.setScreen(parent); }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void drawPanel(DrawContext c) {
        Ui.panel(c, px, py, pw, ph);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        int x = px + 8, y = py + 18, side = px + pw - 8 - 80;
        c.drawText(textRenderer, title, x, py + 6, Ui.TEXT, false);
        c.drawText(textRenderer, "Base", x, y + 41, Ui.TEXT, false);
        for (int i = 0; i < def.rules.size(); i++) c.drawText(textRenderer, String.valueOf(i + 1), x + 2, y + 59 + i * 17, Ui.TEXT, false);
        Ui.inset(c, side, y, 80, 80, 0xFF14171F);
        PatternPreview.draw(c, def, side + 1, y + 1, 78);
        c.drawTextWrapped(textRenderer, Text.literal(t("The last true rule wins.", "Vince l'ultima regola vera.")), side, y + 86, 80, Ui.TEXT);
        c.drawText(textRenderer, t("x y z, r radius, a angle, h height 0-1, u v surface", "x y z, r raggio, a angolo, h altezza 0-1, u v superficie"), x, py + ph - 48, Ui.TEXT, false);
        String line = error != null ? error : "sin cos abs sqrt atan2 floor mod min max noise(x,y,z) random()";
        c.drawText(textRenderer, Ui.trim(line, pw - 16), x, py + ph - 37, error != null ? Ui.ERROR : Ui.TEXT, false);
    }
}
