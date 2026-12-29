package dev.geoguessr.client.ui;

import net.minecraft.client.gui.Font;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext

/**
 * Custom pill-shaped action button (no vanilla button widget). Draw with
 * {@link #render}, feed raw click coordinates to {@link #click}.
 */
public final class PillButton {
    private int x;
    private int y;
    private int width;
    private int height;
    private String label;
    private final boolean primary;
    private boolean enabled = true;
    private final Runnable action;
    private boolean hovered;

    public PillButton(String label, boolean primary, Runnable action) {
        this.label = label;
        this.primary = primary;
        this.action = action;
    }

    public PillButton bounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        return this;
    }

    public int x() { return x; }
    public int y() { return y; }
    public int width() { return width; }
    public int height() { return height; }

    public void setLabel(String label) { this.label = label; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isEnabled() { return enabled; }
    public boolean isHovered() { return hovered; }

    public boolean inside(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public boolean click(double mouseX, double mouseY) {
        if (enabled && inside(mouseX, mouseY)) {
            return trigger();
        }
        return false;
    }

    public boolean trigger() {
        if (!enabled) {
            return false;
        }
        Theme.playClick();
        action.run();
        return true;
    }

    public void render(GuiGraphics g, Font font, double mouseX, double mouseY) {
        this.hovered = enabled && inside(mouseX, mouseY);
        int r = height / 2;
        int top;
        int bottom;
        if (!enabled) {
            top = Theme.DISABLED;
            bottom = 0xFF2E334E;
        } else if (primary) {
            top = hovered ? 0xFF31CF88 : 0xFF22B573;
            bottom = hovered ? 0xFF1FA469 : 0xFF168A57;
        } else {
            top = hovered ? Theme.NEUTRAL_BUTTON_HOVER : Theme.NEUTRAL_BUTTON;
            bottom = hovered ? 0xFF3A4274 : 0xFF2B3158;
        }
        Theme.roundedRect(g, x + 1, y + 2, width, height, r, Theme.withAlpha(0xFF000000, hovered ? 0.34 : 0.25));
        Theme.roundedRect(g, x, y, width, height, r, top);
        if (width > 2 * r + 2) {
            g.fillGradient(x + r, y + 1, x + width - r, y + height - 1, top, bottom);
        }
        if (width > 2 * r + 2 && height > 8) {
            g.fillGradient(x + r + 1, y + 2, x + width - r - 1, y + Math.max(3, height / 2 - 1),
                    Theme.withAlpha(0xFFFFFFFF, enabled ? 0.22 : 0.05), 0x00FFFFFF);
        }
        Theme.roundedOutline(g, x, y, width, height, r,
                hovered ? Theme.withAlpha(0xFFFFFFFF, 0.70) : Theme.withAlpha(0xFFFFFFFF, 0.22));
        int textColor = enabled ? 0xFFFFFFFF : Theme.DISABLED_TEXT;
        g.drawCenteredString(font, label, x + width / 2, y + (height - 9) / 2 + 1, textColor);
    }
}
