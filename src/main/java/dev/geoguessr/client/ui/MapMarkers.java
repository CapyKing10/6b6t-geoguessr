package dev.geoguessr.client.ui;

import net.minecraft.client.gui.Font;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext

/** Reusable map markers and overlays: guess pin, real-spot flag, ring and dashed line. */
public final class MapMarkers {
    private MapMarkers() {
    }

    /** Numbered circular badge used by the final-results map for guesses and real spots. */
    public static void drawNumberBadge(GuiGraphics g, Font font, double cx, double cy, double radius,
                                       int fillColor, String label, double alpha) {
        if (radius < 1.0 || alpha <= 0.0) {
            return;
        }
        int ix = (int) Math.round(cx);
        int iy = (int) Math.round(cy);
        int r = (int) Math.round(radius);
        Theme.fillEllipse(g, cx, cy + radius * 0.85, radius * 1.15, radius * 0.45, Theme.withAlpha(0xFF000000, 0.32 * alpha));
        Theme.fillCircle(g, ix, iy, r + 2, Theme.withAlpha(0xFFFFFFFF, alpha));
        Theme.fillCircle(g, ix, iy, r, Theme.withAlpha(fillColor, alpha));
        Theme.fillCircle(g, ix, iy, Math.max(1, r - 2), Theme.withAlpha(Theme.lerpColor(fillColor, 0xFFFFFFFF, 0.16), alpha));
        g.drawCenteredString(font, label, ix, iy - 4, Theme.withAlpha(0xFF071226, alpha));
    }

    public static void drawDashedLine(GuiGraphics g, double x1, double y1, double x2, double y2,
                                      double progress, int color, double thickness) {
        double p = Theme.clamp01(progress);
        if (p <= 0.0) {
            return;
        }
        double dx = x2 - x1;
        double dy = y2 - y1;
        double length = Math.hypot(dx, dy);
        if (length < 1.0) {
            return;
        }
        double maxDist = length * p;
        double dash = 6.0;
        double gap = 5.0;
        double cycle = dash + gap;
        double half = Math.max(0.5, thickness / 2.0);
        for (double s = 0.0; s <= maxDist; s += 0.75) {
            if ((s % cycle) > dash) {
                continue;
            }
            double t = s / length;
            double px = x1 + dx * t;
            double py = y1 + dy * t;
            g.fill((int) Math.floor(px - half), (int) Math.floor(py - half),
                    (int) Math.ceil(px + half), (int) Math.ceil(py + half), color);
        }
    }

    public static void drawRing(GuiGraphics g, double cx, double cy, double radius, int color, double alpha) {
        if (radius < 1.0 || alpha <= 0.0) {
            return;
        }
        int argb = Theme.withAlpha(color, alpha);
        int steps = Math.max(28, (int) Math.ceil(radius * 6.0));
        for (int i = 0; i < steps; i++) {
            double angle = Math.PI * 2.0 * i / steps;
            int px = (int) Math.round(cx + Math.cos(angle) * radius);
            int py = (int) Math.round(cy + Math.sin(angle) * radius);
            g.fill(px, py, px + 2, py + 2, argb);
        }
    }

