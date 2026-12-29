package dev.geoguessr.tools.cutter;

import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.WorldLayout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Lazy access to all region files of an overworld. */
final class WorldSource {
    private static final Pattern REGION_FILE = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    private final WorldLayout layout;
    private final Map<Long, Path> regionPaths = new HashMap<>();
    private final Map<Long, RegionFile> regions = new HashMap<>();

    WorldSource(WorldLayout layout) throws IOException {
        this.layout = layout;
        Path regionDir = layout.regionDir();
        if (!Files.isDirectory(regionDir)) {
            throw new IOException("No region directory: " + regionDir);
        }
        try (Stream<Path> files = Files.list(regionDir)) {
            for (Path path : files.toList()) {
                Matcher matcher = REGION_FILE.matcher(path.getFileName().toString());
                if (matcher.matches()) {
                    int rx = Integer.parseInt(matcher.group(1));
                    int rz = Integer.parseInt(matcher.group(2));
                    regionPaths.put(RegionFile.key(rx, rz), path);
                }
            }
        }
    }

    WorldLayout layout() { return layout; }

    RegionFile region(int rx, int rz) throws IOException {
        long key = RegionFile.key(rx, rz);
        RegionFile region = regions.get(key);
        if (region == null) {
            Path path = regionPaths.get(key);
            if (path == null) {
                return null;
            }
            region = RegionFile.read(path);
            regions.put(key, region);
        }
        return region;
    }

    List<int[]> regionCoords() {
        List<int[]> coords = new ArrayList<>();
        for (long key : regionPaths.keySet()) {
            coords.add(new int[]{RegionFile.keyX(key), RegionFile.keyZ(key)});
        }
        coords.sort((a, b) -> a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[0], b[0]));
        return coords;
    }

    CompoundTag readChunk(int chunkX, int chunkZ) throws IOException {
        RegionFile region = region(Math.floorDiv(chunkX, 32), Math.floorDiv(chunkZ, 32));
        if (region == null) {
            return null;
        }
        return region.readNbt(chunkX & 31, chunkZ & 31);
    }

    boolean hasChunk(int chunkX, int chunkZ) throws IOException {
        RegionFile region = region(Math.floorDiv(chunkX, 32), Math.floorDiv(chunkZ, 32));
        return region != null && region.chunks().containsKey(RegionFile.index(chunkX & 31, chunkZ & 31));
    }
}
