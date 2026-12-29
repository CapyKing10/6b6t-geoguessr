package dev.geoguessr.core;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.DoubleTag;
import dev.geoguessr.core.nbt.Nbt.IntArrayTag;
import dev.geoguessr.core.nbt.Nbt.IntTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rewrites every absolute position in chunk, entity and level NBT. All methods
 * mutate the passed compound in place. Local coordinates (section blocks,
 * heightmaps, biomes, post-processing) are intentionally left untouched.
 */
public final class Relocator {
    private Relocator() {
    }

    private static final String[] BLOCK_POSITION_LISTS = {
            "block_entities", "Entities", "TileEntities", "block_ticks", "fluid_ticks",
            "scheduled_ticks", "TileTicks", "LiquidTicks"
    };

    /** Relocates a chunk payload (the compound inside region/). */
    public static void relocateChunk(CompoundTag chunk, CoordinateShift shift) {
        if (chunk.contains("xPos")) {
            chunk.putInt("xPos", shift.shiftChunkX(valueAsInt(chunk.get("xPos"))));
        }
        if (chunk.contains("zPos")) {
            chunk.putInt("zPos", shift.shiftChunkZ(valueAsInt(chunk.get("zPos"))));
        }
        for (String key : BLOCK_POSITION_LISTS) {
            relocatePositionList(chunk.getList(key), shift);
        }
        // Legacy pre-1.17 entity list inside the chunk.
        relocateEntities(chunk.getList("Entities"), shift);
        CompoundTag structures = chunk.getCompound("structures");
        if (structures != null) {
            relocateStructures(structures, shift);
        }
        // 1.21.5+ keeps target block info for blocks placed below y=0 during retrogen.
        CompoundTag retro = chunk.getCompound("below_zero_retrogen");
        if (retro != null) {
            relocateIntArrayKey(retro, "target_block", shift);
        }
    }

    /** Relocates the root compound stored in an entities/*.mca chunk. */
    public static void relocateEntityChunk(CompoundTag root, CoordinateShift shift) {
        int[] position = root.getIntArray("Position");
        if (position != null && position.length >= 2) {
            // The entity-chunk "Position" is the chunk position in some data versions.
            if (Math.abs(position[0]) <= 1_875_000 && Math.abs(position[1]) <= 1_875_000) {
                if (position.length == 2) {
                    root.putIntArray("Position", new int[]{shift.shiftChunkX(position[0]), shift.shiftChunkZ(position[1])});
                }
            }
        }
        relocateEntities(root.getList("Entities"), shift);
    }

    /** Relocates all entity compounds in a list. */
    public static void relocateEntities(ListTag entities, CoordinateShift shift) {
        if (entities == null) {
            return;
        }
        for (Tag tag : entities.values()) {
            if (tag instanceof CompoundTag entity) {
                relocateEntity(entity, shift);
            }
        }
    }

    /** Relocates one entity compound, including nested absolute block positions (brain memories, leash). */
    public static void relocateEntity(CompoundTag entity, CoordinateShift shift) {
        relocatePosList(entity.get("Pos"), shift);
        relocateBlockPosField(entity, "TilePos", shift);
        if (entity.contains("TileX")) {
            entity.putInt("TileX", shift.shiftBlockX(valueAsInt(entity.get("TileX"))));
        }
        if (entity.contains("TileZ")) {
            entity.putInt("TileZ", shift.shiftBlockZ(valueAsInt(entity.get("TileZ"))));
        }
        CompoundTag leash = entity.getCompound("leash");
        if (leash != null) {
            if (leash.contains("X")) leash.putInt("X", shift.shiftBlockX(valueAsInt(leash.get("X"))));
            if (leash.contains("Z")) leash.putInt("Z", shift.shiftBlockZ(valueAsInt(leash.get("Z"))));
        }
        relocateNestedBlockPositions(entity, shift, 0);
    }

    /**
     * Relocates level.dat, installs the drop point as world spawn, clears player
     * data and installs the void generator. spawnX/Y/Z are the final relocated
     * block coordinates of the drop point.
     */
    public static void relocateLevelData(CompoundTag root, CoordinateShift shift, int spawnX, int spawnY, int spawnZ,
                                         String levelName, long fakeSeed) {
        CompoundTag data = root.getOrCreateCompound("Data");
        // 1.21.11 stores the spawn as Data.spawn = {pos:[x,y,z], yaw, pitch, dimension}.
        CompoundTag spawn = data.getCompound("spawn");
        if (spawn != null) {
            spawn.putIntArray("pos", new int[]{spawnX, spawnY, spawnZ});
            spawn.putFloat("yaw", 0.0f);
            spawn.putFloat("pitch", 0.0f);
            spawn.putString("dimension", "minecraft:overworld");
        }
        // Older level.dat versions (and synthesized test data) use SpawnX/Y/Z.
        if (data.contains("SpawnX") || data.contains("SpawnY") || data.contains("SpawnZ")) {
            data.putInt("SpawnX", spawnX);
            data.putInt("SpawnY", spawnY);
            data.putInt("SpawnZ", spawnZ);
        }
        data.putInt("GameType", 2); // adventure mode for standalone loading as well
        data.putString("LevelName", levelName);
        data.remove("Player");
        data.remove("singleplayer_uuid");
        data.remove("ScheduledEvents");
        data.remove("CustomBossEvents");
        CompoundTag worldBorder = data.getCompound("WorldBorder");
        if (worldBorder != null) {
            worldBorder.putDouble("CenterX", doubleValue(worldBorder, "CenterX", 0.0) + shift.blockDx());
            worldBorder.putDouble("CenterZ", doubleValue(worldBorder, "CenterZ", 0.0) + shift.blockDz());
        }
        CompoundTag worldGen = data.getCompound("WorldGenSettings");
        if (worldGen != null) {
            worldGen.putLong("seed", fakeSeed);
            CompoundTag dimensions = worldGen.getCompound("dimensions");
            if (dimensions != null) {
                for (String key : new ArrayList<>(dimensions.keys())) {
                    if (!key.equals("minecraft:overworld")) {
                        dimensions.remove(key);
                    }
                }
                CompoundTag overworld = dimensions.getOrCreateCompound("minecraft:overworld");
                overworld.put("generator", voidGenerator());
            }
        }
    }

