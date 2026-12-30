package dev.geoguessr.core;

/**
 * Pixel <-> block projection for the top-down guess map.
 *
 * Image row 0 is the minimum Z edge (north) and column 0 is the minimum X edge
 * (west), so north is up. Pixel (px, py) covers the world block rectangle
 * [x1 + px * blocksPerPixelX, x1 + (px + 1) * blocksPerPixelX) on X and the
 * analogous Z range. Continuous world coordinates map linearly onto pixel
 * coordinates, matching MapWidget in the mod.
 */
public record MapProjection(int x1, int z1, int x2, int z2, int widthPx, int heightPx) {
    public MapProjection {
        if (x2 <= x1 || z2 <= z1) {
            throw new IllegalArgumentException("Map bounds must be non-empty");
        }
        if (widthPx <= 0 || heightPx <= 0) {
            throw new IllegalArgumentException("Pixel dimensions must be positive");
        }
    }

    public double blocksPerPixelX() {
        return (x2 - x1) / (double) widthPx;
    }

    public double blocksPerPixelZ() {
        return (z2 - z1) / (double) heightPx;
    }

    public boolean northIsUp() {
        return true;
    }

    /** Continuous world X at a continuous pixel X (pixel edges at integers, centers at +0.5). */
    public double pixelToWorldX(double pixelX) {
        return x1 + pixelX * blocksPerPixelX();
    }

    public double pixelToWorldZ(double pixelY) {
        return z1 + pixelY * blocksPerPixelZ();
    }

    /** Continuous pixel X for a world X. */
    public double worldToPixelX(double worldX) {
        return (worldX - x1) / blocksPerPixelX();
    }

    public double worldToPixelZ(double worldZ) {
        return (worldZ - z1) / blocksPerPixelZ();
    }

    /** Block sampled at the center of a pixel column (single-sample rendering rule). */
    public int pixelCenterSampleBlockX(int px) {
        return (int) Math.floor(pixelToWorldX(px + 0.5));
    }

    public int pixelCenterSampleBlockZ(int py) {
        return (int) Math.floor(pixelToWorldZ(py + 0.5));
    }

    /** Block sampled at a fraction (0..1) across pixel column px; used for supersampling. */
    public int sampleBlockX(int px, double fraction) {
        return (int) Math.floor(pixelToWorldX(px + fraction));
    }

    public int sampleBlockZ(int py, double fraction) {
        return (int) Math.floor(pixelToWorldZ(py + fraction));
    }

    /** Pixel column containing a world block X inside [x1, x2). */
    public int blockToPixelX(int blockX) {
        return clampPixel((int) Math.floor((blockX - x1) / blocksPerPixelX()), widthPx);
    }

    public int blockToPixelZ(int blockZ) {
        return clampPixel((int) Math.floor((blockZ - z1) / blocksPerPixelZ()), heightPx);
    }

    private static int clampPixel(int value, int maxExclusive) {
        return Math.max(0, Math.min(maxExclusive - 1, value));
    }
}
