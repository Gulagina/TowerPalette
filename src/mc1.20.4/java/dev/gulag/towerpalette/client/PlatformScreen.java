package dev.gulag.towerpalette.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Base delle schermate: nasconde le differenze tra le versioni di Minecraft. Questa e' per 1.20.4. */
public abstract class PlatformScreen extends Screen {
    protected PlatformScreen(Text title) { super(title); }

    static void cursorToStart(TextFieldWidget f) { f.setCursorToStart(false); }

    /** Pannello dietro ai pulsanti. */
    protected abstract void drawPanel(DrawContext c);

    /** Rotella del mouse. @return true se usata */
    public boolean scrolled(double mx, double my, double amount) { return false; }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) {
        super.renderBackground(c, mx, my, delta);
        drawPanel(c);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double amount) {
        return scrolled(mx, my, amount) || super.mouseScrolled(mx, my, horizontal, amount);
    }
}
