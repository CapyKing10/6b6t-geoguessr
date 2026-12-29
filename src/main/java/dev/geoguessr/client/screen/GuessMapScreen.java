package dev.geoguessr.client.screen;

import dev.geoguessr.client.MapTexture;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
import net.minecraft.client.Minecraft;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//? if >=26.4 {
/*import net.minecraft.client.gui.GuiPipeline;
*///?} else {
import net.minecraft.client.renderer.RenderPipelines;
//?}
import net.minecraft.network.chat.Component;

//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264
//~ if >=26.1 <26.4 'super.render(graphics, mouseX, mouseY, partialTick)' -> 'super.extractRenderState(graphics, mouseX, mouseY, partialTick)' as geo_super
//~ if >=26.4 'super.render(graphics, mouseX, mouseY, partialTick)' -> 'super.extractRenderState(graphics)' as geo_super264
//~ if >=26.1 'drawMarker(GuiGraphics' -> 'drawMarker(GuiGraphicsExtractor' as geo_marker
//~ if >=26.1 'drawString(' -> 'text(' as geo_text
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext

/**
 * Full-screen guess map: scroll to zoom, drag to pan, click to place a pin and
 * confirm. The integrated server keeps ticking while this screen is open, so
 * the timer is real: at 0 the placed pin is submitted automatically (or the
 * round scores 0 when no pin was placed).
 */
public final class GuessMapScreen extends Screen {
    private static final double MIN_ZOOM = 1.0;
    private static final double MAX_ZOOM = 8.0;
    // GLFW key codes (stable across Minecraft versions; avoids a direct LWJGL import on 26.4+).
    private static final int MOUSE_LEFT = 0;
    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;
    private static final int KEY_M = 77;
    private static final int KEY_LEFT = 263;
    private static final int KEY_RIGHT = 262;
    private static final int KEY_UP = 265;
    private static final int KEY_DOWN = 264;
    private static final int KEY_A = 65;
    private static final int KEY_D = 68;
    private static final int KEY_W = 87;
    private static final int KEY_S = 83;

    private final PackManifest.MapInfo map;
    private double centerX;
    private double centerZ;
    private double zoom = 1.0;
    private Double pinX;
    private Double pinZ;
    private int viewX;
    private int viewY;
    private int viewSize;
    private Button confirmButton;
    private boolean dragging;
    private boolean dragMoved;
    private double dragLastX;
    private double dragLastY;
    private double dragStartX;
    private double dragStartY;
    private boolean finished;

    public GuessMapScreen() {
        super(Component.literal("Place your guess"));
        this.map = GeoSession.manifest().map();
        this.centerX = (map.x1() + map.x2()) / 2.0;
        this.centerZ = (map.z1() + map.z2()) / 2.0;
        MapTexture.ensureLoaded();
    }

    @Override
    protected void init() {
        // Two header lines (title + timer), then the map, confirm button and two footer lines.
        this.viewSize = Math.max(100, Math.min(this.width - 24, this.height - 94));
        this.viewX = (this.width - viewSize) / 2;
        this.viewY = 32;
        this.confirmButton = Button.builder(Component.literal("Confirm guess"), button -> confirmGuess())
                .bounds(this.width / 2 - 100, viewY + viewSize + 6, 200, 20).build();
        this.confirmButton.active = pinX != null && !finished;
        addRenderableWidget(confirmButton);
        clampCenter();
    }

    private double pixelsPerBlock() {
        return (viewSize / (double) map.widthBlocks()) * zoom;
    }

    private double viewCenterX() { return viewX + viewSize / 2.0; }
    private double viewCenterY() { return viewY + viewSize / 2.0; }

    private double worldToScreenX(double worldX) {
        return viewCenterX() + (worldX - centerX) * pixelsPerBlock();
    }

    private double worldToScreenY(double worldZ) {
        return viewCenterY() + (worldZ - centerZ) * pixelsPerBlock();
    }

