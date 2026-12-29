package dev.geoguessr.core.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Abstracts the pre-26.1 world folder layout and the 26.1+ layout.
 *
 * Legacy:  <root>/level.dat, <root>/region, <root>/entities, <root>/poi, ...
 * Modern:  <root>/level.dat, <root>/dimensions/minecraft/overworld/{region,entities,poi}
 */
public record WorldLayout(Path root, boolean modern) {
    public static final String OVERWORLD_RELATIVE = "dimensions/minecraft/overworld";

    public static WorldLayout detect(Path root) throws IOException {
        Path absolute = root.toAbsolutePath().normalize();
        Path modernOverworld = absolute.resolve(OVERWORLD_RELATIVE);
        if (Files.isDirectory(modernOverworld.resolve("region")) || Files.isDirectory(modernOverworld)) {
            return new WorldLayout(absolute, true);
        }
        if (Files.isDirectory(absolute.resolve("region")) || Files.isRegularFile(absolute.resolve("level.dat"))) {
            return new WorldLayout(absolute, false);
        }
        throw new IOException("Not a Java Edition world folder (no region directory or dimensions/minecraft/overworld): " + root);
    }

    /** A fresh output world root using the same layout generation as the given input. */
    public static WorldLayout create(Path root, boolean modern) {
        return new WorldLayout(root.toAbsolutePath().normalize(), modern);
    }

    public Path overworldDir() {
        return modern ? root.resolve(OVERWORLD_RELATIVE) : root;
    }

    public Path regionDir() { return overworldDir().resolve("region"); }
    public Path entitiesDir() { return overworldDir().resolve("entities"); }
    public Path poiDir() { return overworldDir().resolve("poi"); }
    public Path dataDir() {
        return modern ? root.resolve("data") : overworldDir().resolve("data");
    }
    /** Directory holding per-player .dat files: legacy playerdata/, modern players/data/. */
    public Path playerDataDir() { return modern ? root.resolve("players/data") : root.resolve("playerdata"); }
    public Path levelDat() { return root.resolve("level.dat"); }
}
