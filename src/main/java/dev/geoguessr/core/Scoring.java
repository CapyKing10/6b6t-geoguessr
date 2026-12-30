package dev.geoguessr.core;

/** Pure game constants and scoring rules shared by the mod, tests and tools. */
public final class Scoring {
    public static final int ROUNDS = 5;
    public static final int ROUND_SECONDS = 90;
    public static final int WALK_LIMIT = 100;
    public static final int MAX_ROUND_SCORE = 5000;
    public static final double REFERENCE_MAP_WIDTH = 10000.0;
    public static final double REFERENCE_SCALE = 3000.0;

    private Scoring() {
    }

    /** Score decay constant S for a map of the given width in blocks. */
    public static double scale(double mapWidth) {
        if (!(mapWidth > 0.0) || Double.isNaN(mapWidth) || Double.isInfinite(mapWidth)) {
            throw new IllegalArgumentException("mapWidth must be positive and finite: " + mapWidth);
        }
        return REFERENCE_SCALE * mapWidth / REFERENCE_MAP_WIDTH;
    }

    /** Horizontal distance between two guess/answer points. */
    public static double distance(double x1, double z1, double x2, double z2) {
        return Math.hypot(x1 - x2, z1 - z2);
    }

    /** round(5000 * exp(-distance / S)), clamped to 0..5000. */
    public static int roundScore(double distance, double mapWidth) {
        if (Double.isNaN(distance)) {
            throw new IllegalArgumentException("distance must not be NaN");
        }
        double s = scale(mapWidth);
        double raw = MAX_ROUND_SCORE * Math.exp(-Math.max(0.0, distance) / s);
        if (!(raw > 0.0)) {
            return 0;
        }
        long rounded = Math.round(raw);
        return (int) Math.max(0L, Math.min(MAX_ROUND_SCORE, rounded));
    }
}
