package dev.geoguessr.tools.cutter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.geoguessr.core.CoordinateShift;
import dev.geoguessr.core.Relocator;
import dev.geoguessr.core.Scoring;
import dev.geoguessr.core.WorldScrubber;
import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.WorldLayout;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Command-line cutter: input any Java Edition overworld + map bounds, output a
 * pack with N relocated location zips, manifest.json (answers) and map.png.
 */
public final class CutterMain {
    static final int VIEW_CHUNKS = 8;
    static final int WALK_CHUNK_RADIUS = (Scoring.WALK_LIMIT + 15) / 16; // 7
    static final int EXTRACT_RADIUS = WALK_CHUNK_RADIUS + VIEW_CHUNKS;   // 15

    private CutterMain() {
    }

    public static void main(String[] args) throws Exception {
        System.exit(run(args));
    }

    static int run(String[] args) throws Exception {
        Options options = Options.parse(args);
        long started = System.currentTimeMillis();
        WorldLayout sourceLayout = WorldLayout.detect(options.world);
        WorldSource world = new WorldSource(sourceLayout);
        byte[] levelDatTemplate = Files.readAllBytes(sourceLayout.levelDat());

        Files.createDirectories(options.out);
        Path locationsDir = options.out.resolve("locations");
        if (Files.isDirectory(locationsDir)) {
            try (Stream<Path> existing = Files.list(locationsDir)) {
                for (Path path : existing.toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
        Files.createDirectories(locationsDir);
        Files.deleteIfExists(options.out.resolve("manifest.json"));
        Files.deleteIfExists(options.out.resolve("map.png"));

        System.out.println("[cutter] world=" + sourceLayout.root() + " layout=" + (sourceLayout.modern() ? "26.1+" : "legacy/1.21.11"));
        System.out.println("[cutter] map bounds x=[" + options.x1 + "," + options.x2 + ") z=[" + options.z1 + "," + options.z2
                + ") width=" + (options.x2 - options.x1) + " depth=" + (options.z2 - options.z1));

        Path mapFile = options.out.resolve("map.png");
        int mapWidthPx = options.mapSize;
        int mapHeightPx = Math.max(1, (int) Math.round((double) options.mapSize * (options.z2 - options.z1) / (options.x2 - options.x1)));
        long mapStart = System.currentTimeMillis();
        MapRenderer.render(world, options.x1, options.z1, options.x2, options.z2, options.mapSize,
                options.mapSupersample, mapFile);
        System.out.println("[cutter] rendered " + mapFile.getFileName() + " " + mapWidthPx + "x" + mapHeightPx
                + " (supersample " + options.mapSupersample + ") in " + (System.currentTimeMillis() - mapStart) + " ms");
        if (options.mapOnly) {
            System.out.println("[cutter] map-only run finished in " + (System.currentTimeMillis() - started) + " ms");
            return 0;
        }

        long spotStart = System.currentTimeMillis();
        SpotFinder finder = new SpotFinder(world, EXTRACT_RADIUS, options.seed, options.minSpacing);
        SpotFinder.Result found = finder.find(options.count);
        List<SpotFinder.Spot> selected = found.spots;
        String[] rejectNames = {"no_chunk", "unsafe_surface", "no_headroom", "no_support", "enclosed",
                "missing_neighbor_chunks", "featureless", "artificial_roof"};
        StringBuilder rejectLog = new StringBuilder();
        for (int i = 0; i < rejectNames.length; i++) {
            if (i > 0) rejectLog.append(", ");
            rejectLog.append(rejectNames[i]).append('=').append(found.rejects[i]);
        }
        System.out.println("[cutter] spot search: attempts=" + found.attempts + " selected=" + selected.size()
                + " minSpacing=" + options.minSpacing + " rejects{" + rejectLog + "} in "
                + (System.currentTimeMillis() - spotStart) + " ms");
        if (selected.size() < options.count) {
            System.err.println("[cutter] not enough safe featureful spots (" + selected.size() + " < " + options.count + ")");
            return 1;
        }

        Random relocationRandom = new Random(options.seed ^ 0xD1B54A32D192ED03L);
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        List<LocationEntry> entries = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            SpotFinder.Spot spot = selected.get(i);
            String id = String.format("%s-%02d", options.idPrefix, i + 1);
            int offRx = randomRegionOffset(relocationRandom, options.fakeRegionRange);
            int offRz = randomRegionOffset(relocationRandom, options.fakeRegionRange);
            CoordinateShift shift = CoordinateShift.ofRegions(offRx, offRz);
            long fakeSeed = relocationRandom.nextLong();
            Path zipPath = locationsDir.resolve(id + ".zip");
            LocationEntry entry = buildLocation(world, sourceLayout, levelDatTemplate, spot, id, shift, fakeSeed, zipPath, gson);
            entries.add(entry);
            System.out.println("[cutter] " + id + " answer=(" + spot.x() + "," + spot.y() + "," + spot.z() + ") shift=("
                    + shift.blockDx() + "," + shift.blockDz() + ") chunks=" + entry.chunks + " zip=" + Files.size(zipPath) / 1024 + " KiB");
        }

        MapInfo mapInfo = new MapInfo("map.png", options.x1, options.z1, options.x2, options.z2,
                options.x2 - options.x1, options.z2 - options.z1, mapWidthPx, mapHeightPx,
                Scoring.scale(options.x2 - options.x1));
        Manifest manifest = new Manifest(1, options.name, mapInfo, entries);
        Files.writeString(options.out.resolve("manifest.json"), gson.toJson(manifest), StandardCharsets.UTF_8);
        System.out.println("[cutter] wrote " + options.out.resolve("manifest.json") + " with " + entries.size()
                + " locations in " + (System.currentTimeMillis() - started) + " ms");
        return 0;
    }

    private static int randomRegionOffset(Random random, int range) {
        int min = Math.max(8, range / 8);
        int magnitude = min + random.nextInt(range - min + 1);
        return random.nextBoolean() ? magnitude : -magnitude;
    }

    // ------------------------------------------------------------ extraction

    private static LocationEntry buildLocation(WorldSource world, WorldLayout sourceLayout, byte[] levelDatTemplate,
                                               SpotFinder.Spot spot, String id, CoordinateShift shift, long fakeSeed,
                                               Path zipPath, Gson gson) throws IOException {
        int centerChunkX = Math.floorDiv(spot.x(), 16);
        int centerChunkZ = Math.floorDiv(spot.z(), 16);
        int minChunkX = centerChunkX - EXTRACT_RADIUS;
        int maxChunkX = centerChunkX + EXTRACT_RADIUS;
        int minChunkZ = centerChunkZ - EXTRACT_RADIUS;
        int maxChunkZ = centerChunkZ + EXTRACT_RADIUS;
        String prefix = sourceLayout.modern() ? WorldLayout.OVERWORLD_RELATIVE + "/" : "";

        Map<Long, RegionFile> destRegions = new HashMap<>();
        Map<Long, RegionFile> destEntities = new HashMap<>();
        int chunkCount = 0;

        for (int scz = Math.floorDiv(minChunkZ, 32); scz <= Math.floorDiv(maxChunkZ, 32); scz++) {
            for (int scx = Math.floorDiv(minChunkX, 32); scx <= Math.floorDiv(maxChunkX, 32); scx++) {
                RegionFile sourceRegion = world.loadRegion(scx, scz);
                if (sourceRegion != null) {
                    RegionFile destRegion = null;
                    for (Map.Entry<Integer, RegionFile.Chunk> entry : sourceRegion.chunks().entrySet()) {
                        int localX = entry.getKey() & 31;
                        int localZ = entry.getKey() >> 5;
                        int chunkX = scx * 32 + localX;
                        int chunkZ = scz * 32 + localZ;
                        if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ) {
                            continue;
                        }
                        CompoundTag chunk = sourceRegion.readNbt(localX, localZ);
                        if (chunk == null) {
                            continue;
                        }
                        Relocator.relocateChunk(chunk, shift);
                        WorldScrubber.scrubChunk(chunk);
                        if (destRegion == null) {
                            destRegion = new RegionFile(scx + shift.regionDx(), scz + shift.regionDz());
                        }
                        destRegion.putNbt(localX, localZ, chunk);
                        chunkCount++;
                    }
                    if (destRegion != null) {
                        destRegions.put(RegionFile.key(scx, scz), destRegion);
                    }
                }
                Path entitiesPath = sourceLayout.entitiesDir().resolve("r." + scx + "." + scz + ".mca");
                if (Files.isRegularFile(entitiesPath)) {
                    RegionFile sourceEntities = RegionFile.read(entitiesPath);
                    RegionFile destEntityRegion = null;
                    for (Map.Entry<Integer, RegionFile.Chunk> entry : sourceEntities.chunks().entrySet()) {
                        int localX = entry.getKey() & 31;
                        int localZ = entry.getKey() >> 5;
                        int chunkX = scx * 32 + localX;
                        int chunkZ = scz * 32 + localZ;
                        if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ) {
                            continue;
                        }
                        CompoundTag root = sourceEntities.readNbt(localX, localZ);
                        if (root == null) {
                            continue;
                        }
                        Relocator.relocateEntityChunk(root, shift);
                        WorldScrubber.scrubEntityChunk(root);
                        if (destEntityRegion == null) {
                            destEntityRegion = new RegionFile(scx + shift.regionDx(), scz + shift.regionDz());
                        }
                        destEntityRegion.putNbt(localX, localZ, root);
                    }
                    if (destEntityRegion != null) {
                        destEntities.put(RegionFile.key(scx, scz), destEntityRegion);
                    }
                }
            }
        }

        double fakeX = spot.x() + 0.5 + shift.blockDx();
        double fakeZ = spot.z() + 0.5 + shift.blockDz();
        CompoundTag levelRoot = readLevelDat(levelDatTemplate);
        Relocator.relocateLevelData(levelRoot, shift, shift.shiftBlockX(spot.x()), spot.y(), shift.shiftBlockZ(spot.z()), id, fakeSeed);
        byte[] levelBytes = writeGzippedNbt(levelRoot);

        LocationJson locationJson = new LocationJson(id, sourceLayout.modern() ? "modern" : "legacy",
                new Vec3(fakeX, spot.y(), fakeZ));
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath), StandardCharsets.UTF_8)) {
            writeZipEntry(zip, "location.json", gson.toJson(locationJson).getBytes(StandardCharsets.UTF_8));
            writeZipEntry(zip, "level.dat", levelBytes);
            List<RegionFile> sortedRegions = new ArrayList<>(destRegions.values());
            sortedRegions.sort(Comparator.comparingInt(RegionFile::regionX).thenComparingInt(RegionFile::regionZ));
            for (RegionFile region : sortedRegions) {
                writeZipEntry(zip, prefix + "region/r." + region.regionX() + "." + region.regionZ() + ".mca", region.toBytes());
            }
            List<RegionFile> sortedEntities = new ArrayList<>(destEntities.values());
            sortedEntities.sort(Comparator.comparingInt(RegionFile::regionX).thenComparingInt(RegionFile::regionZ));
            for (RegionFile region : sortedEntities) {
                writeZipEntry(zip, prefix + "entities/r." + region.regionX() + "." + region.regionZ() + ".mca", region.toBytes());
            }
        }

        Vec3 answer = new Vec3(spot.x() + 0.5, spot.y(), spot.z() + 0.5);
        Vec3 fakeSpawn = new Vec3(fakeX, spot.y(), fakeZ);
        return new LocationEntry(id, "locations/" + id + ".zip", answer, answer, fakeSpawn,
                new RegionOffset(shift.regionDx(), shift.regionDz()), sourceLayout.modern() ? "modern" : "legacy", chunkCount);
    }

    private static void writeZipEntry(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    static CompoundTag readLevelDat(byte[] bytes) throws IOException {
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B) {
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                return Nbt.read(in);
            }
        }
        return Nbt.read(bytes);
    }

    static byte[] writeGzippedNbt(CompoundTag root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(Nbt.write(root));
        }
        return bytes.toByteArray();
    }

    // ---------------------------------------------------------------- data

    record Options(Path world, int x1, int z1, int x2, int z2, int count, Path out, long seed,
                   int mapSize, int mapSupersample, boolean mapOnly, int fakeRegionRange, double minSpacing,
                   String idPrefix, String name) {
        static Options parse(String[] args) {
            Path world = null;
            int x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, x2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
            int count = 20, mapSize = 1024, mapSupersample = 2, fakeRegionRange = 512;
            boolean mapOnly = false;
            double minSpacing = 300.0;
            Path out = null;
            long seed = 6666L;
            String idPrefix = "loc";
            String name = "6b6t-spawn-10k";
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--world" -> world = Path.of(args[++i]);
                    case "--x1" -> x1 = Integer.parseInt(args[++i]);
                    case "--z1" -> z1 = Integer.parseInt(args[++i]);
                    case "--x2" -> x2 = Integer.parseInt(args[++i]);
                    case "--z2" -> z2 = Integer.parseInt(args[++i]);
                    case "--count" -> count = Integer.parseInt(args[++i]);
                    case "--out" -> out = Path.of(args[++i]);
                    case "--seed" -> seed = Long.parseLong(args[++i]);
                    case "--map-size" -> mapSize = Integer.parseInt(args[++i]);
                    case "--map-supersample" -> mapSupersample = Integer.parseInt(args[++i]);
                    case "--map-only" -> mapOnly = true;
                    case "--fake-region-range" -> fakeRegionRange = Integer.parseInt(args[++i]);
                    case "--min-spacing" -> minSpacing = Double.parseDouble(args[++i]);
                    case "--id-prefix" -> idPrefix = args[++i];
                    case "--name" -> name = args[++i];
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            if (world == null || out == null || x1 == Integer.MIN_VALUE || z1 == Integer.MIN_VALUE
                    || x2 == Integer.MIN_VALUE || z2 == Integer.MIN_VALUE) {
                throw new IllegalArgumentException("Usage: --world <dir> --x1 <int> --z1 <int> --x2 <int> --z2 <int> --out <dir>"
                        + " [--count 20] [--seed 6666] [--map-size 1024] [--map-supersample 2] [--map-only]"
                        + " [--fake-region-range 512] [--min-spacing 300]");
            }
            if (x2 <= x1 || z2 <= z1) {
                throw new IllegalArgumentException("x2/z2 must be greater than x1/z1");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("--count must be positive");
            }
            if (fakeRegionRange < 16) {
                throw new IllegalArgumentException("--fake-region-range must be at least 16");
            }
            if (minSpacing < 0) {
                throw new IllegalArgumentException("--min-spacing must not be negative");
            }
            if (mapSupersample < 1 || mapSupersample > 4) {
                throw new IllegalArgumentException("--map-supersample must be 1..4");
            }
            return new Options(world, x1, z1, x2, z2, count, out, seed, mapSize, mapSupersample, mapOnly,
                    fakeRegionRange, minSpacing, idPrefix, name);
        }
    }

    record Vec3(double x, double y, double z) {
    }

    record RegionOffset(int x, int z) {
    }

    record LocationJson(String id, String layout, Vec3 spawn) {
    }

    record MapInfo(String image, int x1, int z1, int x2, int z2, int widthBlocks, int depthBlocks,
                   int widthPx, int heightPx, double scale) {
    }

    record LocationEntry(String id, String zip, Vec3 answer, Vec3 spawn, Vec3 fakeSpawn,
                         RegionOffset regionOffset, String layout, int chunks) {
    }

    record Manifest(int format, String name, MapInfo map, List<LocationEntry> locations) {
    }
}
