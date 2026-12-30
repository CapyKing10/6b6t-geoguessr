package dev.geoguessr.tools.cutter;

import dev.geoguessr.core.world.SurfaceChunk;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Picks safe, guessable spots:
 * - open-sky surface, solid support, 3 air blocks of headroom, not enclosed
 * - never in water/lava, never on trees/plants/partial blocks
 * - all chunks needed for extraction (walk radius + 8 view chunks) exist
 * - nearby surface is featureful (builds/landmarks, lava, coastline, or varied terrain)
 * - selected spots at least minSpacing blocks apart, spread over a stratified grid
 */
final class SpotFinder {
    record Spot(int x, int y, int z) {
    }

    static final class Result {
        final List<Spot> spots;
        final int attempts;
        final int[] rejects;

        Result(List<Spot> spots, int attempts, int[] rejects) {
            this.spots = spots;
            this.attempts = attempts;
            this.rejects = rejects;
        }
    }

    private static final int REJECT_NO_CHUNK = 0;
    private static final int REJECT_UNSAFE_SURFACE = 1;
    private static final int REJECT_NO_HEADROOM = 2;
    private static final int REJECT_NO_SUPPORT = 3;
    private static final int REJECT_ENCLOSED = 4;
    private static final int REJECT_MISSING_NEIGHBOR_CHUNKS = 5;
    private static final int REJECT_FEATURELESS = 6;
    private static final int REJECT_ARTIFICIAL_ROOF = 7;

