package dev.geoguessr.client.screen;

import dev.geoguessr.client.GeoHud;
import dev.geoguessr.client.MapTexture;
import dev.geoguessr.client.ui.MapMarkers;
import dev.geoguessr.client.ui.MapWidget;
import dev.geoguessr.client.ui.PillButton;
import dev.geoguessr.client.ui.Theme;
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
 * Full-screen guess map. It expands smoothly out of the HUD minimap, supports
 * cursor-centered zoom, drag panning, click-to-place pin, a big GUESS pill
 * (greyed until a pin exists), and Space/Enter to confirm. The server timer
 * keeps running while this screen is open and auto-submits a placed pin.
 */
public final class GuessMapScreen extends Screen {
    private static final double EXPAND_SECONDS = 0.26;
    private static final int MOUSE_LEFT = 0;
    private static final int KEY_SPACE = 32;
    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;
    private static final int KEY_ESCAPE = 256;
    private static final int KEY_M = 77;

    private final PackManifest.MapInfo map;
    private final MapWidget mapWidget;
    private final PillButton guessButton;
    private final long openNanos;

    private boolean expanded;
    private boolean finished;
    private Double pinX;
    private Double pinZ;
    private boolean dragging;
    private boolean dragMoved;
    private double dragStartX;
    private double dragStartY;
    private double dragLastX;
    private double dragLastY;

    public GuessMapScreen() {
        super(Component.literal("Place your guess"));
        this.map = GeoSession.manifest().map();
        this.mapWidget = new MapWidget(map);
        this.mapWidget.setZoomLimits(1.0, 8.0);
        this.mapWidget.resetView(1.0);
        this.guessButton = new PillButton("GUESS", true, this::confirmGuess);
        this.guessButton.setEnabled(false);
        this.openNanos = System.nanoTime();
        MapTexture.ensureLoaded();
    }

    private void placePin(double worldX, double worldZ) {
        pinX = Theme.clamp(worldX, map.x1(), map.x2());
        pinZ = Theme.clamp(worldZ, map.z1(), map.z2());
        Theme.playPin();
    }

    private void confirmGuess() {
        if (finished || pinX == null || pinZ == null) {
            return;
        }
        GeoGameServer state = GeoSession.currentState(Minecraft.getInstance());
        boolean timeUp = state == null || state.phase() != GeoGameServer.Phase.PLAYING;
        finished = true;
        GeoSession.submitGuessAndShowResult(pinX, pinZ, timeUp);
    }

    /** Called by GeoSession when the server timer hits 0 while this screen is open. */
    public void handleTimeUp() {
        if (finished) {
            return;
        }
        finished = true;
        GeoSession.submitGuessAndShowResult(pinX, pinZ, true);
    }

    // ---- automated-test hooks (same code paths as clicks / keys) ----

    public void selftestPlacePin(double worldX, double worldZ) {
        placePin(worldX, worldZ);
    }

    public void selftestConfirm() {
        confirmGuess();
    }

    public void selftestZoomAndPan(double scroll, double panX, double panY) {
        if (!expanded) {
            return;
        }
        mapWidget.zoomAt(mapWidget.x() + mapWidget.width() / 2.0, mapWidget.y() + mapWidget.height() / 2.0, scroll);
        mapWidget.panByPixels(panX, panY);
    }

