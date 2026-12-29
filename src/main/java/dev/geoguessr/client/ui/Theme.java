package dev.geoguessr.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g

/**
 * Shared visual language for BLOCKGUESSR: dark navy/purple gradients, rounded
 * translucent panels, green pill actions, white text and yellow accents.
 * All colours are ARGB (alpha 0xFF for text; alpha 0 makes text invisible).
 */
public final class Theme {
    private Theme() {
    }

    public static final String BRAND = "BLOCKGUESSR";
    public static final String TAGLINE = "6b6t edition";

    // Gradient / surfaces
    public static final int BG_TOP = 0xFF0B1026;
    public static final int BG_BOTTOM = 0xFF1C1238;
    public static final int GLOW_BLUE = 0x331E3A8A;
    public static final int GLOW_PURPLE = 0x332D1B5E;
    public static final int PANEL = 0xED141B36;
    public static final int PANEL_SOLID = 0xFF10162E;
    public static final int PANEL_BORDER = 0x4DFFFFFF;
    public static final int PANEL_SHADOW = 0x66000000;
    public static final int PANEL_HIGHLIGHT = 0x14FFFFFF;
    public static final int MAP_FRAME = 0xFF0C1228;
    public static final int MAP_BG = 0xFF0A1024;
    public static final int TRACK = 0x33FFFFFF;
    public static final int TRACK_BORDER = 0x22FFFFFF;

    // Accents
    public static final int TEXT = 0xFFF5F7FF;
    public static final int MUTED = 0xFFA9B3D1;
    public static final int DIM = 0xFF7B86A8;
    public static final int ACCENT = 0xFFFFD166;
    public static final int ACCENT_SOFT = 0xFFFFE6A8;
    public static final int SUCCESS = 0xFF3DDC84;
    public static final int SUCCESS_LIGHT = 0xFF7BF0B0;
    public static final int SUCCESS_DARK = 0xFF1E9E61;
    public static final int DANGER = 0xFFFF4D5E;
    public static final int GUESS = 0xFF4CC9F0;
    public static final int GUESS_DARK = 0xFF1B86B8;
    public static final int NEUTRAL_BUTTON = 0xFF3B4270;
    public static final int NEUTRAL_BUTTON_HOVER = 0xFF4B548A;
    public static final int DISABLED = 0xFF3A4060;
    public static final int DISABLED_TEXT = 0xFF8790AC;
    public static final int TAG_BG = 0xB3000000;
    public static final int LINE = 0xFFFFFFFF;
    /** High-visibility dashed connector between a guess and the real spot. */
    public static final int CONNECTOR = 0xFFFF3B4E;

    // Font sizes are fixed in Minecraft; "compact" only changes spacing.
    public static final int LINE_HEIGHT = 9;

    public static void background(GuiGraphics g, int width, int height) {
        g.fillGradient(0, 0, width, height, BG_TOP, BG_BOTTOM);
        // Soft colour glows in opposite corners for depth.
        fillCircle(g, (int) (width * 0.86), (int) (height * 0.10), Math.max(40, height / 3), GLOW_BLUE);
        fillCircle(g, (int) (width * 0.10), (int) (height * 0.94), Math.max(40, height / 2), GLOW_PURPLE);
    }

    public static boolean isCompact(int width, int height) {
        return width < 560 || height < 330;
    }