    /**
     * Teardrop guess pin. (tipX, tipY) is the world point on the map; scale is
     * relative size; alpha 0..1 fades the whole marker.
     */
    public static void drawPin(GuiGraphics g, double tipX, double tipY, double scale, double alpha, int color) {
        if (scale <= 0.02 || alpha <= 0.01) {
            return;
        }
        double s = scale;
        double a = Theme.clamp01(alpha);
        int white = Theme.withAlpha(0xFFFFFFFF, a);
        int fill = Theme.withAlpha(color, a);
        int dark = Theme.withAlpha(Theme.lerpColor(color, 0xFF000000, 0.28), a);
        Theme.fillEllipse(g, tipX, tipY, 7.0 * s, 2.3 * s, Theme.withAlpha(0xFF000000, 0.36 * a));

        double headY = tipY - 15.0 * s;
        double stemTop = headY + 2.0 * s;
        int rows = Math.max(2, (int) Math.ceil(tipY - stemTop));
        for (int i = 0; i <= rows; i++) {
            double t = i / (double) rows;
            int y = (int) Math.floor(tipY - i);
            double halfOuter = 1.3 + t * 4.3 * s;
            g.fill((int) Math.floor(tipX - halfOuter), y, (int) Math.ceil(tipX + halfOuter), y + 1, white);
        }
        for (int i = 1; i < rows - 1; i++) {
            double t = i / (double) rows;
            int y = (int) Math.floor(tipY - i);
            double halfInner = 0.4 + t * 3.0 * s;
            g.fill((int) Math.floor(tipX - halfInner), y, (int) Math.ceil(tipX + halfInner), y + 1, fill);
        }
        Theme.fillCircle(g, (int) Math.round(tipX), (int) Math.round(headY), (int) Math.round(7.2 * s), white);
        Theme.fillCircle(g, (int) Math.round(tipX), (int) Math.round(headY), (int) Math.round(5.3 * s), fill);
        // Lower-right shade inside the head for a subtle glossy look.
        Theme.fillCircle(g, (int) Math.round(tipX + 1.4 * s), (int) Math.round(headY + 1.6 * s),
                (int) Math.round(2.9 * s), dark);
        Theme.fillCircle(g, (int) Math.round(tipX - 0.9 * s), (int) Math.round(headY - 1.2 * s),
                (int) Math.round(2.2 * s), white);
    }

    /**
     * Real-spot flag popping in at (baseX, baseY). ringProgress 0..1 and
     * ringAlpha control the expanding ground ring (pass 0 when no ring is shown).
     */
    public static void drawFlag(GuiGraphics g, double baseX, double baseY, double scale, double alpha,
                                int flagColor, double ringProgress, double ringAlpha) {
        if (ringProgress > 0.0 && ringProgress < 1.0 && ringAlpha > 0.0) {
            double eased = Theme.easeOutCubic(ringProgress);
            double radius = 4.0 + 26.0 * eased;
            drawRing(g, baseX, baseY, radius, flagColor, ringAlpha * (1.0 - ringProgress) * 0.95);
        }
        if (scale <= 0.02 || alpha <= 0.01) {
            return;
        }
        double s = scale;
        double a = Theme.clamp01(alpha);
        int white = Theme.withAlpha(0xFFFFFFFF, a);
        int gold = Theme.withAlpha(flagColor, a);
        int goldLight = Theme.withAlpha(Theme.lerpColor(flagColor, 0xFFFFFFFF, 0.35), a);

        Theme.fillEllipse(g, baseX, baseY, 7.2 * s, 2.3 * s, Theme.withAlpha(0xFF000000, 0.36 * a));

        double poleBottom = baseY - 1.5 * s;
        double poleTop = poleBottom - 22.0 * s;
        int poleW = Math.max(1, (int) Math.round(1.8 * s));
        int poleX = (int) Math.round(baseX - poleW / 2.0);
        g.fill(poleX, (int) Math.round(poleTop), poleX + poleW, (int) Math.round(poleBottom), white);
        Theme.fillCircle(g, (int) Math.round(baseX), (int) Math.round(poleBottom), (int) Math.round(2.6 * s), gold);
        Theme.fillCircle(g, (int) Math.round(baseX), (int) Math.round(poleBottom), (int) Math.round(1.2 * s), white);
        Theme.fillCircle(g, (int) Math.round(baseX), (int) Math.round(poleTop), (int) Math.round(2.0 * s), white);

        int flagW = Math.max(4, (int) Math.round(15.0 * s));
        int flagH = Math.max(3, (int) Math.round(10.0 * s));
        int flagX = poleX + poleW - 1;
        int flagY = (int) Math.round(poleTop + 1.0 * s);
        Theme.roundedRect(g, flagX, flagY, flagW, flagH, Math.max(2, (int) Math.round(2.5 * s)), gold);
        Theme.roundedRect(g, flagX + 1, flagY + 1, Math.max(1, flagW - 3), Math.max(1, flagH / 3), 1, goldLight);
        Theme.fillCircle(g, flagX + flagW * 2 / 3, flagY + flagH * 3 / 5, Math.max(1, (int) Math.round(1.7 * s)), white);
    }
}