    /** A superflat generator with no layers and the void biome: ungenerated chunks stay empty. */
    public static CompoundTag voidGenerator() {
        CompoundTag generator = new CompoundTag();
        generator.putString("type", "minecraft:flat");
        CompoundTag settings = new CompoundTag();
        settings.putString("biome", "minecraft:the_void");
        settings.putBoolean("features", false);
        settings.putBoolean("lakes", false);
        settings.put("layers", new ListTag(Nbt.Type.COMPOUND));
        settings.put("structure_overrides", new ListTag(Nbt.Type.STRING));
        generator.put("settings", settings);
        return generator;
    }

    private static void relocateStructures(CompoundTag structures, CoordinateShift shift) {
        // 1.21.x: structures.References.<structure_id> = long[] of packed chunk positions.
        CompoundTag references = structures.getCompound("References");
        if (references != null) {
            for (String key : references.keys()) {
                Tag tag = references.get(key);
                if (tag instanceof Nbt.LongArrayTag longs) {
                    long[] shifted = new long[longs.value.length];
                    for (int i = 0; i < shifted.length; i++) {
                        long packed = longs.value[i];
                        int cx = (int) packed;
                        int cz = (int) (packed >> 32);
                        shifted[i] = packChunkPos(shift.shiftChunkX(cx), shift.shiftChunkZ(cz));
                    }
                    references.put(key, new Nbt.LongArrayTag(shifted));
                }
            }
        }
        CompoundTag starts = structures.getCompound("starts");
        if (starts == null) {
            return;
        }
        for (String key : starts.keys()) {
            Tag tag = starts.get(key);
            if (tag instanceof CompoundTag start) {
                relocateStructurePiece(start, shift, true);
            }
        }
    }

    private static void relocateStructurePiece(CompoundTag piece, CoordinateShift shift, boolean isStart) {
        if (piece.contains("ChunkX")) piece.putInt("ChunkX", shift.shiftChunkX(valueAsInt(piece.get("ChunkX"))));
        if (piece.contains("ChunkZ")) piece.putInt("ChunkZ", shift.shiftChunkZ(valueAsInt(piece.get("ChunkZ"))));
        if (piece.contains("chunkX")) piece.putInt("chunkX", shift.shiftChunkX(valueAsInt(piece.get("chunkX"))));
        if (piece.contains("chunkZ")) piece.putInt("chunkZ", shift.shiftChunkZ(valueAsInt(piece.get("chunkZ"))));
        // 1.21.x template pieces store their target block position as TPX/TPY/TPZ ints.
        if (piece.contains("TPX")) piece.putInt("TPX", shift.shiftBlockX(valueAsInt(piece.get("TPX"))));
        if (piece.contains("TPZ")) piece.putInt("TPZ", shift.shiftBlockZ(valueAsInt(piece.get("TPZ"))));
        relocateBox(piece, "BB", shift);
        relocateBox(piece, "bb", shift);
        relocateBlockPosField(piece, "Position", shift);
        relocateBlockPosField(piece, "pos", shift);
        relocateIntArrayKey(piece, "beard", shift);
        ListTag children = piece.getList("Children");
        if (children != null) {
            for (Tag child : children.values()) {
                if (child instanceof CompoundTag compound) {
                    relocateStructurePiece(compound, shift, false);
                }
            }
        }
        ListTag junctions = piece.getList("junctions");
        if (junctions != null) {
            for (Tag junction : junctions.values()) {
                if (junction instanceof CompoundTag compound) {
                    relocateBlockPosField(compound, "source_pos", shift);
                    relocateBlockPosField(compound, "target_pos", shift);
                }
            }
        }
        if (isStart) {
            CompoundTag references = piece.getCompound("references");
            if (references != null) {
                CompoundTag rewritten = new CompoundTag();
                for (Map.Entry<String, Tag> entry : references.entries().entrySet()) {
                    long packed;
                    try {
                        packed = Long.parseLong(entry.getKey());
                    } catch (NumberFormatException e) {
                        rewritten.put(entry.getKey(), entry.getValue());
                        continue;
                    }
                    int cx = (int) packed;
                    int cz = (int) (packed >> 32);
                    long shifted = packChunkPos(shift.shiftChunkX(cx), shift.shiftChunkZ(cz));
                    rewritten.put(Long.toString(shifted), entry.getValue());
                }
                piece.put("references", rewritten);
            }
        }
    }

