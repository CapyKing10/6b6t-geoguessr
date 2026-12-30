package dev.geoguessr.tools.cutter;

import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.WorldLayout;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Access to an overworld's region files without caching whole multi-gigabyte
 * worlds in memory: headers are cached (4 KiB per region) and single chunks are
 * read by random access. Whole region files are only loaded on demand.
 */
final class WorldSource {
    private static final Pattern REGION_FILE = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    private final WorldLayout layout;
    private final Map<Long, Path> regionPaths = new HashMap<>();
    private final Map<Long, byte[]> headers = new HashMap<>();
    private int[] chunkBounds;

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

    Path regionPath(int rx, int rz) {
        return regionPaths.get(RegionFile.key(rx, rz));
    }

    List<int[]> regionCoords() {
        List<int[]> coords = new ArrayList<>(regionPaths.size());
        for (long key : regionPaths.keySet()) {
            coords.add(new int[]{RegionFile.keyX(key), RegionFile.keyZ(key)});
        }
        coords.sort((a, b) -> a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[0], b[0]));
        return coords;
    }

    /** Whole region file, loaded fresh on demand (caller should not keep many). */
    RegionFile loadRegion(int rx, int rz) throws IOException {
        Path path = regionPath(rx, rz);
        return path == null ? null : RegionFile.read(path);
    }

    private byte[] header(int rx, int rz) throws IOException {
        long key = RegionFile.key(rx, rz);
        if (headers.containsKey(key)) {
            return headers.get(key);
        }
        Path path = regionPaths.get(key);
        if (path == null) {
            return null;
        }
        byte[] header = new byte[4096];
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r")) {
            int read = raf.read(header);
            if (read < 0) {
                java.util.Arrays.fill(header, (byte) 0);
            }
        }
        headers.put(key, header);
        return header;
    }

    private int location(int rx, int rz, int index) throws IOException {
        byte[] header = header(rx, rz);
        if (header == null) {
            return 0;
        }
        return ByteBuffer.wrap(header, (index & 1023) * 4, 4).getInt();
    }

    boolean hasChunk(int chunkX, int chunkZ) throws IOException {
        int rx = Math.floorDiv(chunkX, 32);
        int rz = Math.floorDiv(chunkZ, 32);
        return location(rx, rz, RegionFile.index(chunkX & 31, chunkZ & 31)) != 0;
    }

    /** Overall generated chunk bounding box {minChunkX, maxChunkX, minChunkZ, maxChunkZ}. */
    int[] chunkBounds() throws IOException {
        if (chunkBounds != null) {
            return chunkBounds;
        }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] rc : regionCoords()) {
            int rx = rc[0], rz = rc[1];
            byte[] header = header(rx, rz);
            if (header == null) {
                continue;
            }
            for (int i = 0; i < 1024; i++) {
                if (ByteBuffer.wrap(header, i * 4, 4).getInt() == 0) {
                    continue;
                }
                int cx = rx * 32 + (i & 31);
                int cz = rz * 32 + (i >> 5);
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cz < minZ) minZ = cz;
                if (cz > maxZ) maxZ = cz;
            }
        }
        if (minX == Integer.MAX_VALUE) {
            throw new IOException("World has no generated chunks");
        }
        chunkBounds = new int[]{minX, maxX, minZ, maxZ};
        return chunkBounds;
    }

    /** Reads and decodes one chunk by seeking directly to its sector. */
    CompoundTag readChunk(int chunkX, int chunkZ) throws IOException {
        int rx = Math.floorDiv(chunkX, 32);
        int rz = Math.floorDiv(chunkZ, 32);
        int localX = chunkX & 31;
        int localZ = chunkZ & 31;
        int loc = location(rx, rz, RegionFile.index(localX, localZ));
        if (loc == 0) {
            return null;
        }
        Path path = regionPaths.get(RegionFile.key(rx, rz));
        if (path == null) {
            return null;
        }
        int offset = loc >>> 8;
        int sectors = loc & 0xFF;
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r")) {
            long start = (long) offset * RegionFile.SECTOR_BYTES;
            if (start + 5 > raf.length()) {
                throw new IOException("Chunk header outside region file " + path + " at " + chunkX + "," + chunkZ);
            }
            raf.seek(start);
            byte[] head = new byte[5];
            raf.readFully(head);
            ByteBuffer hb = ByteBuffer.wrap(head);
            int length = hb.getInt();
            int compression = head[4] & 0xFF;
            byte[] payload;
            if ((compression & 0x80) != 0) {
                compression &= 0x7F;
                Path external = path.resolveSibling("c." + localX + "." + localZ + ".mcc");
                payload = Files.readAllBytes(external);
            } else {
                if (length < 1 || start + 4L + length > raf.length()) {
                    throw new IOException("Chunk payload outside region file " + path + " at " + chunkX + "," + chunkZ);
                }
                payload = new byte[length - 1];
                raf.readFully(payload);
            }
            return Nbt.read(RegionFile.decompress(compression, payload));
        }
    }
}
