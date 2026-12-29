package dev.geoguessr.client.ui;

import dev.geoguessr.client.MapTexture;
import dev.geoguessr.game.PackManifest;
//? if >=26.4 {
/*import net.minecraft.client.gui.GuiPipeline;
*///?} else {
import net.minecraft.client.renderer.RenderPipelines;
//?}
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g

/**
 * Reusable map viewport: renders the pack map clipped to a rounded frame and
 * exposes world<->screen transforms plus zoom/pan helpers. Between
 * {@link #begin} and {@link #end} the caller can draw pins, flags and lines in
 * world coordinates, clipped to the viewport.
 */
public final class MapWidget {
    private static final int FRAME_RADIUS = 9;

    private final PackManifest.MapInfo map;
    private int x;
    private int y;
    private int width;
    private int height;
    private double centerX;
    private double centerZ;
    private double zoom = 1.0;
    private double minZoom = 1.0;
    private double maxZoom = 6.0;

    public MapWidget(PackManifest.MapInfo map) {
        this.map = map;
        this.centerX = (map.x1() + map.x2()) / 2.0;
        this.centerZ = (map.z1() + map.z2()) / 2.0;
    }

    public PackManifest.MapInfo map() { return map; }
    public int x() { return x; }
    public int y() { return y; }
    public int width() { return width; }
    public int height() { return height; }
    public double centerX() { return centerX; }
    public double centerZ() { return centerZ; }
    public double zoom() { return zoom; }
    public double minZoom() { return minZoom; }
    public double maxZoom() { return maxZoom; }

    public void layout(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        clampCenter();
    }

    public void setZoomLimits(double minZoom, double maxZoom) {
        this.minZoom = Math.max(0.1, minZoom);
        this.maxZoom = Math.max(this.minZoom, maxZoom);
        setView(centerX, centerZ, zoom);
    }

