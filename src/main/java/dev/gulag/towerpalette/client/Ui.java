package dev.gulag.towerpalette.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** Pezzi condivisi dalle schermate, nello stile dell'inventario vanilla. */
final class Ui {
    static final int TEXT = 0xFF404040, PINK = 0xFFFF55C8, CYAN = 0xFF35E0F0, ERROR = 0xFFB01010;

    private Ui() {}

    static void panel(DrawContext c, int x, int y, int w, int h) {
        c.fill(x + 1, y, x + w - 1, y + h, 0xFF000000);
        c.fill(x, y + 1, x + w, y + h - 1, 0xFF000000);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFFFFFFF);
        c.fill(x + 3, y + 3, x + w - 1, y + h - 1, 0xFF555555);
        c.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFFC6C6C6);
    }

    static void inset(DrawContext c, int x, int y, int w, int h, int fill) {
        c.fill(x, y, x + w, y + h, 0xFFFFFFFF);
        c.fill(x, y, x + w - 1, y + h - 1, 0xFF373737);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static String trim(String s, int w) {
        var font = MinecraftClient.getInstance().textRenderer;
        return font.getWidth(s) <= w ? s : font.trimToWidth(s, Math.max(0, w - font.getWidth("..."))) + "...";
    }

    static ButtonWidget button(String label, int x, int y, int w, int h, Runnable action) {
        return ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y, w, h).build();
    }

    static TextFieldWidget field(String label, String value, int max, int x, int y, int w, Consumer<String> changed) {
        TextFieldWidget f = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, x + 1, y + 1, w - 2, 14, Text.literal(label));
        f.setMaxLength(max);
        f.setText(value);
        PlatformScreen.cursorToStart(f);
        f.setPlaceholder(Text.literal(label).formatted(Formatting.DARK_GRAY));
        f.setChangedListener(changed);
        return f;
    }

    /** Cursore con valori arrotondati a step. */
    static final class Slider extends SliderWidget {
        private final double min, max, step;
        private final DoubleFunction<String> label;
        private final DoubleConsumer changed;

        Slider(int x, int y, int w, double min, double max, double step, double value, DoubleFunction<String> label, DoubleConsumer changed) {
            super(x, y, w, 16, Text.empty(), Math.max(0, Math.min(1, (value - min) / (max - min))));
            this.min = min;
            this.max = max;
            this.step = step;
            this.label = label;
            this.changed = changed;
            updateMessage();
        }

        private double real() { return Math.round((min + value * (max - min)) / step) * step; }

        @Override protected void updateMessage() { setMessage(Text.literal(label.apply(real()))); }

        @Override protected void applyValue() { changed.accept(real()); }
    }
}