    private double screenToWorldX(double screenX) {
        return centerX + (screenX - viewCenterX()) / pixelsPerBlock();
    }

    private double screenToWorldZ(double screenY) {
        return centerZ + (screenY - viewCenterY()) / pixelsPerBlock();
    }

    private boolean insideViewport(double x, double y) {
        return x >= viewX && x < viewX + viewSize && y >= viewY && y < viewY + viewSize;
    }

    private void clampCenter() {
        double halfW = viewSize / (2.0 * pixelsPerBlock());
        double halfH = viewSize / (2.0 * pixelsPerBlock());
        double mapCenterX = (map.x1() + map.x2()) / 2.0;
        double mapCenterZ = (map.z1() + map.z2()) / 2.0;
        double mapHalfW = map.widthBlocks() / 2.0;
        double mapHalfD = map.depthBlocks() / 2.0;
        if (halfW >= mapHalfW) {
            centerX = mapCenterX;
        } else {
            centerX = Math.max(map.x1() + halfW, Math.min(map.x2() - halfW, centerX));
        }
        if (halfH >= mapHalfD) {
            centerZ = mapCenterZ;
        } else {
            centerZ = Math.max(map.z1() + halfH, Math.min(map.z2() - halfH, centerZ));
        }
    }

    private void panByPixels(double dx, double dy) {
        double ppb = pixelsPerBlock();
        centerX -= dx / ppb;
        centerZ -= dy / ppb;
        clampCenter();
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

    /** Automated-test hook: set a pin exactly as a map click would, without confirming. */
    public void selftestPlacePin(double worldX, double worldZ) {
        pinX = Math.max(map.x1(), Math.min(map.x2(), worldX));
        pinZ = Math.max(map.z1(), Math.min(map.z2(), worldZ));
        if (confirmButton != null) {
            confirmButton.active = true;
        }
    }

    /** Automated-test hook: same action as pressing Enter / clicking "Confirm guess". */
    public void selftestConfirm() {
        confirmGuess();
    }

    public double zoom() { return zoom; }
    public double centerX() { return centerX; }
    public double centerZ() { return centerZ; }

    /** Automated-test hook: exercise zoom/pan math without OS mouse input. */
    public void selftestZoomAndPan(double scroll, double panX, double panY) {
        mouseScrolled(viewCenterX(), viewCenterY(), 0.0, scroll);
        panByPixels(panX, panY);
    }

    /** Called by GeoSession when the server timer hits 0 while this screen is open. */
    public void handleTimeUp() {
        if (finished) {
            return;
        }
        finished = true;
        GeoSession.submitGuessAndShowResult(pinX, pinZ, true);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (insideViewport(mouseX, mouseY) && scrollY != 0.0) {
            double worldX = screenToWorldX(mouseX);
            double worldZ = screenToWorldZ(mouseY);
            zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * Math.pow(1.25, scrollY)));
            double ppb = pixelsPerBlock();
            centerX = worldX - (mouseX - viewCenterX()) / ppb;
            centerZ = worldZ - (mouseY - viewCenterY()) / ppb;
            clampCenter();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() == MOUSE_LEFT && insideViewport(event.x(), event.y())) {
            dragging = true;
            dragMoved = false;
            dragLastX = event.x();
            dragLastY = event.y();
            dragStartX = event.x();
            dragStartY = event.y();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging && event.button() == MOUSE_LEFT) {
            if (!dragMoved && Math.hypot(event.x() - dragStartX, event.y() - dragStartY) > 3.0) {
                dragMoved = true;
            }
            if (dragMoved) {
                panByPixels(event.x() - dragLastX, event.y() - dragLastY);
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
            if (!dragMoved && insideViewport(event.x(), event.y())) {
                pinX = Math.max(map.x1(), Math.min(map.x2(), screenToWorldX(event.x())));
                pinZ = Math.max(map.z1(), Math.min(map.z2(), screenToWorldZ(event.y())));
                if (confirmButton != null) {
                    confirmButton.active = !finished;
                }
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == KEY_ENTER || key == KEY_KP_ENTER) {
            confirmGuess();
            return true;
        }
        if (key == KEY_M) {
            onClose();
            return true;
        }
        double step = 40.0;
        if (key == KEY_LEFT || key == KEY_A) {
            panByPixels(step, 0);
            return true;
        }
        if (key == KEY_RIGHT || key == KEY_D) {
            panByPixels(-step, 0);
            return true;
        }
        if (key == KEY_UP || key == KEY_W) {
            panByPixels(0, step);
            return true;
        }
        if (key == KEY_DOWN || key == KEY_S) {
            panByPixels(0, -step);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xC0101010);
        graphics.fill(viewX - 2, viewY - 2, viewX + viewSize + 2, viewY + viewSize + 2, 0xFF303040);

        // Map image clipped to the viewport.
        graphics.enableScissor(viewX, viewY, viewX + viewSize, viewY + viewSize);
        graphics.fill(viewX, viewY, viewX + viewSize, viewY + viewSize, 0xFF101014);
        if (MapTexture.isLoaded()) {
            int mapLeft = (int) Math.round(worldToScreenX(map.x1()));
            int mapTop = (int) Math.round(worldToScreenY(map.z1()));
            int mapW = (int) Math.round(map.widthBlocks() * pixelsPerBlock());
            int mapH = (int) Math.round(map.depthBlocks() * pixelsPerBlock());
            //? if >=26.4 {
            /*graphics.blit(GuiPipeline.TEXTURED, MapTexture.id(), mapLeft, mapTop, 0.0f, 0.0f,
                    mapW, mapH, MapTexture.width(), MapTexture.height(), MapTexture.width(), MapTexture.height());
            *///?} else {
            graphics.blit(RenderPipelines.GUI_TEXTURED, MapTexture.id(), mapLeft, mapTop, 0.0f, 0.0f,
                    mapW, mapH, MapTexture.width(), MapTexture.height(), MapTexture.width(), MapTexture.height());
            //?}
        }

        // Pin marker.
        if (pinX != null && pinZ != null) {
            int px = (int) Math.round(worldToScreenX(pinX));
            int py = (int) Math.round(worldToScreenY(pinZ));
            drawMarker(graphics, px, py);
        }
        graphics.disableScissor();

        // Header: two centered lines so title and timer never collide on narrow windows.
        graphics.drawString(font, title, (width - font.width(title)) / 2, 4, 0xFFFFFFFF, true);
        GeoGameServer state = GeoSession.currentState(Minecraft.getInstance());
        String timerText = "-";
        if (state != null) {
            int seconds = state.secondsRemaining();
            timerText = String.format("Round %d/%d   Time %d:%02d", state.roundIndex() + 1, GeoSession.roundCount(),
                    seconds / 60, seconds % 60);
        }
        graphics.drawString(font, timerText, (width - font.width(timerText)) / 2, 16, 0xFFFFFF80, true);

        // Footer: two centered lines (pin/zoom, then controls).
        int footerY = viewY + viewSize + 30;
        String pinText = pinX == null ? "Click the map to place a pin" : String.format("Pin at (%.1f, %.1f)", pinX, pinZ);
        String lineOne = String.format("%s   |   Zoom %.1fx", pinText, zoom);
        graphics.drawString(font, lineOne, (width - font.width(lineOne)) / 2, footerY, 0xFFDDDDDD, true);
        String lineTwo = "Scroll: zoom   Drag: pan   Enter: confirm   Esc/M: close";
        graphics.drawString(font, lineTwo, (width - font.width(lineTwo)) / 2, footerY + 12, 0xFFAAAAAA, true);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static void drawMarker(GuiGraphics graphics, int px, int py) {
        graphics.fill(px - 4, py - 4, px + 4, py + 4, 0xFFFFFFFF);
        graphics.fill(px - 3, py - 3, px + 3, py + 3, 0xFFE02020);
        graphics.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
