package dev.gulag.towerpalette.client;

import com.google.gson.JsonObject;
import dev.gulag.towerpalette.client.mcp.McpServer;
import dev.gulag.towerpalette.core.Lang;
import dev.gulag.towerpalette.core.Tower;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import static dev.gulag.towerpalette.core.Lang.t;

/** Misure della torre e connettore MCP. Si apre anche da Mod Menu, fuori dal mondo. */
public final class SettingsScreen extends PlatformScreen {
    private final Screen parent;
    private final TextFieldWidget[] fields = new TextFieldWidget[5];
    private static String[] labels() { return new String[]{t("Center X", "Centro X"), t("Center Z", "Centro Z"), t("Radius", "Raggio"), t("Min Y", "Y minima"), t("Max Y", "Y massima")}; }
    private TextFieldWidget port;
    private String status = "";
    private boolean ok = true;
    private int px, py, pw, ph;

    public SettingsScreen(@Nullable Screen parent) {
        super(Text.literal(t("TowerPalette settings", "Impostazioni TowerPalette")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 10, 400);
        ph = Math.min(height - 8, 222);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int x = px + 8, w = pw - 16, col = (w - 16) / 5, y = py + 42;
        Tower t = TowerClient.tower();
        String[] values = t == null ? new String[]{"", "", "", "", ""}
                : new String[]{num(t.cx), num(t.cz), String.valueOf(t.radius), String.valueOf(t.yMin), String.valueOf(t.yMax)};
        for (int i = 0; i < 5; i++) {
            fields[i] = addDrawableChild(Ui.field(labels()[i], values[i], 12, x + i * (col + 4), y, col, s -> {}));
        }
        addDrawableChild(Ui.button(t("Save tower size", "Salva misure torre"), x, y + 19, w, 16, this::saveTower)).active = client.world != null;

        Config cfg = Config.get();
        addDrawableChild(Ui.button(t("Language: English", "Lingua: Italiano"), px + pw - 8 - 110, py + 5, 110, 16, () -> {
            cfg.language = cfg.italian() ? "en" : "it";
            cfg.save();
            Lang.client(cfg.italian());
            status = "";
            clearAndInit();
        }));
        int m = py + 104, half = (w - 4) / 2, x2 = x + half + 4;
        addDrawableChild(Ui.button(t("MCP connector: ", "Connettore MCP: ") + (McpServer.running() ? t("ON", "ACCESO") : t("OFF", "SPENTO")), x, m, half, 17, () -> {
            boolean on = !McpServer.running();
            if (on && !applyPort()) return;
            cfg.mcpEnabled = on;
            cfg.save();
            if (on) report(McpServer.start()); else { McpServer.stop(); say(t("Connector off", "Connettore spento"), true); }
            clearAndInit();
        }));
        port = addDrawableChild(Ui.field(t("port", "porta"), String.valueOf(cfg.mcpPort), 5, x2 + 34, m, half - 34, s -> {}));
        port.setTextPredicate(s -> s.matches("\\d*"));
        port.setEditable(!McpServer.running());
        addDrawableChild(Ui.button(t("Copy Claude Code command", "Copia comando Claude Code"), x, m + 20, half, 17, () -> copy(cfg.claudeCommand())));
        addDrawableChild(Ui.button(t("Copy JSON config", "Copia config JSON"), x2, m + 20, half, 17, () -> copy(cfg.mcpJson())));
        addDrawableChild(Ui.button(t("New token", "Rigenera token"), x, m + 40, half, 17, () -> {
            cfg.mcpToken = Config.newToken();
            cfg.save();
            say(t("New token: reconnect the AI with the updated command", "Token nuovo: ricollega l'IA con il comando aggiornato"), true);
        }));
        addDrawableChild(Ui.button(t("Back", "Indietro"), x2, m + 40, half, 17, this::close));
    }

    private static String num(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    private boolean applyPort() {
        try {
            int p = Integer.parseInt(port.getText());
            if (p < 1024 || p > 65535) throw new NumberFormatException();
            Config.get().mcpPort = p;
            return true;
        } catch (NumberFormatException e) {
            say(t("Port must be 1024 to 65535", "Porta tra 1024 e 65535"), false);
            return false;
        }
    }

    private void report(@Nullable String error) { say(error == null ? t("Connector on at ", "Connettore acceso su ") + Config.get().url() : error, error == null); }

    private void say(String s, boolean good) { status = s; ok = good; }

    private void copy(String s) {
        client.keyboard.setClipboard(s);
        say(t("Copied. It contains the token: do not share it", "Copiato. Contiene il token: non condividerlo"), true);
    }

    private void saveTower() {
        try {
            JsonObject t = new JsonObject();
            t.addProperty("cx", Double.parseDouble(fields[0].getText()));
            t.addProperty("cz", Double.parseDouble(fields[1].getText()));
            t.addProperty("radius", Integer.parseInt(fields[2].getText()));
            t.addProperty("yMin", Integer.parseInt(fields[3].getText()));
            t.addProperty("yMax", Integer.parseInt(fields[4].getText()));
            JsonObject o = TowerClient.op("setTower");
            o.add("tower", t);
            TowerClient.request(o).thenAccept(r -> say(r.get("message").getAsString(), r.get("ok").getAsBoolean()));
        } catch (NumberFormatException e) {
            say(t("Fill in every size with a number", "Compila tutte le misure con numeri"), false);
        }
    }

    @Override public void close() { client.setScreen(parent instanceof TowerScreen ? new TowerScreen() : parent); } // nuovo: i pulsanti vanno riscritti se cambia la lingua

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void drawPanel(DrawContext c) {
        Ui.panel(c, px, py, pw, ph);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        int x = px + 8, col = (pw - 32) / 5;
        c.drawText(textRenderer, t("TowerPalette settings", "Impostazioni TowerPalette"), x, py + 7, Ui.TEXT, false);
        c.drawText(textRenderer, t("Tower", "Torre"), x, py + 20, 0xFFA01878, false);
        for (int i = 0; i < 5; i++) c.drawText(textRenderer, labels()[i], x + 1 + i * (col + 4), py + 32, Ui.TEXT, false);
        c.drawText(textRenderer, t("Artificial intelligence", "Intelligenza artificiale"), x, py + 90, 0xFFA01878, false);
        c.drawText(textRenderer, t("Port", "Porta"), x + (pw - 20) / 2 + 4, py + 108, Ui.TEXT, false);
        c.drawTextWrapped(textRenderer, Text.literal(t("In chat: /ai followed by your request (uses Claude Code installed on this PC).", "In chat: /ai seguito dalla richiesta (usa Claude Code installato su questo PC).")), x, py + 168, pw - 16, Ui.TEXT);
        c.drawTextWrapped(textRenderer, Text.literal(status), x, py + ph - 26, pw - 16, ok ? Ui.TEXT : Ui.ERROR);
    }
}