    private static long packChunkPos(int x, int z) {
        return (long) x & 0xFFFFFFFFL | ((long) z & 0xFFFFFFFFL) << 32;
    }

    private static void relocateBox(CompoundTag compound, String key, CoordinateShift shift) {
        int[] box = compound.getIntArray(key);
        if (box == null || box.length != 6) {
            return;
        }
        int[] shifted = box.clone();
        shifted[0] = shift.shiftBlockX(box[0]);
        shifted[2] = shift.shiftBlockZ(box[2]);
        shifted[3] = shift.shiftBlockX(box[3]);
        shifted[5] = shift.shiftBlockZ(box[5]);
        compound.putIntArray(key, shifted);
    }

    /** Shifts a compound's "x"/"z" ints, as used by block entities and tick entries. */
    public static void relocatePositionList(ListTag list, CoordinateShift shift) {
        if (list == null) {
            return;
        }
        for (Tag tag : list.values()) {
            if (!(tag instanceof CompoundTag compound)) {
                continue;
            }
            if (compound.contains("x")) compound.putInt("x", shift.shiftBlockX(valueAsInt(compound.get("x"))));
            if (compound.contains("z")) compound.putInt("z", shift.shiftBlockZ(valueAsInt(compound.get("z"))));
            // Some data versions use capitalized X/Z for scheduled ticks.
            if (compound.contains("X") && compound.contains("Z")) {
                compound.putInt("X", shift.shiftBlockX(valueAsInt(compound.get("X"))));
                compound.putInt("Z", shift.shiftBlockZ(valueAsInt(compound.get("Z"))));
            }
        }
    }

    private static void relocatePosList(Tag tag, CoordinateShift shift) {
        if (!(tag instanceof ListTag list) || list.size() != 3) {
            return;
        }
        double x = numberAt(list, 0);
        double z = numberAt(list, 2);
        if (Double.isNaN(x) || Double.isNaN(z)) {
            return;
        }
        list.values().set(0, new DoubleTag(x + shift.blockDx()));
        list.values().set(2, new DoubleTag(z + shift.blockDz()));
    }

    private static double numberAt(ListTag list, int index) {
        Tag tag = list.get(index);
        if (tag instanceof DoubleTag d) return d.value;
        if (tag instanceof Nbt.FloatTag f) return f.value;
        if (tag instanceof IntTag i) return i.value;
        return Double.NaN;
    }

    private static void relocateBlockPosField(CompoundTag compound, String key, CoordinateShift shift) {
        relocateIntArrayKey(compound, key, shift);
    }

    private static void relocateIntArrayKey(CompoundTag compound, String key, CoordinateShift shift) {
        int[] pos = compound.getIntArray(key);
        if (pos == null || pos.length != 3) {
            return;
        }
        compound.putIntArray(key, new int[]{shift.shiftBlockX(pos[0]), pos[1], shift.shiftBlockZ(pos[2])});
    }

    /** Handles brain memories (value.pos as an int[3]) and other nested structures. */
    private static void relocateNestedBlockPositions(CompoundTag compound, CoordinateShift shift, int depth) {
        if (depth > 32) {
            return;
        }
        for (Map.Entry<String, Tag> entry : new ArrayList<>(compound.entries().entrySet())) {
            Tag value = entry.getValue();
            String key = entry.getKey();
            if (value instanceof IntArrayTag array && array.value.length == 3
                    && (key.equals("pos") || key.equals("Pos") || key.equals("blockPos") || key.equals("BlockPos"))) {
                compound.putIntArray(key, new int[]{
                        shift.shiftBlockX(array.value[0]), array.value[1], shift.shiftBlockZ(array.value[2])
                });
            } else if (value instanceof CompoundTag child) {
                relocateNestedBlockPositions(child, shift, depth + 1);
            } else if (value instanceof ListTag list) {
                for (Tag element : list.values()) {
                    if (element instanceof CompoundTag child) {
                        relocateNestedBlockPositions(child, shift, depth + 1);
                    }
                }
            }
        }
    }

    private static int valueAsInt(Tag tag) {
        if (tag instanceof IntTag i) return i.value;
        if (tag instanceof Nbt.ShortTag s) return s.value;
        if (tag instanceof Nbt.ByteTag b) return b.value;
        if (tag instanceof Nbt.LongTag l) return (int) l.value;
        throw new IllegalArgumentException("Expected numeric tag, got " + (tag == null ? "null" : tag.type()));
    }

    private static double doubleValue(CompoundTag compound, String key, double fallback) {
        Tag tag = compound.get(key);
        return tag instanceof Nbt.DoubleTag d ? d.value : fallback;
    }
}
