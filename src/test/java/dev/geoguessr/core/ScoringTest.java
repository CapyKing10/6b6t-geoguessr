package dev.geoguessr.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoringTest {
    @Test
    void perfectGuessScoresMaximum() {
        assertEquals(5000, Scoring.roundScore(0, 2000));
        assertEquals(5000, Scoring.roundScore(0, 10000));
        assertEquals(5000, Scoring.roundScore(0, 29999984));
    }

    @Test
    void scaleIs3000AtReferenceWidthAndScalesLinearly() {
        assertEquals(3000.0, Scoring.scale(10000), 1e-9);
        assertEquals(600.0, Scoring.scale(2000), 1e-9);
        assertEquals(1500.0, Scoring.scale(5000), 1e-9);
        assertEquals(6144.0, Scoring.scale(20480), 1e-9);
    }

    @Test
    void formulaMatchesReferenceExample() {
        // 5000 * exp(-1) = 1839.397...
        assertEquals(1839, Scoring.roundScore(3000, 10000));
        assertEquals(1839, Scoring.roundScore(600, 2000));
        assertEquals(1839, Scoring.roundScore(1500, 5000));
        assertEquals(3033, Scoring.roundScore(1500, 10000));
        // Real 20480-wide map: 10,000 blocks away still earns ~982 points.
        assertEquals(982, Scoring.roundScore(10000, 20480));
    }

    @Test
    void sameDistanceScoresLessOnSmallerMaps() {
        assertTrue(Scoring.roundScore(500, 2000) < Scoring.roundScore(500, 10000));
    }

    @Test
    void negativeDistanceTreatedAsZeroAndFarDistanceClampsToZero() {
        assertEquals(5000, Scoring.roundScore(-25, 2000));
        assertEquals(0, Scoring.roundScore(1_000_000, 2000));
        assertEquals(0, Scoring.roundScore(500, 1));
    }

    @Test
    void horizontalDistanceIgnoresHeight() {
        assertEquals(5.0, Scoring.distance(0, 0, 3, 4), 1e-9);
        assertEquals(5.0, Scoring.distance(100, -50, 103, -46), 1e-9);
    }

    @Test
    void rejectsInvalidMapWidth() {
        assertThrows(IllegalArgumentException.class, () -> Scoring.scale(0));
        assertThrows(IllegalArgumentException.class, () -> Scoring.scale(-1));
        assertThrows(IllegalArgumentException.class, () -> Scoring.scale(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> Scoring.roundScore(Double.NaN, 2000));
    }
}