    public double zoom() { return mapWidget.zoom(); }
    public double centerX() { return mapWidget.centerX(); }
    public double centerZ() { return mapWidget.centerZ(); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int w = this.width;
        int h = this.height;
        boolean compact = Theme.isCompact(w, h);
        double elapsed = (System.nanoTime() - openNanos) / 1_000_000_000.0;
        double p = Theme.easeOutCubic(Theme.phase(elapsed, 0.0, EXPAND_SECONDS));
        boolean nowExpanded = p >= 1.0;

        int margin = compact ? 8 : 16;
        int cardX = margin;
        int cardY = margin;
        int cardW = w - margin * 2;
        int cardH = h - margin * 2;
        int pad = compact ? 8 : 12;
        int innerX = cardX + pad;
        int innerY = cardY + pad;
        int innerW = cardW - pad * 2;
        int innerH = cardH - pad * 2;
        int headerH = compact ? 18 : 24;
        int headerGap = compact ? 6 : 10;
        int contentY = innerY + headerH + headerGap;
        int contentH = Math.max(60, innerH - headerH - headerGap);
        int sideGap = compact ? 8 : 12;
        int mapSize = Math.max(84, Math.min((int) Math.round((innerW - sideGap) * (compact ? 0.56 : 0.60)), contentH));
        int mapX = innerX;
        int mapY = contentY;
        int sideX = mapX + mapSize + sideGap;
        int sideY = contentY;
        int sideW = Math.max(80, innerX + innerW - sideX);
        int sideH = contentH;

        // ---- background + panel fade in as the minimap grows ----
        boolean animating = !expanded;
        if (animating) {
            double bgAlpha = 0.25 + 0.75 * p;
            graphics.fillGradient(0, 0, w, h, Theme.withAlpha(Theme.BG_TOP, bgAlpha), Theme.withAlpha(Theme.BG_BOTTOM, bgAlpha));
            int[] start = GeoHud.minimapRect(w, h);
            int ix = (int) Math.round(start[0] + (mapX - start[0]) * p);
            int iy = (int) Math.round(start[1] + (mapY - start[1]) * p);
            int isize = (int) Math.round(start[2] + (mapSize - start[2]) * p);
            mapWidget.layout(ix, iy, isize, isize);
            mapWidget.resetView(1.0);
            mapWidget.begin(graphics);
            mapWidget.end(graphics);
            if (!nowExpanded) {
                return;
            }
            // Expansion just completed this frame: fall through to draw the full screen.
            expanded = true;
            mapWidget.layout(mapX, mapY, mapSize, mapSize);
            mapWidget.resetView(1.0);
        } else {
            Theme.background(graphics, w, h);
            mapWidget.layout(mapX, mapY, mapSize, mapSize);
        }
        Theme.panel(graphics, cardX, cardY, cardW, cardH, 14);

        // ---- header ----
        int headerTextY = innerY + (headerH - 9) / 2 + 1;
        Theme.roundedRect(graphics, innerX, innerY + (headerH - 11) / 2, 4, 11, 2, Theme.ACCENT);
        graphics.drawString(font, "PLACE YOUR GUESS", innerX + 10, headerTextY, Theme.TEXT, true);

        GeoGameServer state = GeoSession.currentState(Minecraft.getInstance());
        String roundText = "ROUND " + (GeoSession.roundIndex() + 1) + " / " + GeoSession.roundCount();
        int seconds = state == null ? 0 : state.secondsRemaining();
        boolean urgent = state != null && state.ticksRemaining() <= 200;
        double pulse = 0.5 + 0.5 * Math.sin((System.nanoTime() / 1_000_000_000.0) * Math.PI * 2.0 * 2.2);
        String timeText = state == null ? "-" : String.format("%d:%02d", seconds / 60, seconds % 60);
        int timerW = compact ? 52 : 60;
        int timerH = headerH - 2;
        int timerX = innerX + innerW - timerW;
        int timerY = innerY;
        int timerColor = urgent ? Theme.lerpColor(0xFFFF7C88, 0xFFFFFFFF, 0.25 + 0.55 * pulse) : 0xFFFFFFFF;
        int timerBg = urgent ? Theme.lerpColor(0xFF3B0D1A, 0xFF7A1526, pulse) : 0xB3101730;
        int timerBorder = urgent ? Theme.withAlpha(0xFFFF9AA3, 0.55 + 0.40 * pulse) : Theme.withAlpha(0xFFFFFFFF, 0.22);
        Theme.roundedRect(graphics, timerX, timerY, timerW, timerH, timerH / 2, timerBg);
        Theme.roundedOutline(graphics, timerX, timerY, timerW, timerH, timerH / 2, timerBorder);
        graphics.drawCenteredString(font, timeText, timerX + timerW / 2, timerY + (timerH - 9) / 2 + 1, timerColor);
        graphics.drawString(font, roundText, timerX - 8 - font.width(roundText), headerTextY, Theme.MUTED, true);

        // ---- map + pin ----
        mapWidget.begin(graphics);
        if (pinX != null && pinZ != null) {
            double markerScale = Theme.clamp(Math.min(mapSize, mapSize) / 200.0, 0.8, 1.15);
            MapMarkers.drawPin(graphics, mapWidget.worldToScreenX(pinX), mapWidget.worldToScreenY(pinZ),
                    markerScale, 1.0, Theme.GUESS);
        }
        mapWidget.end(graphics);

        // ---- sidebar: how-to, pin status, zoom, big GUESS pill ----
        Theme.roundedRect(graphics, sideX, sideY, sideW, sideH, 10, 0x99101730);
        Theme.roundedOutline(graphics, sideX, sideY, sideW, sideH, 10, Theme.withAlpha(0xFFFFFFFF, 0.14));
        int tx = sideX + 10;
        int ty = sideY + (compact ? 8 : 10);
        graphics.drawString(font, "HOW TO GUESS", tx, ty, Theme.ACCENT, true);
        ty += compact ? 14 : 16;
        String[][] help = {
                {"Scroll", "Zoom toward cursor"},
                {"Drag", "Pan the map"},
                {"Click", "Place your pin"},
                {"Space", "Confirm your guess"}
        };
        int keyCol = 0;
        for (String[] row : help) {
            keyCol = Math.max(keyCol, font.width(row[0]));
        }
        keyCol += 8;
        for (String[] row : help) {
            graphics.drawString(font, row[0], tx, ty, Theme.ACCENT, false);
            graphics.drawString(font, row[1], tx + keyCol, ty, Theme.MUTED, false);
            ty += 12;
        }
        ty += compact ? 4 : 6;
        int boxW = Math.max(40, sideW - 20);
        Theme.roundedRect(graphics, tx, ty, boxW, 22, 8, 0x80070A18);
        Theme.roundedOutline(graphics, tx, ty, boxW, 22, 8, Theme.withAlpha(0xFFFFFFFF, 0.12));
        graphics.drawString(font, "PIN", tx + 6, ty + 7, Theme.ACCENT, true);
        String pinText = pinX == null ? "Not placed" : String.format("%.0f, %.0f", pinX, pinZ);
        graphics.drawString(font, pinText, tx + 6 + font.width("PIN") + 6, ty + 7,
                pinX == null ? Theme.MUTED : Theme.TEXT, true);
        ty += 26;
        String zoomText = String.format("Zoom %.1fx", mapWidget.zoom());
        graphics.drawString(font, zoomText, tx + 2, ty, Theme.DIM, false);

        int buttonH = compact ? 30 : 38;
        int buttonW = Math.max(60, sideW - 20);
        int buttonX = sideX + 10;
        int buttonY = sideY + sideH - 10 - buttonH;
        guessButton.bounds(buttonX, buttonY, buttonW, buttonH);
        guessButton.setEnabled(pinX != null && !finished);
        guessButton.render(graphics, font, Theme.mouseX(), Theme.mouseY());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (expanded && !finished && mapWidget.zoomAt(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!expanded || finished) {
            return true;
        }
        if (guessButton.click(event.x(), event.y())) {
            return true;
        }
        if (event.button() == MOUSE_LEFT && mapWidget.inside(event.x(), event.y())) {
            dragging = true;
            dragMoved = false;
            dragStartX = event.x();
            dragStartY = event.y();
            dragLastX = event.x();
            dragLastY = event.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging && event.button() == MOUSE_LEFT && expanded) {
            if (!dragMoved && Math.hypot(event.x() - dragStartX, event.y() - dragStartY) > 3.0) {
                dragMoved = true;
            }
            if (dragMoved) {
                mapWidget.panByPixels(event.x() - dragLastX, event.y() - dragLastY);
            }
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
            if (!dragMoved && expanded && !finished && mapWidget.inside(event.x(), event.y())) {
                double worldX = Theme.clamp(mapWidget.screenToWorldX(event.x()), map.x1(), map.x2());
                double worldZ = Theme.clamp(mapWidget.screenToWorldZ(event.y()), map.z1(), map.z2());
                placePin(worldX, worldZ);
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == KEY_M || key == KEY_ESCAPE) {
            if (!finished) {
                onClose();
            }
            return true;
        }
        if (key == KEY_SPACE || key == KEY_ENTER || key == KEY_KP_ENTER) {
            if (expanded && pinX != null && !finished) {
                return guessButton.trigger();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
