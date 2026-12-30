package dev.geoguessr.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapProjectionTest {
    // Real 6b6t world bounds and final map resolution.
    private static final MapProjection REAL = new MapProjection(-10240, -10240, 10240, 10240, 1024, 1024);

    @Test
    void realMapCornersMapToCornerPixels() {
        // North-west corner block -> top-left pixel; top row = minimum Z (north).
        assertEquals(0, REAL.blockToPixelX(-10240));
        assertEquals(0, REAL.blockToPixelZ(-10240));
        // North-east corner block -> top-right pixel.
        assertEquals(1023, REAL.blockToPixelX(10239));
        assertEquals(0, REAL.blockToPixelZ(-10240));
        // South-west corner block -> bottom-left pixel.
        assertEquals(0, REAL.blockToPixelX(-10240));
        assertEquals(1023, REAL.blockToPixelZ(10239));
        // South-east corner block -> bottom-right pixel.
        assertEquals(1023, REAL.blockToPixelX(10239));
        assertEquals(1023, REAL.blockToPixelZ(10239));
        assertTrue(REAL.northIsUp());
    }

    @Test
    void originZeroZeroMapsToExpectedPixelBoundary() {
        // Each pixel covers 20 blocks. World (0,0) lies at the top-left corner of pixel (512,512).
        assertEquals(20.0, REAL.blocksPerPixelX(), 1e-12);
        assertEquals(512, REAL.blockToPixelX(0));
        assertEquals(512, REAL.blockToPixelZ(0));
        assertEquals(0.0, REAL.pixelToWorldX(512.0), 1e-12);
        assertEquals(0.0, REAL.pixelToWorldZ(512.0), 1e-12);
        assertEquals(512.0, REAL.worldToPixelX(0.0), 1e-12);
        assertEquals(512.0, REAL.worldToPixelZ(0.0), 1e-12);
        // Pixel 511 covers blocks -20..-1, pixel 512 covers 0..19.
        assertEquals(-10, REAL.pixelCenterSampleBlockX(511));
        assertEquals(10, REAL.pixelCenterSampleBlockX(512));
        assertEquals(-1, REAL.sampleBlockX(511, 0.999));
        assertEquals(0, REAL.sampleBlockX(512, 0.001));
    }

    @Test
    void pixelCentersAndBandBoundariesAreConsistent() {
        assertEquals(-10230, REAL.pixelCenterSampleBlockX(0));
        assertEquals(10230, REAL.pixelCenterSampleBlockX(1023));
        assertEquals(-10230, REAL.pixelCenterSampleBlockZ(0));
        assertEquals(10230, REAL.pixelCenterSampleBlockZ(1023));
        for (int px = 0; px < 1024; px++) {
            int block = REAL.pixelCenterSampleBlockX(px);
            assertEquals(px, REAL.blockToPixelX(block), "pixel round-trip at " + px);
            // Band bounds: first and last blocks covered by the pixel.
            assertEquals(px, REAL.blockToPixelX(REAL.sampleBlockX(px, 0.0)));
            assertEquals(px, REAL.blockToPixelX(REAL.sampleBlockX(px, 0.999999)));
        }
        // Supersample points stay inside the owning pixel band.
        for (int px = 0; px < 1024; px++) {
            for (double fraction : new double[]{0.25, 0.75}) {
                assertEquals(px, REAL.blockToPixelX(REAL.sampleBlockX(px, fraction)));
            }
        }
    }

    @Test
    void worksForNonSquareMapsAndRejectsInvalidBounds() {
        MapProjection wide = new MapProjection(0, 0, 1000, 500, 500, 250);
        assertEquals(125.0, wide.worldToPixelX(250.0), 1e-9);
        assertEquals(125.0, wide.worldToPixelZ(250.0), 1e-9);
        assertEquals(0, wide.blockToPixelZ(0));
        assertEquals(249, wide.blockToPixelZ(499));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MapProjection(0, 0, 0, 10, 10, 10));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MapProjection(0, 0, 10, 10, 0, 10));
    }
}