    public static void roundedRect(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        for (int i = 0; i < r; i++) {
            int inset = cornerInset(r, i);
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }

    /** 1px rounded outline: full top/bottom rows and side pixels for each cap row. */
    public static void roundedOutline(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x, y, x + w, y + 1, color);
            g.fill(x, y + h - 1, x + w, y + h, color);
            g.fill(x, y, x + 1, y + h, color);
            g.fill(x + w - 1, y, x + w, y + h, color);
            return;
        }
        for (int i = 0; i < r; i++) {
            int inset = cornerInset(r, i);
            int left = x + inset;
            int right = x + w - inset;
            g.fill(left, y + i, right, y + i + 1, color);
            g.fill(left, y + h - 1 - i, right, y + h - i, color);
            if (i > 0) {
                g.fill(left, y + i + 1, left + 1, y + h - 1 - i, color);
                g.fill(right - 1, y + i + 1, right, y + h - 1 - i, color);
            }
        }
    }

    /**
     * Masks the four corners of an otherwise rectangular clipped viewport so it
     * looks rounded inside a MAP_FRAME-coloured frame.
     */
    public static void maskCorners(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        int cap = Math.min(r, h / 2);
        for (int i = 0; i < cap; i++) {
            int inset = cornerInset(r, i);
            g.fill(x, y + i, x + inset, y + i + 1, color);
            g.fill(x + w - inset, y + i, x + w, y + i + 1, color);
            g.fill(x, y + h - 1 - i, x + inset, y + h - i, color);
            g.fill(x + w - inset, y + h - 1 - i, x + w, y + h - i, color);
        }
    }

    private static int cornerInset(int r, int row) {
        double dy = r - 1 - row + 0.5;
        double dx = Math.sqrt(Math.max(0.0, (double) r * r - dy * dy));
        return (int) Math.round(r - dx);
    }

    public static void panel(GuiGraphics g, int x, int y, int w, int h, int radius) {
        roundedRect(g, x + 2, y + 4, w, h, radius, PANEL_SHADOW);
        roundedRect(g, x - 1, y - 1, w + 2, h + 2, radius + 1, PANEL_BORDER);
        roundedRect(g, x, y, w, h, radius, PANEL);
        int r = Math.min(radius, Math.min(w, h) / 2);
        if (w > 2 * r + 2 && h > 10) {
            g.fillGradient(x + r, y + 1, x + w - r, y + Math.min(h / 2, 24), PANEL_HIGHLIGHT, 0x00FFFFFF);
        }
    }

    public static void fillCircle(GuiGraphics g, int cx, int cy, int radius, int color) {
        if (radius <= 0) {
            return;
        }
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.sqrt((double) radius * radius - (double) dy * dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    public static void fillEllipse(GuiGraphics g, double cx, double cy, double rx, double ry, int color) {
        if (rx <= 0.1 || ry <= 0.1) {
            return;
        }
        int y0 = (int) Math.floor(cy - ry);
        int y1 = (int) Math.ceil(cy + ry);
        for (int y = y0; y < y1; y++) {
            double ny = (y + 0.5 - cy) / ry;
            double k = 1.0 - ny * ny;
            if (k < 0.0) {
                continue;
            }
            int half = (int) Math.round(rx * Math.sqrt(k));
            g.fill((int) Math.round(cx) - half, y, (int) Math.round(cx) + half, y + 1, color);
        }
    }

    // ------------------------------------------------------------ colour

    public static int withAlpha(int color, double alpha) {
        int a = (int) Math.round(((color >>> 24) & 0xFF) * clamp01(alpha));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    public static int lerpColor(int a, int b, double t) {
        double k = clamp01(t);
        int aa = (int) Math.round(((a >>> 24) & 0xFF) + (((b >>> 24) & 0xFF) - ((a >>> 24) & 0xFF)) * k);
        int rr = (int) Math.round(((a >>> 16) & 0xFF) + (((b >>> 16) & 0xFF) - ((a >>> 16) & 0xFF)) * k);
        int gg = (int) Math.round(((a >>> 8) & 0xFF) + (((b >>> 8) & 0xFF) - ((a >>> 8) & 0xFF)) * k);
        int bb = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * k);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    public static int brighten(int color, double amount) {
        int mix = lerpColor(color, 0xFFFFFFFF, amount);
        return (color & 0xFF000000) | (mix & 0x00FFFFFF);
    }

    // ------------------------------------------------------------ easing / time

    public static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    public static double phase(double elapsed, double start, double end) {
        if (end <= start) {
            return elapsed >= end ? 1.0 : 0.0;
        }
        return clamp01((elapsed - start) / (end - start));
    }

    public static double easeOutCubic(double t) {
        double u = 1.0 - clamp01(t);
        return 1.0 - u * u * u;
    }

    public static double easeInOutCubic(double t) {
        double x = clamp01(t);
        return x < 0.5 ? 4.0 * x * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 3.0) / 2.0;
    }

    public static double easeOutBack(double t) {
        double x = clamp01(t);
        double c1 = 1.70158;
        double c3 = c1 + 1.0;
        double u = x - 1.0;
        return 1.0 + c3 * u * u * u + c1 * u * u;
    }

    public static double easeOutBounce(double t) {
        double x = clamp01(t);
        double n1 = 7.5625;
        double d1 = 2.75;
        if (x < 1.0 / d1) {
            return n1 * x * x;
        }
        if (x < 2.0 / d1) {
            x -= 1.5 / d1;
            return n1 * x * x + 0.75;
        }
        if (x < 2.5 / d1) {
            x -= 2.25 / d1;
            return n1 * x * x + 0.9375;
        }
        x -= 2.625 / d1;
        return n1 * x * x + 0.984375;
    }

    // ------------------------------------------------------------ mouse / sound

    public static double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledXPos(mc.getWindow());
    }

    public static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledYPos(mc.getWindow());
    }

    private static SimpleSoundInstance uiSound(Holder<SoundEvent> sound, float pitch) {
        //? if >=26.4 {
        /*return SimpleSoundInstance.forUI(sound, pitch, 0.25f);
        *///?} else {
        return SimpleSoundInstance.forUI(sound, pitch);
        //?}
    }

    public static void playClick() {
        Minecraft.getInstance().getSoundManager().play(uiSound(SoundEvents.UI_BUTTON_CLICK, 1.05f));
    }

    /** Subtle chime used for pin/flag arrivals. */
    public static void playPin() {
        Minecraft.getInstance().getSoundManager().play(uiSound(SoundEvents.NOTE_BLOCK_BELL, 1.35f));
    }

    /** Soft tick at the given pitch, used while points count up and for timer warnings. */
    public static void playTick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(uiSound(SoundEvents.NOTE_BLOCK_PLING, pitch));
    }

    public static void playWarning() {
        Minecraft.getInstance().getSoundManager().play(uiSound(SoundEvents.NOTE_BLOCK_PLING, 0.55f));
    }
}