    public boolean inside(double mx, double my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    /** Pixels per block at zoom 1 (whole map fits inside the viewport). */
    public double baseScale() {
        return Math.min(width / (double) map.widthBlocks(), height / (double) map.depthBlocks());
    }

    public double scale() {
        return baseScale() * zoom;
    }

    public double worldToScreenX(double worldX) {
        return x + width / 2.0 + (worldX - centerX) * scale();
    }

    public double worldToScreenY(double worldZ) {
        return y + height / 2.0 + (worldZ - centerZ) * scale();
    }

    public double screenToWorldX(double screenX) {
        return centerX + (screenX - (x + width / 2.0)) / scale();
    }

    public double screenToWorldZ(double screenY) {
        return centerZ + (screenY - (y + height / 2.0)) / scale();
    }

    public void resetView(double newZoom) {
        this.zoom = Theme.clamp(newZoom, minZoom, maxZoom);
        this.centerX = (map.x1() + map.x2()) / 2.0;
        this.centerZ = (map.z1() + map.z2()) / 2.0;
        clampCenter();
    }

    public void setView(double newCenterX, double newCenterZ, double newZoom) {
        this.zoom = Theme.clamp(newZoom, minZoom, maxZoom);
        this.centerX = newCenterX;
        this.centerZ = newCenterZ;
        clampCenter();
    }

    public void clampCenter() {
        double s = scale();
        if (s <= 0.0) {
            return;
        }
        double mapCenterX = (map.x1() + map.x2()) / 2.0;
        double mapCenterZ = (map.z1() + map.z2()) / 2.0;
        double halfViewX = width / (2.0 * s);
        double halfViewZ = height / (2.0 * s);
        double halfMapX = map.widthBlocks() / 2.0;
        double halfMapZ = map.depthBlocks() / 2.0;
        if (halfViewX >= halfMapX) {
            centerX = mapCenterX;
        } else {
            centerX = Theme.clamp(centerX, map.x1() + halfViewX, map.x2() - halfViewX);
        }
        if (halfViewZ >= halfMapZ) {
            centerZ = mapCenterZ;
        } else {
            centerZ = Theme.clamp(centerZ, map.z1() + halfViewZ, map.z2() - halfViewZ);
        }
    }

    /**
     * Computes {centerX, centerZ, zoom} so the given world rectangle fits with
     * padding. Padding has a minimum in world units so close points do not zoom
     * in to street level.
     */
    public double[] viewForBounds(double minX, double minZ, double maxX, double maxZ,
                                  double paddingFraction, double minResultZoom, double maxResultZoom) {
        double spanX = Math.max(0.0, maxX - minX);
        double spanZ = Math.max(0.0, maxZ - minZ);
        double padX = Math.max(spanX * paddingFraction, map.widthBlocks() * 0.045);
        double padZ = Math.max(spanZ * paddingFraction, map.depthBlocks() * 0.045);
        double needX = spanX + 2.0 * padX;
        double needZ = spanZ + 2.0 * padZ;
        double s = baseScale();
        double fitZoom = Math.min(width / (s * needX), height / (s * needZ));
        fitZoom = Theme.clamp(fitZoom, Math.max(minZoom, minResultZoom), Math.min(maxZoom, maxResultZoom));
        return new double[]{(minX + maxX) / 2.0, (minZ + maxZ) / 2.0, fitZoom};
    }

    /** Scroll to zoom while keeping the world point under the cursor fixed. */
    public boolean zoomAt(double mouseX, double mouseY, double scrollY) {
        if (!inside(mouseX, mouseY) || scrollY == 0.0) {
            return false;
        }
        double worldX = screenToWorldX(mouseX);
        double worldZ = screenToWorldZ(mouseY);
        double newZoom = Theme.clamp(zoom * Math.pow(1.18, scrollY), minZoom, maxZoom);
        if (newZoom == zoom) {
            return false;
        }
        zoom = newZoom;
        double s = scale();
        centerX = worldX - (mouseX - (x + width / 2.0)) / s;
        centerZ = worldZ - (mouseY - (y + height / 2.0)) / s;
        clampCenter();
        return true;
    }

    public void panByPixels(double dx, double dy) {
        double s = scale();
        centerX -= dx / s;
        centerZ -= dy / s;
        clampCenter();
    }

    /** Draws the rounded frame + clipped map and keeps the scissor active for markers. */
    public void begin(GuiGraphics g) {
        clampCenter();
        Theme.roundedRect(g, x - 3, y - 3, width + 6, height + 6, FRAME_RADIUS + 3, Theme.MAP_FRAME);
        Theme.roundedOutline(g, x - 3, y - 3, width + 6, height + 6, FRAME_RADIUS + 3,
                Theme.withAlpha(0xFFFFFFFF, 0.18));
        g.enableScissor(x, y, x + width, y + height);
        g.fill(x, y, x + width, y + height, Theme.MAP_BG);
        if (MapTexture.isLoaded()) {
            int mapLeft = (int) Math.round(worldToScreenX(map.x1()));
            int mapTop = (int) Math.round(worldToScreenY(map.z1()));
            int mapW = (int) Math.round(map.widthBlocks() * scale());
            int mapH = (int) Math.round(map.depthBlocks() * scale());
            //? if >=26.4 {
            /*g.blit(GuiPipeline.TEXTURED, MapTexture.id(), mapLeft, mapTop, 0.0f, 0.0f,
                    mapW, mapH, MapTexture.width(), MapTexture.height(), MapTexture.width(), MapTexture.height());
            *///?} else {
            g.blit(RenderPipelines.GUI_TEXTURED, MapTexture.id(), mapLeft, mapTop, 0.0f, 0.0f,
                    mapW, mapH, MapTexture.width(), MapTexture.height(), MapTexture.width(), MapTexture.height());
            //?}
        }
    }

    /** Ends marker clipping, rounds the viewport corners and redraws the frame edge. */
    public void end(GuiGraphics g) {
        g.disableScissor();
        Theme.maskCorners(g, x, y, width, height, FRAME_RADIUS, Theme.MAP_FRAME);
        Theme.roundedOutline(g, x, y, width, height, FRAME_RADIUS, Theme.withAlpha(0xFFFFFFFF, 0.10));
    }
}
