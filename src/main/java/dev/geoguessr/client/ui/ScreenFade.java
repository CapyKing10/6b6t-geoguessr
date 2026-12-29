package dev.geoguessr.client.ui;

//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g

/** Short time-based fade-in overlay after switching screens or entering gameplay. */
public final class ScreenFade {
    private static final long DURATION_NANOS = 260_000_000L;
    private static volatile long startNanos;

    private ScreenFade() {
    }

    public static void begin() {
        startNanos = System.nanoTime();
    }

    public static void clear() {
        startNanos = 0L;
    }

    public static void render(GuiGraphics g, int width, int height) {
        long start = startNanos;
        if (start == 0L) {
            return;
        }
        double t = (System.nanoTime() - start) / (double) DURATION_NANOS;
        if (t >= 1.0) {
            startNanos = 0L;
            return;
        }
        double alpha = (1.0 - Theme.easeOutCubic(t)) * 0.85;
        g.fill(0, 0, width, height, Theme.withAlpha(Theme.BG_TOP, alpha));
    }
}