    private final WorldSource world;
    private final int extractRadius;
    private final long seed;
    private final double minSpacing;
    private final int[] rejects = new int[8];
    private final LinkedHashMap<Long, SurfaceChunk> chunkCache = new LinkedHashMap<>(512, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, SurfaceChunk> eldest) {
            return size() > 384;
        }
    };
    private int attempts;

    SpotFinder(WorldSource world, int extractRadius, long seed, double minSpacing) {
        this.world = world;
        this.extractRadius = extractRadius;
        this.seed = seed;
        this.minSpacing = minSpacing;
    }

    Result find(int count) throws IOException {
        Random rng = new Random(seed ^ 0x5DEECE66DL);
        int[] bounds = world.chunkBounds();
        int minCX = bounds[0] + extractRadius;
        int maxCX = bounds[1] - extractRadius;
        int minCZ = bounds[2] + extractRadius;
        int maxCZ = bounds[3] - extractRadius;
        if (minCX > maxCX || minCZ > maxCZ) {
            throw new IOException("World is too small for the extraction radius " + extractRadius);
        }
        // Spot interior block bounds, derived from the valid center chunks.
        int bx0 = minCX * 16;
        int bx1 = (maxCX + 1) * 16;
        int bz0 = minCZ * 16;
        int bz1 = (maxCZ + 1) * 16;

        int cols = Math.max(1, (int) Math.round(Math.sqrt(count)));
        while (cols * ((count + cols - 1) / cols) < count) {
            cols++;
        }
        int rows = (count + cols - 1) / cols;
        List<Spot> selected = new ArrayList<>();
        for (int cell = 0; cell < cols * rows && selected.size() < count; cell++) {
            int col = cell % cols;
            int row = cell / cols;
            int xa = bx0 + (int) ((long) (bx1 - bx0) * col / cols);
            int xb = bx0 + (int) ((long) (bx1 - bx0) * (col + 1) / cols);
            int za = bz0 + (int) ((long) (bz1 - bz0) * row / rows);
            int zb = bz0 + (int) ((long) (bz1 - bz0) * (row + 1) / rows);
            int cxa0 = Math.floorDiv(xa, 16), cxa1 = Math.floorDiv(xb - 1, 16);
            int cza0 = Math.floorDiv(za, 16), cza1 = Math.floorDiv(zb - 1, 16);
            for (int a = 0; a < 2500; a++) {
                int cx = cxa0 + rng.nextInt(cxa1 - cxa0 + 1);
                int cz = cza0 + rng.nextInt(cza1 - cza0 + 1);
                Spot spot = tryCandidate(cx, cz, rng);
                if (spot != null && farEnough(spot, selected)) {
                    selected.add(spot);
                    break;
                }
            }
        }
        // Fallback for cells without a candidate (e.g. all ocean): sample globally.
        for (int a = 0; a < 250_000 && selected.size() < count; a++) {
            int cx = minCX + rng.nextInt(maxCX - minCX + 1);
            int cz = minCZ + rng.nextInt(maxCZ - minCZ + 1);
            Spot spot = tryCandidate(cx, cz, rng);
            if (spot != null && farEnough(spot, selected)) {
                selected.add(spot);
            }
        }
        Collections.shuffle(selected, new Random(seed ^ 0xA5A5A5A5L));
        return new Result(selected, attempts, rejects.clone());
    }

    private boolean farEnough(Spot spot, List<Spot> selected) {
        for (Spot other : selected) {
            if (Math.hypot(spot.x - other.x, spot.z - other.z) < minSpacing) {
                return false;
            }
        }
        return true;
    }

    private Spot tryCandidate(int cx, int cz, Random rng) throws IOException {
        attempts++;
        SurfaceChunk surface = getChunk(cx, cz);
        if (surface == null) {
            rejects[REJECT_NO_CHUNK]++;
            return null;
        }
        int lx = rng.nextInt(16);
        int lz = rng.nextInt(16);
        int top = surface.highestY(lx, lz);
        if (top < surface.minY()) {
            rejects[REJECT_UNSAFE_SURFACE]++;
            return null;
        }
        String topBlock = surface.blockAt(lx, top, lz);
        if (!isSafeSurface(topBlock)) {
            rejects[REJECT_UNSAFE_SURFACE]++;
            return null;
        }
        if (!SurfaceChunk.isAir(surface.blockAt(lx, top + 1, lz))
                || !SurfaceChunk.isAir(surface.blockAt(lx, top + 2, lz))
                || !SurfaceChunk.isAir(surface.blockAt(lx, top + 3, lz))) {
            rejects[REJECT_NO_HEADROOM]++;
            return null;
        }
        String below = surface.blockAt(lx, top - 1, lz);
        if (!isSolidSupport(below)) {
            rejects[REJECT_NO_SUPPORT]++;
            return null;
        }
        int x = cx * 16 + lx;
        int y = top + 1;
        int z = cz * 16 + lz;
        // Enclosed check: at feet and head height, at least two of four sides must be open.
        int blocked = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] dir : dirs) {
            int nx = x + dir[0];
            int nz = z + dir[1];
            SurfaceChunk nc = getChunk(Math.floorDiv(nx, 16), Math.floorDiv(nz, 16));
            int nlx = nx & 15;
            int nlz = nz & 15;
            boolean feetBlocked = nc != null && isSolidForClearance(nc.blockAt(nlx, y, nlz));
            boolean headBlocked = nc != null && isSolidForClearance(nc.blockAt(nlx, y + 1, nlz));
            if (feetBlocked || headBlocked) {
                blocked++;
            }
        }
        if (blocked >= 3) {
            rejects[REJECT_ENCLOSED]++;
            return null;
        }
        if (!allNeededChunksExist(cx, cz)) {
            rejects[REJECT_MISSING_NEIGHBOR_CHUNKS]++;
            return null;
        }
        if (isArtificialRoof(topBlock)) {
            rejects[REJECT_ARTIFICIAL_ROOF]++;
            return null;
        }
        if (!isFeatureful(surface, x, z)) {
            rejects[REJECT_FEATURELESS]++;
            return null;
        }
        return new Spot(x, y, z);
    }

    private SurfaceChunk getChunk(int cx, int cz) throws IOException {
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        if (chunkCache.containsKey(key)) {
            return chunkCache.get(key);
        }
        var nbt = world.readChunk(cx, cz);
        SurfaceChunk surface = nbt == null ? null : new SurfaceChunk(nbt);
        chunkCache.put(key, surface);
        return surface;
    }

    private boolean allNeededChunksExist(int cx, int cz) throws IOException {
        for (int dz = -extractRadius; dz <= extractRadius; dz++) {
            for (int dx = -extractRadius; dx <= extractRadius; dx++) {
                if (!world.hasChunk(cx + dx, cz + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    // ------------------------------------------------------- featurefulness

    private boolean isFeatureful(SurfaceChunk center, int x, int z) throws IOException {
        final int radius = 72;
        final int step = 6;
        final int limitSq = (radius + 4) * (radius + 4);
        int total = 0;
        int artificial = 0, lava = 0, water = 0, land = 0;
        int natural = 0, vegetation = 0, other = 0;
        Set<String> names = new HashSet<>();
        Set<String> artificialNames = new HashSet<>();
        for (int dz = -radius; dz <= radius; dz += step) {
            for (int dx = -radius; dx <= radius; dx += step) {
                if (dx * dx + dz * dz > limitSq) {
                    continue;
                }
                int sx = x + dx;
                int sz = z + dz;
                SurfaceChunk sc = getChunk(Math.floorDiv(sx, 16), Math.floorDiv(sz, 16));
                if (sc == null) {
                    continue;
                }
                int tx = sx & 15;
                int tz = sz & 15;
                int ty = sc.highestY(tx, tz);
                if (ty < sc.minY()) {
                    continue;
                }
                String name = sc.blockAt(tx, ty, tz);
                total++;
                names.add(name);
                if (isArtificialBlock(name)) {
                    artificial++;
                    artificialNames.add(name);
                    land++;
                } else if (isLavaBlock(name)) {
                    lava++;
                } else if (isWaterBlock(name)) {
                    water++;
                } else if (isVegetationBlock(name)) {
                    vegetation++;
                    land++;
                } else {
                    natural++;
                    land++;
                }
                if (lava >= 1) {
                    return true; // lava casts / lava pools are strong landmarks
                }
                if (artificialNames.size() >= 3) {
                    return true; // varied man-made landmark (multiple build materials)
                }
                int minBoth = Math.max(5, total * 6 / 100);
                if (water >= minBoth && land >= minBoth) {
                    return true; // coastline / river / island
                }
            }
        }
        if (total < 20) {
            return false;
        }
        // A flat single-material roof (e.g. only obsidian + crying obsidian) is
        // featureless from the player's viewpoint; require natural variety or a
        // genuinely mixed terrain signature unless the early landmark tests hit.
        int naturalLike = natural + vegetation;
        int dominant = Math.max(Math.max(natural, vegetation), Math.max(artificial, water));
        boolean varied = names.size() >= 8 && dominant < total * 0.78 && naturalLike >= total * 0.25;
        boolean mixedBuildAndNature = artificialNames.size() >= 2 && naturalLike >= total * 0.12;
        return varied || mixedBuildAndNature;
    }

    // ------------------------------------------------------- block classes

    private static String shortName(String block) {
        int colon = block.indexOf(':');
        return colon >= 0 ? block.substring(colon + 1) : block;
    }

    static boolean isWaterBlock(String block) {
        String n = shortName(block);
        return n.contains("water") || n.equals("bubble_column") || n.contains("ice");
    }

    static boolean isLavaBlock(String block) {
        String n = shortName(block);
        return n.contains("lava") || n.equals("magma_block");
    }

    static boolean isArtificialBlock(String block) {
        String n = shortName(block);
        String[] parts = {"planks", "cobblestone", "mossy_cobblestone", "stone_bricks", "bricks", "concrete",
                "terracotta", "glazed", "wool", "carpet", "glass", "prismarine", "quartz", "purpur", "copper",
                "iron_block", "gold_block", "diamond_block", "emerald_block", "lapis_block", "redstone_block",
                "coal_block", "bookshelf", "crafting_table", "furnace", "smoker", "blast_furnace", "chest",
                "barrel", "scaffolding", "rail", "ladder", "torch", "lantern", "hay_block", "dried_kelp",
                "honey", "slime", "target", "beacon", "sea_lantern", "shroomlight", "dirt_path", "farmland",
                "smooth_stone", "polished", "chiseled", "cut_", "cracked", "hopper", "anvil", "enchanting",
                "brewing", "cauldron", "bone_block", "obsidian", "netherrack", "glowstone", "planks",
                "pane", "trapdoor", "door", "sign", "banner", "campfire", "lamp", "fence", "wall", "stairs",
                "slab", "button", "lever", "pressure_plate", "note_block", "jukebox", "loom", "cartography",
                "fletching", "grindstone", "smithing", "stonecutter", "composter", "beehive", "hive", "bed",
                "soul_sand", "soul_soil", "basalt", "blackstone", "deepslate_tiles", "deepslate_bricks",
                "tuff_bricks", "mud_bricks", "packed_mud", "muddy", "cobbled_deepslate", "resin_brick"};
        for (String p : parts) {
            if (n.contains(p)) {
                return true;
            }
        }
        return false;
    }

    static boolean isVegetationBlock(String block) {
        String n = shortName(block);
        String[] parts = {"leaves", "log", "wood", "sapling", "grass", "fern", "flower", "tulip", "orchid",
                "lilac", "rose", "peony", "daisy", "cornflower", "sunflower", "bush", "vine", "bamboo",
                "sugar_cane", "cactus", "mushroom", "kelp", "seagrass", "coral", "wheat", "carrot", "potato",
                "beetroot", "melon", "pumpkin", "hay", "azalea", "roots", "sprouts", "wart", "lily_pad",
                "moss", "podzol", "mycelium", "crop", "stem", "dead_bush", "snow_layer"};
        for (String p : parts) {
            if (n.contains(p)) {
                return true;
            }
        }
        return false;
    }

    /** Flat obsidian/crying/netherite roofs are man-made scars with almost no visual cues to guess from. */
    private static boolean isArtificialRoof(String block) {
        String n = shortName(block);
        return n.equals("obsidian") || n.equals("crying_obsidian") || n.equals("netherite_block")
                || n.equals("bedrock");
    }

    private static boolean isSafeSurface(String block) {
        String n = shortName(block);
        if (SurfaceChunk.isAir(block) || isWaterBlock(block) || isLavaBlock(block) || n.equals("bubble_column")) {
            return false;
        }
        String[] unsafe = {"leaves", "log", "wood", "sapling", "plant", "fern", "flower", "tulip", "bush",
                "vine", "bamboo", "sugar_cane", "cactus", "mushroom", "kelp", "seagrass", "coral", "wheat",
                "carrots", "potatoes", "beetroots", "melon_stem", "pumpkin_stem", "dead_bush", "snow",
                "powder_snow", "moss_carpet", "carpet", "torch", "rail", "ladder", "banner", "sign", "button",
                "lever", "pressure_plate", "door", "trapdoor", "fence", "wall", "slab", "stairs", "pane",
                "bars", "chain", "lantern", "candle", "bed", "skull", "head", "flower_pot", "cocoa",
                "lily_pad", "roots", "sprouts", "wart", "sculk_vein", "glow_lichen", "hanging", "dripleaf",
                "cave_vines", "twisting_vines", "weeping_vines", "chorus", "amethyst_cluster", "bud", "frosted_ice"};
        for (String p : unsafe) {
            if (n.equals("grass_block") && p.equals("grass")) {
                continue;
            }
            if (n.equals("snow_block") && p.equals("snow")) {
                continue;
            }
            if (n.contains(p)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSolidSupport(String block) {
        String n = shortName(block);
        if (SurfaceChunk.isAir(block) || isWaterBlock(block) || isLavaBlock(block) || n.equals("bubble_column")) {
            return false;
        }
        String[] passable = {"sapling", "plant", "fern", "flower", "tulip", "bush", "vine", "bamboo",
                "sugar_cane", "mushroom", "kelp", "seagrass", "coral", "wheat", "carrots", "potatoes",
                "beetroots", "stem", "dead_bush", "crop", "snow_layer", "moss_carpet", "carpet", "torch", "rail",
                "ladder", "banner", "sign", "button", "lever", "pressure_plate", "fire", "roots", "sprouts", "wart"};
        for (String p : passable) {
            if (n.contains(p)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSolidForClearance(String block) {
        String n = shortName(block);
        if (SurfaceChunk.isAir(block) || isWaterBlock(block) || isLavaBlock(block)) {
            return false;
        }
        String[] passable = {"sapling", "plant", "fern", "flower", "tulip", "bush", "vine", "bamboo",
                "sugar_cane", "mushroom", "kelp", "seagrass", "coral", "wheat", "carrots", "potatoes",
                "beetroots", "stem", "dead_bush", "crop", "snow_layer", "moss_carpet", "carpet", "torch", "rail",
                "ladder", "banner", "sign", "button", "lever", "pressure_plate", "fire", "roots", "sprouts", "wart"};
        for (String p : passable) {
            if (n.contains(p)) {
                return false;
            }
        }
        return true;
    }
}
