package dev.geoguessr.client.ui;

//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g

/** Rounded progress / score bar with a green-to-yellow gradient fill. */
public final class UiProgressBar {
    private UiProgressBar() {
    }

    public static void render(GuiGraphics g, int x, int y, int width, int height, double progress,
                              int startColor, int endColor) {
        if (width <= 0 || height <= 0) {
            return;
        }
        double p = Theme.clamp01(progress);
        int r = height / 2;
        Theme.roundedRect(g, x - 1, y - 1, width + 2, height + 2, r + 1, Theme.TRACK_BORDER);
        Theme.roundedRect(g, x, y, width, height, r, Theme.TRACK);
        // Inner shadow along the top gives the track some depth.
        if (width > 2 * r + 2) {
            g.fillGradient(x + r, y + 1, x + width - r, y + Math.max(2, height / 2),
                    Theme.withAlpha(0xFF000000, 0.22), 0x00000000);
        }
        int fillW = (int) Math.round(width * p);
        if (fillW <= 0) {
            return;
        }
        // Keep the rounded shape valid for very short fills.
        int fillR = Math.min(r, fillW / 2);
        int base = Theme.lerpColor(startColor, endColor, p);
        Theme.roundedRect(g, x, y, fillW, height, fillR, base);
        if (fillW > height) {
            int innerLeft = x + r;
            int innerRight = x + fillW - r;
            if (innerRight > innerLeft) {
                g.fillGradient(innerLeft, y + 1, innerRight, y + height - 1, startColor, endColor);
            }
            // Soft glow at the leading edge.
            if (p > 0.015 && p < 0.995) {
                Theme.fillCircle(g, x + fillW - r, y + height / 2, Math.max(2, height / 2 + 2),
                        Theme.withAlpha(endColor, 0.28));
            }
        }
    }
}
