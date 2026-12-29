package dev.geoguessr.tools.worldgen;

import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.ChunkBlocks;
import dev.geoguessr.core.world.WorldLayout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Adds the 3-wide obsidian highways along both axes and both diagonals to the
 * generated stand-in world. The surface block of each highway column becomes
 * obsidian and everything above it is cleared, so the highway is always open-sky.
 */
public final class PostprocessMain {
    private static final String OBSIDIAN = "minecraft:obsidian";
    private static final String AIR = "minecraft:air";

    private PostprocessMain() {
    }

    public static void main(String[] args) throws Exception {
        Path world = null;
        int x1 = -1000, z1 = -1000, x2 = 1000, z2 = 1000;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--world" -> world = Path.of(args[++i]);
                case "--x1" -> x1 = Integer.parseInt(args[++i]);
                case "--z1" -> z1 = Integer.parseInt(args[++i]);
                case "--x2" -> x2 = Integer.parseInt(args[++i]);
                case "--z2" -> z2 = Integer.parseInt(args[++i]);
                default -> throw new IllegalArgumentException("Unknown argument " + args[i]);
            }
        }
        if (world == null) {
            throw new IllegalArgumentException("Usage: --world <dir> [--x1 --z1 --x2 --z2]");
        }
        WorldLayout layout = WorldLayout.detect(world);
        long started = System.currentTimeMillis();
        int chunksModified = 0;
        int columnsModified = 0;
        int regionFilesWritten = 0;
        try (Stream<Path> files = Files.list(layout.regionDir())) {
            for (Path regionPath : files.filter(p -> p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()) {
                RegionFile region = RegionFile.read(regionPath);
                int regionModifiedChunks = 0;
                int regionColumns = 0;
                for (Map.Entry<Integer, RegionFile.Chunk> entry : region.chunks().entrySet()) {
                    int localX = entry.getKey() & 31;
                    int localZ = entry.getKey() >> 5;
                    int chunkX = region.regionX() * 32 + localX;
                    int chunkZ = region.regionZ() * 32 + localZ;
                    if (!chunkHasHighwayColumn(chunkX, chunkZ, x1, z1, x2, z2)) {
                        continue;
                    }
                    CompoundTag chunk = region.readNbt(localX, localZ);
                    if (chunk == null) {
                        continue;
                    }
                    ChunkBlocks blocks = new ChunkBlocks(chunk);
                    int modified = overlayHighways(blocks, x1, z1, x2, z2);
                    if (modified > 0) {
                        blocks.writeBack();
                        region.putNbt(localX, localZ, chunk);
                        regionModifiedChunks++;
                        regionColumns += modified;
                    }
                }
                if (regionModifiedChunks > 0) {
                    region.write(regionPath);
                    regionFilesWritten++;
                    chunksModified += regionModifiedChunks;
                    columnsModified += regionColumns;
                    System.out.println("[postprocess] " + regionPath.getFileName() + ": " + regionModifiedChunks
                            + " chunks, " + regionColumns + " highway columns");
                }
            }
        }
        System.out.println("[postprocess] done in " + (System.currentTimeMillis() - started) + " ms: "
                + chunksModified + " chunks, " + columnsModified + " columns, " + regionFilesWritten + " region files");
    }

    private static boolean chunkHasHighwayColumn(int chunkX, int chunkZ, int x1, int z1, int x2, int z2) {
        int minX = chunkX * 16, maxX = minX + 15, minZ = chunkZ * 16, maxZ = minZ + 15;
        if (maxX < x1 || minX >= x2 || maxZ < z1 || minZ >= z2) {
            return false;
        }
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                if (isHighway(minX + lx, minZ + lz)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean isHighway(int x, int z) {
        return (x >= -1 && x <= 1) || (z >= -1 && z <= 1)
                || Math.abs(x - z) <= 1 || Math.abs(x + z) <= 1;
    }

    private static int overlayHighways(ChunkBlocks blocks, int x1, int z1, int x2, int z2) {
        int modified = 0;
        int baseX = blocks.chunkX() * 16;
        int baseZ = blocks.chunkZ() * 16;
        int minY = blocks.minY();
        for (int lz = 0; lz < 16; lz++) {
            int z = baseZ + lz;
            if (z < z1 || z >= z2) {
                continue;
            }
            for (int lx = 0; lx < 16; lx++) {
                int x = baseX + lx;
                if (x < x1 || x >= x2 || !isHighway(x, z)) {
                    continue;
                }
                int top = blocks.highestBlockY(lx, lz);
                if (top < minY) {
                    continue;
                }
                int surfaceY = top;
                while (surfaceY >= minY && isAboveSurfaceCover(blocks.getLocalBlock(lx, surfaceY, lz))) {
                    surfaceY--;
                }
                if (surfaceY < minY) {
                    continue;
                }
                // Clear everything above the highway surface, then place obsidian.
                for (int y = top; y > surfaceY; y--) {
                    blocks.setLocalBlock(lx, y, lz, AIR);
                }
                blocks.setLocalBlock(lx, surfaceY, lz, OBSIDIAN);
                modified++;
            }
        }
        return modified;
    }

    private static boolean isAboveSurfaceCover(String block) {
        String name = block.substring(block.indexOf(':') + 1);
        return name.equals("air") || name.equals("cave_air") || name.equals("void_air")
                || name.contains("leaves") || name.contains("log") || name.contains("wood")
                || name.contains("sapling") || name.contains("plant") || name.contains("grass")
                || name.contains("fern") || name.contains("flower") || name.contains("tulip")
                || name.contains("bush") || name.contains("vine") || name.contains("snow")
                || name.contains("bamboo") || name.contains("sugar_cane") || name.contains("cactus")
                || name.contains("mushroom") || name.contains("kelp") || name.contains("seagrass")
                || name.contains("crop") || name.contains("wheat") || name.contains("carrots")
                || name.contains("potatoes") || name.contains("beetroots") || name.contains("melon_stem")
                || name.contains("pumpkin_stem") || name.contains("dead_") || name.contains("torchflower")
                || name.contains("pitcher") || name.contains("cocoa") || name.contains("lily_pad")
                || name.contains("azalea") || name.contains("roots") || name.contains("sprouts")
                || name.contains("wart") || name.contains("carpet") || name.contains("moss_carpet")
                || name.equals("hanging_roots") || name.contains("coral_fan") || name.contains("wall_coral_fan");
    }
}
