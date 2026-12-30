package dev.geoguessr.tools.cutter;

import dev.geoguessr.core.MapProjection;
import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.SurfaceChunk;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Renders a north-up top-down surface map. Only the chunks containing sampled
 * pixel columns are parsed, and region files are processed in parallel, so a
 * 20k x 20k world renders in reasonable time.
 *
 * Pixel-to-block rule: pixel (px, py) samples the block at
 * floor(min + (px + 0.5) * blocks / pixels) on each axis. Image top = min Z
 * (north), image left = min X (west).
 */
final class MapRenderer {
    private static final int VOID_COLOR = 0x101014;
    private static final int ERROR_COLOR = 0xFF00FF;

    private MapRenderer() {
    }

    static void render(WorldSource world, int x1, int z1, int x2, int z2, int size, int supersample, Path output) throws IOException {
        final int ss = Math.max(1, Math.min(4, supersample));
        int widthBlocks = x2 - x1;
        int depthBlocks = z2 - z1;
        int widthPx = size;
        int heightPx = Math.max(1, (int) Math.round((double) size * depthBlocks / widthBlocks));
        MapProjection projection = new MapProjection(x1, z1, x2, z2, widthPx, heightPx);
        int[] colors = new int[widthPx * heightPx];
        int[] heights = new int[widthPx * heightPx];
        java.util.Arrays.fill(colors, VOID_COLOR);
        java.util.Arrays.fill(heights, Short.MIN_VALUE);
        java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger> nameCounts =
                new java.util.concurrent.ConcurrentHashMap<>();

        List<int[]> regionCoords = world.regionCoords().stream()
                .filter(rc -> {
                    int minX = rc[0] * 512;
                    int minZ = rc[1] * 512;
                    return minX < x2 && minX + 512 > x1 && minZ < z2 && minZ + 512 > z1;
                })
                .toList();

        int threads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "geo-map-render");
            t.setDaemon(true);
            return t;
        });
        AtomicInteger done = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        List<Future<?>> futures = new java.util.ArrayList<>();
        long start = System.currentTimeMillis();
        for (int[] rc : regionCoords) {
            int rx = rc[0];
            int rz = rc[1];
            futures.add(pool.submit(() -> {
                try {
                    renderRegion(world, rx, rz, x1, z1, x2, z2, widthPx, heightPx, widthBlocks, depthBlocks, ss, projection, colors, heights, nameCounts);
                } catch (Throwable t) {
                    if (errors.incrementAndGet() <= 3) {
                        System.err.println("[cutter] map region r." + rx + "." + rz + " failed: " + t);
                    }
                } finally {
                    int d = done.incrementAndGet();
                    if (d % 200 == 0 || d == regionCoords.size()) {
                        System.out.println("[cutter] map regions " + d + "/" + regionCoords.size() + " ("
                                + (System.currentTimeMillis() - start) + " ms, errors=" + errors.get() + ")");
                    }
                }
            }));
        }
        pool.shutdown();
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (Exception e) {
                throw new IOException("Map render failed", e);
            }
        }
        if (errors.get() > 0) {
            throw new IOException("Map render had " + errors.get() + " failed region(s)");
        }
        String topSurfaces = nameCounts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue().get(), a.getValue().get()))
                .limit(20)
                .map(e -> e.getKey().replace("minecraft:", "") + "=" + e.getValue().get())
                .collect(java.util.stream.Collectors.joining(", "));
        System.out.println("[cutter] top selected surfaces: " + topSurfaces);

        BufferedImage image = new BufferedImage(widthPx, heightPx, BufferedImage.TYPE_INT_RGB);
        for (int py = 0; py < heightPx; py++) {
            for (int px = 0; px < widthPx; px++) {
                int index = py * widthPx + px;
                int color = colors[index];
                int height = heights[index];
                if (height == Short.MIN_VALUE) {
                    image.setRGB(px, py, VOID_COLOR);
                    continue;
                }
                double shade = 1.0;
                if (px > 0 && py > 0) {
                    int prev = (py - 1) * widthPx + (px - 1);
                    int prevHeight = heights[prev];
                    if (prevHeight != Short.MIN_VALUE && height != prevHeight) {
                        shade = 1.0 + (height - prevHeight) * 0.035;
                        shade = Math.max(0.72, Math.min(1.30, shade));
                    }
                }
                if (shade == 1.0) {
                    image.setRGB(px, py, color);
                } else {
                    int r = clamp255((int) Math.round(((color >> 16) & 0xFF) * shade));
                    int g = clamp255((int) Math.round(((color >> 8) & 0xFF) * shade));
                    int b = clamp255((int) Math.round((color & 0xFF) * shade));
                    image.setRGB(px, py, (r << 16) | (g << 8) | b);
                }
            }
        }
        Files.createDirectories(output.toAbsolutePath().getParent());
        ImageIO.write(image, "png", output.toFile());
    }

    private static void renderRegion(WorldSource world, int rx, int rz, int x1, int z1, int x2, int z2,
                                     int widthPx, int heightPx, int widthBlocks, int depthBlocks, int ss,
                                     MapProjection projection, int[] colors, int[] heights,
                                     java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger> nameCounts) throws IOException {
        Path path = world.regionPath(rx, rz);
        if (path == null) {
            return;
        }
        int regMinX = rx * 512;
        int regMinZ = rz * 512;
        int minX = Math.max(x1, regMinX);
        int maxX = Math.min(x2, regMinX + 512);
        int minZ = Math.max(z1, regMinZ);
        int maxZ = Math.min(z2, regMinZ + 512);
        if (minX >= maxX || minZ >= maxZ) {
            return;
        }
        int px0 = clamp((int) Math.ceil((minX - x1) * (double) widthPx / widthBlocks - 0.5), 0, widthPx);
        int px1 = clamp((int) Math.ceil((maxX - x1) * (double) widthPx / widthBlocks - 0.5), 0, widthPx);
        int py0 = clamp((int) Math.ceil((minZ - z1) * (double) heightPx / depthBlocks - 0.5), 0, heightPx);
        int py1 = clamp((int) Math.ceil((maxZ - z1) * (double) heightPx / depthBlocks - 0.5), 0, heightPx);
        if (px0 >= px1 || py0 >= py1) {
            return;
        }
        RegionFile region = RegionFile.read(path);
        // Small LRU per worker: consecutive pixel rows revisit the same chunks,
        // so this avoids decompressing/parsing each chunk multiple times.
        LinkedHashMap<Long, SurfaceChunk> chunkCache = new LinkedHashMap<>(128, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(java.util.Map.Entry<Long, SurfaceChunk> eldest) {
                return size() > 128;
            }
        };
        int baseChunkX = rx * 32;
        int baseChunkZ = rz * 32;
        int maxSamples = ss * ss;
        int[] sampleColor = new int[maxSamples];
        int[] sampleHeight = new int[maxSamples];
        int[] sampleClass = new int[maxSamples];
        int[] samplePrio = new int[maxSamples];
        String[] sampleName = new String[maxSamples];
        for (int py = py0; py < py1; py++) {
            for (int px = px0; px < px1; px++) {
                int n = 0;
                for (int sy = 0; sy < ss; sy++) {
                    int bz = projection.sampleBlockZ(py, (sy + 0.5) / ss);
                    int cz = Math.floorDiv(bz, 16);
                    int scz = cz - baseChunkZ;
                    if (scz < 0 || scz > 31) {
                        continue;
                    }
                    int localZ = bz & 15;
                    for (int sx = 0; sx < ss; sx++) {
                        int bx = projection.sampleBlockX(px, (sx + 0.5) / ss);
                        int cx = Math.floorDiv(bx, 16);
                        int scx = cx - baseChunkX;
                        if (scx < 0 || scx > 31) {
                            continue;
                        }
                        long key = RegionFile.key(cx, cz);
                        SurfaceChunk surface;
                        if (chunkCache.containsKey(key)) {
                            surface = chunkCache.get(key);
                        } else {
                            CompoundTag nbt = region.readNbt(scx, scz);
                            surface = nbt == null ? null : new SurfaceChunk(nbt);
                            chunkCache.put(key, surface);
                        }
                        if (surface == null) {
                            continue;
                        }
                        int localX = bx & 15;
                        int top = surface.highestY(localX, localZ);
                        if (top < surface.minY()) {
                            continue;
                        }
                        String name = surface.blockAt(localX, top, localZ);
                        sampleColor[n] = colorFor(name);
                        sampleHeight[n] = top;
                        sampleName[n] = name;
                        sampleClass[n] = isWaterLike(name) ? 0 : 1;
                        samplePrio[n] = isLandmarkBlock(name) ? 3 : sampleClass[n];
                        n++;
                    }
                }
                if (n == 0) {
                    continue;
                }
                int pick = -1;
                // Landmarks (obsidian, lava, builds, coloured blocks) win even if only one sub-sample sees them.
                for (int i = 0; i < n; i++) {
                    if (samplePrio[i] >= 3) {
                        pick = i;
                        break;
                    }
                }
                if (pick < 0) {
                    int water = 0;
                    for (int i = 0; i < n; i++) {
                        if (sampleClass[i] == 0) {
                            water++;
                        }
                    }
                    int land = n - water;
                    int want = land >= water ? 1 : 0;
                    for (int i = 0; i < n; i++) {
                        if (sampleClass[i] == want) {
                            pick = i;
                            break;
                        }
                    }
                    if (pick < 0) {
                        pick = 0;
                    }
                }
                int index = py * widthPx + px;
                colors[index] = sampleColor[pick];
                heights[index] = sampleHeight[pick];
                nameCounts.computeIfAbsent(sampleName[pick], k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
            }
        }
    }

    private static boolean isWaterLike(String blockName) {
        String name = blockName.contains(":") ? blockName.substring(blockName.indexOf(':') + 1) : blockName;
        return name.equals("water") || name.equals("bubble_column") || name.contains("ice");
    }

    /** Blocks that stand out on the map and should survive downsampling even when only a few blocks wide. */
    static boolean isLandmarkBlock(String blockName) {
        String name = blockName.contains(":") ? blockName.substring(blockName.indexOf(':') + 1) : blockName;
        if (name.equals("obsidian") || name.equals("crying_obsidian") || name.contains("lava")
                || name.equals("netherrack") || name.equals("magma_block") || name.equals("glowstone")) {
            return true;
        }
        String[] parts = {"planks", "log", "wood", "stem", "hyphae", "cobblestone", "stone_bricks", "bricks",
                "concrete", "terracotta", "wool", "carpet", "glass", "prismarine", "quartz", "purpur",
                "copper", "iron_block", "gold_block", "diamond_block", "emerald_block", "bookshelf",
                "crafting_table", "furnace", "chest", "barrel", "scaffolding", "rail", "ladder", "torch",
                "lantern", "hay_block", "dried_kelp", "honey", "slime", "target", "beacon", "sea_lantern",
                "shroomlight", "dirt_path", "farmland", "sandstone", "smooth_stone", "polished", "chiseled",
                "cut_", "mossy", "cracked", "redstone", "hopper", "anvil", "enchanting", "brewing", "cauldron",
                "bone_block", "deepslate_tiles", "deepslate_bricks", "tuff_bricks", "mud_bricks", "packed_mud"};
        for (String part : parts) {
            if (name.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp255(int value) {
        return Math.max(0, Math.min(255, value));
    }

    static int colorFor(String blockName) {
        String name = blockName.contains(":") ? blockName.substring(blockName.indexOf(':') + 1) : blockName;
        if (name.equals("obsidian") || name.equals("crying_obsidian")) return 0x2A1247;
        if (name.equals("water") || name.equals("bubble_column")) return 0x3F76E4;
        if (name.contains("lava")) return 0xE0641A;
        if (name.equals("grass_block") || name.equals("moss_block") || name.equals("moss_carpet")) return 0x6FA43F;
        if (name.equals("podzol")) return 0x6B4D22;
        if (name.equals("mycelium")) return 0x6F6265;
        if (name.contains("dirt") || name.equals("farmland")) return 0x866043;
        if (name.equals("coarse_dirt")) return 0x77553B;
        if (name.equals("rooted_dirt")) return 0x906237;
        if (name.equals("dirt_path")) return 0x9B7C4D;
        if (name.equals("stone") || name.equals("cobblestone") || name.equals("stone_bricks")) return 0x7F7F7F;
        if (name.contains("deepslate") || name.equals("bedrock")) return 0x4D4D52;
        if (name.equals("granite")) return 0x9A6C5A;
        if (name.equals("diorite") || name.equals("calcite")) return 0xBCBCBC;
        if (name.equals("andesite") || name.equals("tuff") || name.equals("gravel")) return 0x88847E;
        if (name.startsWith("dripstone")) return 0x866B5C;
        if (name.equals("sand") || name.equals("sandstone") || name.equals("smooth_sandstone")) return 0xDBD3A0;
        if (name.contains("red_sand")) return 0xBE6621;
        if (name.equals("clay")) return 0x9EA4B0;
        if (name.equals("snow_block") || name.equals("powder_snow")) return 0xF0F8FF;
        if (name.equals("snow") || name.equals("snow_layer")) return 0xFFFFFF;
        if (name.equals("ice") || name.equals("frosted_ice")) return 0x9FC6F5;
        if (name.equals("packed_ice")) return 0x8DB4E2;
        if (name.equals("blue_ice")) return 0x74A5E0;
        if (name.contains("leaves")) return leavesColor(name);
        if (name.contains("log") || name.contains("wood") || name.contains("stem") || name.contains("hyphae")) return logColor(name);
        if (name.contains("terracotta")) return 0x9D5B43;
        if (name.contains("concrete")) return concreteColor(name);
        if (name.contains("wool") || name.contains("carpet")) return woolColor(name);
        if (name.contains("netherrack")) return 0x6E2D2D;
        if (name.contains("magma")) return 0x8E3F1E;
        if (name.contains("cactus")) return 0x3E8A34;
        if (name.contains("pumpkin")) return 0xC87A1A;
        if (name.contains("melon")) return 0x7BA82A;
        if (name.contains("hay")) return 0xB89B2A;
        if (name.contains("mushroom")) return 0x9B6A5A;
        if (name.contains("flower") || name.contains("tulip") || name.contains("orchid")
                || name.contains("lilac") || name.contains("rose") || name.contains("peony")
                || name.contains("daisy") || name.contains("cornflower") || name.contains("sunflower")) return 0xB88A3E;
        if (name.contains("coral")) return 0xE06A7A;
        if (name.equals("air") || name.contains("cave_air") || name.contains("void_air")) return VOID_COLOR;
        int hash = name.hashCode();
        int r = 96 + ((hash >> 16) & 0x3F);
        int g = 90 + ((hash >> 8) & 0x3F);
        int b = 80 + (hash & 0x3F);
        return (r << 16) | (g << 8) | b;
    }

    private static int leavesColor(String name) {
        if (name.startsWith("cherry")) return 0xE8A7C8;
        if (name.startsWith("birch")) return 0x6FA84C;
        if (name.startsWith("spruce")) return 0x3C5D3A;
        if (name.startsWith("jungle")) return 0x3E9B25;
        if (name.startsWith("acacia")) return 0x6E8B3A;
        if (name.startsWith("dark_oak")) return 0x3B5B1E;
        if (name.startsWith("mangrove")) return 0x4D7A2A;
        if (name.startsWith("azalea")) return 0x5E8C3A;
        if (name.startsWith("pale_oak")) return 0x6C7A5A;
        return 0x4C8C2B;
    }

    private static int logColor(String name) {
        if (name.startsWith("birch")) return 0xD7CBAF;
        if (name.startsWith("spruce")) return 0x3D2B1A;
        if (name.startsWith("jungle")) return 0x574321;
        if (name.startsWith("acacia")) return 0x69615A;
        if (name.startsWith("dark_oak")) return 0x3B2A17;
        if (name.startsWith("cherry")) return 0x3A1E25;
        if (name.startsWith("crimson")) return 0x6A2C4A;
        if (name.startsWith("warped")) return 0x2A5A55;
        if (name.startsWith("mangrove")) return 0x5A3424;
        if (name.startsWith("pale_oak")) return 0x5B5A4E;
        return 0x6B5130;
    }

    private static int concreteColor(String name) {
        if (name.startsWith("white")) return 0xCFD5D6;
        if (name.startsWith("black")) return 0x080A0F;
        if (name.startsWith("red")) return 0x8E2121;
        if (name.startsWith("blue")) return 0x2C2D8F;
        if (name.startsWith("yellow")) return 0xF0AF15;
        if (name.startsWith("green")) return 0x495B24;
        if (name.startsWith("lime")) return 0x5EA818;
        if (name.startsWith("orange")) return 0xE06101;
        if (name.startsWith("cyan")) return 0x157788;
        if (name.startsWith("purple")) return 0x64209C;
        if (name.startsWith("magenta")) return 0xA9309F;
        if (name.startsWith("pink")) return 0xD5658E;
        if (name.startsWith("brown")) return 0x603B1F;
        if (name.startsWith("gray")) return 0x36393D;
        if (name.startsWith("light_gray")) return 0x7D7D73;
        return 0x8A8A8A;
    }

    private static int woolColor(String name) {
        int base = concreteColor(name);
        int r = Math.min(255, ((base >> 16) & 0xFF) + 20);
        int g = Math.min(255, ((base >> 8) & 0xFF) + 20);
        int b = Math.min(255, (base & 0xFF) + 20);
        return (r << 16) | (g << 8) | b;
    }
}
