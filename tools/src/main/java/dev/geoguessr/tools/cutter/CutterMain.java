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
import dev.geoguessr.core.nbt.Nbt.IntArrayTag;
import dev.geoguessr.core.world.ChunkBlocks;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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

        System.out.println("[cutter] world=" + sourceLayout.root() + " layout=" + (sourceLayout.modern() ? "26.1+" : "legacy/1.21.11"));
        System.out.println("[cutter] map bounds x=[" + options.x1 + "," + options.x2 + ") z=[" + options.z1 + "," + options.z2
                + ") width=" + (options.x2 - options.x1));

        int mapWidthPx = options.mapSize;
        int mapHeightPx = Math.max(1, (int) Math.round((double) options.mapSize * (options.z2 - options.z1) / (options.x2 - options.x1)));
        Path mapFile = options.out.resolve("map.png");
        long mapStart = System.currentTimeMillis();
        MapRenderer.render(world, options.x1, options.z1, options.x2, options.z2, options.mapSize, mapFile);
        System.out.println("[cutter] rendered " + mapFile.getFileName() + " " + mapWidthPx + "x" + mapHeightPx
                + " in " + (System.currentTimeMillis() - mapStart) + " ms");

        long spotStart = System.currentTimeMillis();
        SpotStore candidates = collectSafeSpots(world, options);
        System.out.println("[cutter] found " + candidates.size() + " safe inner spots in " + (System.currentTimeMillis() - spotStart) + " ms");
        if (candidates.size() < options.count) {
            System.err.println("[cutter] not enough safe spots (" + candidates.size() + " < " + options.count + ")");
            return 1;
        }
        List<Spot> selected = selectSpots(candidates, options);
        if (selected.size() < options.count) {
            System.err.println("[cutter] could only select " + selected.size() + " spaced spots");
            return 1;
        }

        Random relocationRandom = new Random(options.seed ^ 0xD1B54A32D192ED03L);
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        List<LocationEntry> entries = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            Spot spot = selected.get(i);
            String id = String.format("%s-%02d", options.idPrefix, i + 1);
            int offRx = randomRegionOffset(relocationRandom, options.fakeRegionRange);
            int offRz = randomRegionOffset(relocationRandom, options.fakeRegionRange);
            CoordinateShift shift = CoordinateShift.ofRegions(offRx, offRz);
            long fakeSeed = relocationRandom.nextLong();
            Path zipPath = locationsDir.resolve(id + ".zip");
            LocationEntry entry = buildLocation(world, sourceLayout, levelDatTemplate, spot, id, shift, fakeSeed, zipPath, gson);
            entries.add(entry);
            System.out.println("[cutter] " + id + " answer=(" + spot.x + "," + spot.y + "," + spot.z + ") shift=("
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

    // ---------------------------------------------------------------- spots

    private static SpotStore collectSafeSpots(WorldSource world, Options options) throws IOException {
        SpotStore store = new SpotStore();
        Set<Long> squareChecks = new HashMapCache();
        for (int[] regionCoord : world.regionCoords()) {
            RegionFile region = world.region(regionCoord[0], regionCoord[1]);
            if (region == null) {
                continue;
            }
            for (Integer chunkIndex : region.chunks().keySet()) {
                int localX = chunkIndex & 31;
                int localZ = chunkIndex >> 5;
                int chunkX = region.regionX() * 32 + localX;
                int chunkZ = region.regionZ() * 32 + localZ;
                int minX = chunkX * 16;
                int minZ = chunkZ * 16;
                if (minX + 15 < options.x1 || minX >= options.x2 || minZ + 15 < options.z1 || minZ >= options.z2) {
                    continue;
                }
                long squareKey = RegionFile.key(chunkX, chunkZ);
                if (squareChecks.contains(squareKey)) {
                    continue;
                }
                if (!neededChunksExist(world, chunkX, chunkZ)) {
                    continue;
                }
                squareChecks.add(squareKey);
                CompoundTag chunk = region.readNbt(localX, localZ);
                if (chunk == null) {
                    continue;
                }
                ChunkBlocks blocks = new ChunkBlocks(chunk);
                int minY = blocks.minY();
                int maxY = blocks.maxY();
                for (int lz = 0; lz < 16; lz++) {
                    int z = minZ + lz;
                    if (z < options.z1 || z >= options.z2) {
                        continue;
                    }
                    for (int lx = 0; lx < 16; lx++) {
                        int x = minX + lx;
                        if (x < options.x1 || x >= options.x2) {
                            continue;
                        }
                        int top = blocks.highestBlockY(lx, lz);
                        if (top < minY || top + 2 > maxY) {
                            continue;
                        }
                        String surface = blocks.getLocalBlock(lx, top, lz);
                        if (!isSafeSurface(surface)) {
                            continue;
                        }
                        if (!isAir(blocks.getLocalBlock(lx, top + 1, lz)) || !isAir(blocks.getLocalBlock(lx, top + 2, lz))) {
                            continue;
                        }
                        if (!isSolidSupport(blocks.getLocalBlock(lx, top - 1, lz))) {
                            continue;
                        }
                        store.add(x, top + 1, z);
                    }
                }
            }
        }
        return store;
    }

    private static boolean neededChunksExist(WorldSource world, int centerChunkX, int centerChunkZ) throws IOException {
        for (int dz = -EXTRACT_RADIUS; dz <= EXTRACT_RADIUS; dz++) {
            for (int dx = -EXTRACT_RADIUS; dx <= EXTRACT_RADIUS; dx++) {
                if (!world.hasChunk(centerChunkX + dx, centerChunkZ + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isAir(String block) {
        return block.equals("minecraft:air") || block.equals("minecraft:cave_air") || block.equals("minecraft:void_air");
    }

    private static boolean isSafeSurface(String block) {
        String name = shortName(block);
        if (name.equals("grass_block") || name.equals("dirt") || name.equals("coarse_dirt") || name.equals("podzol")
                || name.equals("rooted_dirt") || name.equals("mycelium") || name.equals("moss_block")
                || name.equals("stone") || name.equals("granite") || name.equals("diorite") || name.equals("andesite")
                || name.equals("tuff") || name.equals("calcite") || name.equals("deepslate") || name.equals("cobbled_deepslate")
                || name.equals("sand") || name.equals("red_sand") || name.equals("sandstone") || name.equals("red_sandstone")
                || name.equals("gravel") || name.equals("clay") || name.equals("obsidian") || name.equals("snow_block")
                || name.equals("packed_ice") || name.equals("ice") || name.equals("dirt_path") || name.equals("farmland")
                || name.equals("stone_bricks") || name.equals("cobblestone") || name.equals("mossy_cobblestone")
                || name.equals("netherrack") || name.equals("end_stone") || name.equals("basalt") || name.equals("blackstone")
                || name.equals("crimson_nylium") || name.equals("warped_nylium")) {
            return true;
        }
        return name.contains("concrete") || name.contains("terracotta") || name.contains("wool")
                || name.startsWith("deepslate_") || name.startsWith("prismarine");
    }

    private static boolean isSolidSupport(String block) {
        String name = shortName(block);
        if (isAir(block) || name.contains("water") || name.contains("lava") || name.contains("leaves")
                || name.contains("log") || name.contains("wood") || name.contains("plant")
                || name.contains("grass") && !name.equals("grass_block")
                || name.contains("flower") || name.contains("crop") || name.contains("snow") && !name.equals("snow_block")) {
            return false;
        }
        return isSafeSurface(block) || name.contains("stone") || name.contains("dirt") || name.contains("sand")
                || name.contains("deepslate") || name.contains("tuff") || name.contains("gravel") || name.equals("bedrock");
    }

    private static String shortName(String block) {
        int colon = block.indexOf(':');
        return colon >= 0 ? block.substring(colon + 1) : block;
    }

    private static List<Spot> selectSpots(SpotStore candidates, Options options) {
        Random random = new Random(options.seed);
        int n = candidates.size();
        int[] order = new int[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        for (int i = n - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int tmp = order[i];
            order[i] = order[j];
            order[j] = tmp;
        }
        double spacing = Math.max(48.0, Math.min(400.0, Math.min(options.x2 - options.x1, options.z2 - options.z1)
                / (3.0 * Math.sqrt(options.count))));
        while (spacing >= 0.5) {
            List<Spot> selected = new ArrayList<>();
            for (int index : order) {
                Spot spot = candidates.get(index);
                boolean ok = true;
                for (Spot other : selected) {
                    if (Scoring.distance(spot.x, spot.z, other.x, other.z) < spacing) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    selected.add(spot);
                    if (selected.size() == options.count) {
                        return selected;
                    }
                }
            }
            spacing *= 0.7;
        }
        // Fallback: unconstrained picks.
        List<Spot> selected = new ArrayList<>();
        for (int index : order) {
            selected.add(candidates.get(index));
            if (selected.size() == options.count) {
                break;
            }
        }
        return selected;
    }

    // ------------------------------------------------------------ extraction

    private static LocationEntry buildLocation(WorldSource world, WorldLayout sourceLayout, byte[] levelDatTemplate,
                                               Spot spot, String id, CoordinateShift shift, long fakeSeed,
                                               Path zipPath, Gson gson) throws IOException {
        int centerChunkX = Math.floorDiv(spot.x, 16);
        int centerChunkZ = Math.floorDiv(spot.z, 16);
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
                RegionFile sourceRegion = world.region(scx, scz);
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

        double fakeX = spot.x + 0.5 + shift.blockDx();
        double fakeZ = spot.z + 0.5 + shift.blockDz();
        CompoundTag levelRoot = readLevelDat(levelDatTemplate);
        Relocator.relocateLevelData(levelRoot, shift, shift.shiftBlockX(spot.x), spot.y, shift.shiftBlockZ(spot.z), id, fakeSeed);
        byte[] levelBytes = writeGzippedNbt(levelRoot);

        LocationJson locationJson = new LocationJson(id, sourceLayout.modern() ? "modern" : "legacy",
                new Vec3(fakeX, spot.y, fakeZ));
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

        Vec3 answer = new Vec3(spot.x + 0.5, spot.y, spot.z + 0.5);
        Vec3 fakeSpawn = new Vec3(fakeX, spot.y, fakeZ);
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

    record Spot(int x, int y, int z) {
    }

    private static final class SpotStore {
        private int[] xs = new int[4096];
        private int[] ys = new int[4096];
        private int[] zs = new int[4096];
        private int size;

        void add(int x, int y, int z) {
            if (size == xs.length) {
                int next = xs.length * 2;
                xs = java.util.Arrays.copyOf(xs, next);
                ys = java.util.Arrays.copyOf(ys, next);
                zs = java.util.Arrays.copyOf(zs, next);
            }
            xs[size] = x;
            ys[size] = y;
            zs[size] = z;
            size++;
        }

        int size() { return size; }
        Spot get(int index) { return new Spot(xs[index], ys[index], zs[index]); }
    }

    private static final class HashMapCache extends HashSet<Long> {
    }

    record Options(Path world, int x1, int z1, int x2, int z2, int count, Path out, long seed,
                   int mapSize, int fakeRegionRange, String idPrefix, String name) {
        static Options parse(String[] args) {
            Path world = null;
            int x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, x2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
            int count = 20, mapSize = 1024, fakeRegionRange = 512;
            Path out = null;
            long seed = 6666L;
            String idPrefix = "loc";
            String name = "standin-2000";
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
                    case "--fake-region-range" -> fakeRegionRange = Integer.parseInt(args[++i]);
                    case "--id-prefix" -> idPrefix = args[++i];
                    case "--name" -> name = args[++i];
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            if (world == null || out == null || x1 == Integer.MIN_VALUE || z1 == Integer.MIN_VALUE
                    || x2 == Integer.MIN_VALUE || z2 == Integer.MIN_VALUE) {
                throw new IllegalArgumentException("Usage: --world <dir> --x1 <int> --z1 <int> --x2 <int> --z2 <int> --out <dir>"
                        + " [--count 20] [--seed 6666] [--map-size 1024] [--fake-region-range 512]");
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
            return new Options(world, x1, z1, x2, z2, count, out, seed, mapSize, fakeRegionRange, idPrefix, name);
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
