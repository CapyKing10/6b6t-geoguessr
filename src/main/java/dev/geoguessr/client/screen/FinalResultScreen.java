package dev.geoguessr.client.screen;

import dev.geoguessr.client.MapTexture;
import dev.geoguessr.client.ui.MapMarkers;
import dev.geoguessr.client.ui.MapWidget;
import dev.geoguessr.client.ui.PillButton;
import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import dev.geoguessr.core.Scoring;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawString(' -> 'text(' as geo_text
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext
//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264

/**
 * Final results: one map with all five numbered guesses and real spots joined
 * by dashed lines, a per-round breakdown, total out of 25,000 and Play Again.
 */
public final class FinalResultScreen extends Screen {
    private static final int MOUSE_LEFT = 0;
    private static final int KEY_SPACE = 32;
    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;

    private final PillButton playAgainButton = new PillButton("PLAY AGAIN", true, GeoSession::playAgain);
    private MapWidget mapWidget;
    private int layoutW = -1;
    private int layoutH = -1;
    private boolean dragging;
    private double dragLastX;
    private double dragLastY;

    public FinalResultScreen() {
        super(Component.literal("Final results"));
        MapTexture.ensureLoaded();
        ScreenFade.begin();
    }

    private void fitAllPoints() {
        PackManifest.LocationEntry[] locations = GeoSession.manifest().locations().toArray(new PackManifest.LocationEntry[0]);
        GeoGameServer.GuessResult[] guesses = GeoSession.roundGuesses();
        double minX = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            PackManifest.LocationEntry loc = locations[i];
            minX = Math.min(minX, loc.answer().x());
            maxX = Math.max(maxX, loc.answer().x());
            minZ = Math.min(minZ, loc.answer().z());
            maxZ = Math.max(maxZ, loc.answer().z());
            if (guesses[i] != null) {
                minX = Math.min(minX, guesses[i].x());
                maxX = Math.max(maxX, guesses[i].x());
                minZ = Math.min(minZ, guesses[i].z());
                maxZ = Math.max(maxZ, guesses[i].z());
            }
        }
        // Allow a slight zoom-out below the normal whole-map fit so edge locations keep
        // their numbered badges fully inside the viewport.
        double[] fit = mapWidget.viewForBounds(minX, minZ, maxX, maxZ, 0.16, 0.85, 2.4);
        mapWidget.setView(fit[0], fit[1], fit[2]);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int w = this.width;
        int h = this.height;
        boolean compact = Theme.isCompact(w, h);
        Theme.background(graphics, w, h);

        int margin = compact ? 8 : 16;
        int cardX = margin;
        int cardY = margin;
        int cardW = w - margin * 2;
        int cardH = h - margin * 2;
        Theme.panel(graphics, cardX, cardY, cardW, cardH, 14);

        int pad = compact ? 8 : 12;
        int innerX = cardX + pad;
        int innerY = cardY + pad;
        int innerW = cardW - pad * 2;
        int innerH = cardH - pad * 2;
        int headerH = compact ? 16 : 22;
        int headerGap = compact ? 4 : 6;
        int contentY = innerY + headerH + headerGap;
        int contentH = Math.max(70, innerH - headerH - headerGap);
        int gap = compact ? 8 : 12;
        int mapW = Math.max(90, (int) Math.round((innerW - gap) * (compact ? 0.50 : 0.54)));
        int mapX = innerX;
        int mapY = contentY;
        int mapH = contentH;
        int sideX = mapX + mapW + gap;
        int sideY = contentY;
        int sideW = Math.max(80, innerX + innerW - sideX);
        int sideH = contentH;

        // ---- header ----
        int headerTextY = innerY + (headerH - 9) / 2 + 1;
        Theme.roundedRect(graphics, innerX, innerY + (headerH - 11) / 2, 4, 11, 2, Theme.ACCENT);
        graphics.drawString(font, "FINAL RESULTS", innerX + 10, headerTextY, Theme.TEXT, true);
        graphics.drawString(font, Theme.BRAND, innerX + innerW - font.width(Theme.BRAND), headerTextY, Theme.MUTED, true);

        // ---- map with all guesses + real spots ----
        if (mapWidget == null) {
            mapWidget = new MapWidget(GeoSession.manifest().map());
            mapWidget.setZoomLimits(0.85, 4.0);
        }
        if (layoutW != w || layoutH != h) {
            layoutW = w;
            layoutH = h;
            mapWidget.layout(mapX, mapY, mapW, mapH);
            fitAllPoints();
        } else {
            mapWidget.layout(mapX, mapY, mapW, mapH);
        }

        PackManifest.LocationEntry[] locations = GeoSession.manifest().locations().toArray(new PackManifest.LocationEntry[0]);
        GeoGameServer.GuessResult[] guesses = GeoSession.roundGuesses();
        double markerScale = Theme.clamp(Math.min(mapW, mapH) / 220.0, 0.70, 1.05);
        double badgeRadius = Math.max(6.0, 8.0 * markerScale);

        mapWidget.begin(graphics);
        // Dashed connectors first, then numbered badges so numbers stay readable.
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            if (guesses[i] == null) {
                continue;
            }
            double gx = mapWidget.worldToScreenX(guesses[i].x());
            double gy = mapWidget.worldToScreenY(guesses[i].z());
            double ax = mapWidget.worldToScreenX(locations[i].answer().x());
            double ay = mapWidget.worldToScreenY(locations[i].answer().z());
            MapMarkers.drawDashedLine(graphics, gx, gy, ax, ay, 1.0, Theme.CONNECTOR, 1.8);
        }
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            double ax = mapWidget.worldToScreenX(locations[i].answer().x());
            double ay = mapWidget.worldToScreenY(locations[i].answer().z());
            MapMarkers.drawNumberBadge(graphics, font, ax, ay, badgeRadius, Theme.ACCENT, String.valueOf(i + 1), 1.0);
            if (guesses[i] != null) {
                double gx = mapWidget.worldToScreenX(guesses[i].x());
                double gy = mapWidget.worldToScreenY(guesses[i].z());
                MapMarkers.drawNumberBadge(graphics, font, gx, gy, badgeRadius - 0.5, Theme.GUESS, String.valueOf(i + 1), 1.0);
            }
        }
        mapWidget.end(graphics);

        // Legend tag on the map.
        drawLegend(graphics, mapX + 6, mapY + mapH - 19);

        // ---- breakdown panel ----
        Theme.roundedRect(graphics, sideX, sideY, sideW, sideH, 10, 0x99101730);
        Theme.roundedOutline(graphics, sideX, sideY, sideW, sideH, 10, Theme.withAlpha(0xFFFFFFFF, 0.14));
        int sp = compact ? 8 : 12;
        int tx = sideX + sp;
        int tw = sideW - sp * 2;
        int ty = sideY + sp;
        graphics.drawString(font, "ROUND BREAKDOWN", tx, ty, Theme.ACCENT, true);
        ty += compact ? 14 : 17;

        int total = GeoSession.totalScore();
        String[] distances = new String[GeoSession.roundCount()];
        String[] points = new String[GeoSession.roundCount()];
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            if (guesses[i] == null) {
                distances[i] = "No guess";
                points[i] = "0";
            } else {
                distances[i] = String.format("%.0f blocks", guesses[i].distance());
                points[i] = String.format("%,d", guesses[i].score());
            }
        }

        int buttonH = compact ? 28 : 34;
        int buttonY = sideY + sideH - sp - buttonH;
        int totalH = compact ? 24 : 28;
        int totalY = buttonY - (compact ? 6 : 8) - totalH;
        int rowsTop = ty;
        int rowsBottom = totalY - 4;
        int count = Math.max(1, GeoSession.roundCount());
        int rowH = Math.max(14, (rowsBottom - rowsTop) / count);

        for (int i = 0; i < GeoSession.roundCount(); i++) {
            int rowY = rowsTop + i * rowH;
            int midY = rowY + (rowH - 9) / 2;
            MapMarkers.drawNumberBadge(graphics, font, tx + 6, rowY + rowH / 2.0, 5.5, Theme.ACCENT, String.valueOf(i + 1), 1.0);
            graphics.drawString(font, distances[i], tx + 17, midY,
                    guesses[i] == null ? Theme.DANGER : Theme.MUTED, false);
            String pts = points[i];
            graphics.drawString(font, pts, tx + tw - font.width(pts), midY, guesses[i] == null ? Theme.MUTED : Theme.TEXT, true);
            if (i < GeoSession.roundCount() - 1) {
                graphics.fill(tx, rowY + rowH - 1, tx + tw, rowY + rowH, 0x16FFFFFF);
            }
        }

        Theme.roundedRect(graphics, tx, totalY, tw, totalH, 8, 0x80070A18);
        Theme.roundedOutline(graphics, tx, totalY, tw, totalH, 8, Theme.withAlpha(0xFFFFFFFF, 0.12));
        int totalTextY = totalY + (totalH - 9) / 2 + 1;
        graphics.drawString(font, "TOTAL", tx + 7, totalTextY, Theme.ACCENT, true);
        String totalText = String.format("%,d / %,d", total, Scoring.ROUNDS * Scoring.MAX_ROUND_SCORE);
        graphics.drawString(font, totalText, tx + tw - 7 - font.width(totalText), totalTextY, Theme.TEXT, true);

        playAgainButton.bounds(tx, buttonY, tw, buttonH);
        playAgainButton.setEnabled(true);
        playAgainButton.render(graphics, font, Theme.mouseX(), Theme.mouseY());

        ScreenFade.render(graphics, w, h);
    }

    private void drawLegend(GuiGraphics g, int x, int y) {
        String gLabel = "Guesses";
        String aLabel = "Real spots";
        int dots = 8;
        int w1 = dots + 4 + font.width(gLabel);
        int w2 = dots + 4 + font.width(aLabel);
        int totalW = 8 + w1 + 10 + w2 + 8;
        Theme.roundedRect(g, x, y, totalW, 14, 7, Theme.TAG_BG);
        Theme.roundedOutline(g, x, y, totalW, 14, 7, Theme.withAlpha(0xFFFFFFFF, 0.16));
        int cx = x + 8;
        Theme.fillCircle(g, cx + 2, y + 7, 2, Theme.GUESS);
        g.drawString(font, gLabel, cx + dots, y + 3, Theme.TEXT, false);
        cx += w1 + 10;
        Theme.fillCircle(g, cx + 2, y + 7, 2, Theme.ACCENT);
        g.drawString(font, aLabel, cx + dots, y + 3, Theme.TEXT, false);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mapWidget != null && mapWidget.zoomAt(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (playAgainButton.click(event.x(), event.y())) {
            return true;
        }
        if (event.button() == MOUSE_LEFT && mapWidget != null && mapWidget.inside(event.x(), event.y())) {
            dragging = true;
            dragLastX = event.x();
            dragLastY = event.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging && event.button() == MOUSE_LEFT && mapWidget != null) {
            mapWidget.panByPixels(event.x() - dragLastX, event.y() - dragLastY);
            dragLastX = event.x();
            dragLastY = event.y();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && event.button() == MOUSE_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == KEY_SPACE || key == KEY_ENTER || key == KEY_KP_ENTER) {
            if (playAgainButton.trigger()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
