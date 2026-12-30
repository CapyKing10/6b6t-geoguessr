package dev.geoguessr.client;

import dev.geoguessr.client.ui.MapWidget;
import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import dev.geoguessr.client.ui.UiProgressBar;
import dev.geoguessr.core.Scoring;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
import net.minecraft.client.Minecraft;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawString(' -> 'text(' as geo_text
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext
//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen

/**
 * In-game HUD: rounded top bar (round + total score, pulsing red timer in the
 * last 10 seconds, walk budget with near-limit warning) and a minimap preview
 * in the bottom-right corner that the M key expands.
 */
public final class GeoHud {
    private static MapWidget previewMap;

    private GeoHud() {
    }

    /** Screen-space bounds {x, y, size, size} of the HUD minimap preview. */
    public static int[] minimapRect(int width, int height) {
        boolean compact = Theme.isCompact(width, height);
        int size = (int) Theme.clamp(Math.min(width, height) * 0.24, compact ? 58 : 72, 112);
        int margin = compact ? 7 : 10;
        return new int[]{width - size - margin, height - size - margin, size, size};
    }

    public static void render(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            return;
        }
        GeoGameServer state = GeoSession.currentState(mc);
        if (state == null || state.phase() != GeoGameServer.Phase.PLAYING) {
            return;
        }
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        boolean compact = Theme.isCompact(w, h);
        var font = mc.font;

        // ---------------- top bar ----------------
        int barW = Math.min(w - 12, compact ? 420 : 560);
        int barH = compact ? 34 : 38;
        int barX = (w - barW) / 2;
        int barY = 6;
        Theme.panel(graphics, barX, barY, barW, barH, 12);

        // Left: round + total score.
        int leftX = barX + 11;
        int labelY = barY + (compact ? 5 : 6);
        String roundText = "ROUND " + (state.roundIndex() + 1) + " / " + GeoSession.roundCount();
        graphics.drawString(font, roundText, leftX, labelY, Theme.ACCENT, true);
        String scoreLabel = "SCORE";
        String scoreValue = String.format("%,d", GeoSession.totalScore());
        graphics.drawString(font, scoreLabel, leftX, labelY + 12, Theme.MUTED, false);
        graphics.drawString(font, scoreValue, leftX + font.width(scoreLabel) + 5, labelY + 12, Theme.TEXT, true);

        // Center: timer pill, red + pulsing in the last 10 seconds.
        int secondsLeft = state.secondsRemaining();
        int ticksLeft = state.ticksRemaining();
        boolean urgent = ticksLeft <= 200;
        double pulse = 0.5 + 0.5 * Math.sin((System.nanoTime() / 1_000_000_000.0) * Math.PI * 2.0 * 2.2);
        String timeText = String.format("%d:%02d", secondsLeft / 60, secondsLeft % 60);
        int timerW = compact ? 66 : 78;
        int timerH = barH - 10;
        int timerX = barX + (barW - timerW) / 2;
        int timerY = barY + 5;
        int timerCenterX = barX + barW / 2;
        if (urgent) {
            Theme.roundedRect(graphics, timerX - 3, timerY - 3, timerW + 6, timerH + 6, timerH / 2 + 3,
                    Theme.withAlpha(Theme.DANGER, 0.10 + 0.16 * pulse));
        }
        int timerBg = urgent ? Theme.lerpColor(0xFF3B0D1A, 0xFF7A1526, pulse) : 0xB3101730;
        int timerBorder = urgent ? Theme.withAlpha(0xFFFF9AA3, 0.55 + 0.40 * pulse) : Theme.withAlpha(0xFFFFFFFF, 0.22);
        int timerTextColor = urgent ? Theme.lerpColor(0xFFFF7C88, 0xFFFFFFFF, 0.25 + 0.55 * pulse) : 0xFFFFFFFF;
        Theme.roundedRect(graphics, timerX, timerY, timerW, timerH, timerH / 2, timerBg);
        Theme.roundedOutline(graphics, timerX, timerY, timerW, timerH, timerH / 2, timerBorder);
        graphics.drawCenteredString(font, timeText, timerCenterX, timerY + (timerH - 9) / 2 + 1, timerTextColor);

        // Right: walk budget with mini bar and near-limit warning.
        double walked = Math.min(Scoring.WALK_LIMIT, Math.max(0.0, state.currentDistance()));
        double remaining = Math.max(0.0, Scoring.WALK_LIMIT - walked);
        boolean nearLimit = remaining <= 20.0;
        double walkPulse = 0.5 + 0.5 * Math.sin((System.nanoTime() / 1_000_000_000.0) * Math.PI * 2.0 * 3.0);
        int rightW = compact ? 108 : 136;
        int rightX = barX + barW - 11 - rightW;
        int rightEdge = barX + barW - 11;
        if (nearLimit) {
            String warn = "NEAR LIMIT";
            String leftText = String.format("%.0fm LEFT", remaining);
            int warnColor = Theme.lerpColor(0xFFFF8A3D, 0xFFFF4D5E, walkPulse);
            graphics.drawString(font, warn, rightX, labelY, warnColor, true);
            graphics.drawString(font, leftText, rightEdge - font.width(leftText), labelY, warnColor, true);
        } else {
            String walkLabel = "WALK";
            String walkValue = String.format("%d / %d", (int) Math.round(walked), Scoring.WALK_LIMIT);
            graphics.drawString(font, walkLabel, rightX, labelY, Theme.ACCENT, true);
            graphics.drawString(font, walkValue, rightEdge - font.width(walkValue), labelY, Theme.TEXT, true);
        }
        int miniBarH = compact ? 4 : 5;
        int miniBarY = barY + barH - (compact ? 8 : 9);
        UiProgressBar.render(graphics, rightX, miniBarY, rightW, miniBarH, walked / Scoring.WALK_LIMIT,
                nearLimit ? Theme.ACCENT : Theme.GUESS, nearLimit ? Theme.DANGER : Theme.ACCENT);

        // ---------------- minimap preview (bottom-right) ----------------
        PackManifest manifest = GeoSession.manifest();
        if (manifest != null && MapTexture.isLoaded()) {
            if (previewMap == null) {
                previewMap = new MapWidget(manifest.map());
            }
            int[] rect = minimapRect(w, h);
            previewMap.layout(rect[0], rect[1], rect[2], rect[3]);
            previewMap.resetView(1.0);
            previewMap.begin(graphics);
            previewMap.end(graphics);
            String tag = "M · MAP";
            int tagW = font.width(tag) + 10;
            int tagH = 13;
            int tagX = rect[0] + rect[2] / 2 - tagW / 2;
            int tagY = rect[1] + rect[3] - tagH - 4;
            Theme.roundedRect(graphics, tagX, tagY, tagW, tagH, 6, Theme.TAG_BG);
            Theme.roundedOutline(graphics, tagX, tagY, tagW, tagH, 6, Theme.withAlpha(0xFFFFFFFF, 0.18));
            graphics.drawString(font, tag, tagX + 5, tagY + 2, Theme.TEXT, false);
        }

        ScreenFade.render(graphics, w, h);
    }
}
