package dev.geoguessr.core.world;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.ByteTag;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.LongArrayTag;
import dev.geoguessr.core.nbt.Nbt.StringTag;
import dev.geoguessr.core.nbt.Nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decoded block-state access for one chunk (1.18+ section palette format).
 * Supports reading and mutating blocks; call {@link #writeBack()} before saving.
 */
public final class ChunkBlocks {
    public static final String AIR = "minecraft:air";

    private static final class Section {
        final int sectionY;
        final CompoundTag nbt;
        final List<String> palette = new ArrayList<>();
        final List<CompoundTag> paletteTags = new ArrayList<>();
        final int[] states = new int[4096];
        boolean dirty;

        Section(int sectionY, CompoundTag nbt) {
            this.sectionY = sectionY;
            this.nbt = nbt;
        }
    }

    private final CompoundTag chunk;
    private final int chunkX;
    private final int chunkZ;
    private final Map<Integer, Section> sections = new HashMap<>();
    private final Map<String, Integer> nameIds = new HashMap<>();
    private final Map<Integer, String> idNames = new HashMap<>();
    private int minSectionY = Integer.MAX_VALUE;
    private int maxSectionY = Integer.MIN_VALUE;

    public ChunkBlocks(CompoundTag chunk) {
        this.chunk = chunk;
        this.chunkX = chunk.getInt("xPos", 0);
        this.chunkZ = chunk.getInt("zPos", 0);
        ListTag sectionList = chunk.getList("sections");
        if (sectionList == null) {
            return;
        }
        for (Tag tag : sectionList.values()) {
            if (!(tag instanceof CompoundTag sectionNbt) || !sectionNbt.contains("block_states")) {
                continue;
            }
            Tag yTag = sectionNbt.get("Y");
            if (!(yTag instanceof ByteTag byteY)) {
                continue;
            }
            Section section = new Section(byteY.value, sectionNbt);
            decode(section);
            sections.put(section.sectionY, section);
            minSectionY = Math.min(minSectionY, section.sectionY);
            maxSectionY = Math.max(maxSectionY, section.sectionY);
        }
    }

    public CompoundTag chunk() { return chunk; }
    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public int minY() { return minSectionY == Integer.MAX_VALUE ? 0 : minSectionY * 16; }
    public int maxY() { return maxSectionY == Integer.MIN_VALUE ? 0 : maxSectionY * 16 + 15; }

    public String getBlock(int globalX, int y, int globalZ) {
        Section section = sections.get(Math.floorDiv(y, 16));
        if (section == null) {
            return AIR;
        }
        int id = section.states[index(globalX & 15, y & 15, globalZ & 15)];
        return section.palette.get(id);
    }

    public String getLocalBlock(int localX, int y, int localZ) {
        return getBlock(chunkX * 16 + localX, y, chunkZ * 16 + localZ);
    }

    public void setLocalBlock(int localX, int y, int localZ, String blockName) {
        Section section = sections.get(Math.floorDiv(y, 16));
        if (section == null) {
            throw new IllegalArgumentException("No section for y=" + y + " in chunk " + chunkX + "," + chunkZ);
        }
        int paletteIndex = section.palette.indexOf(blockName);
        if (paletteIndex < 0) {
            paletteIndex = section.palette.size();
            section.palette.add(blockName);
            CompoundTag paletteTag = new CompoundTag();
            paletteTag.putString("Name", blockName);
            section.paletteTags.add(paletteTag);
        }
        int index = index(localX & 15, y & 15, localZ & 15);
        if (section.states[index] != paletteIndex) {
            section.states[index] = paletteIndex;
            section.dirty = true;
        }
    }

    /** Highest non-air block in a column, or minY-1 if the column is empty. */
    public int highestBlockY(int localX, int localZ) {
        for (int sectionY = maxSectionY; sectionY >= minSectionY; sectionY--) {
            Section section = sections.get(sectionY);
            if (section == null) {
                continue;
            }
            for (int y = 15; y >= 0; y--) {
                if (!AIR.equals(section.palette.get(section.states[index(localX & 15, y, localZ & 15)]))) {
                    return sectionY * 16 + y;
                }
            }
        }
        return minY() - 1;
    }

    public boolean isEmptyColumn(int localX, int localZ) {
        return highestBlockY(localX, localZ) < minY();
    }

    /** Writes all dirty sections back into the chunk NBT. */
    public void writeBack() {
        for (Section section : sections.values()) {
            if (!section.dirty) {
                continue;
            }
            // Compact the palette to blocks actually present.
            LinkedHashMap<String, Integer> newIds = new LinkedHashMap<>();
            List<CompoundTag> newPalette = new ArrayList<>();
            int[] remap = new int[section.palette.size()];
            for (int oldId = 0; oldId < remap.length; oldId++) {
                Integer newId = newIds.get(section.palette.get(oldId));
                if (newId == null) {
                    newId = newIds.size();
                    newIds.put(section.palette.get(oldId), newId);
                    newPalette.add(section.paletteTags.get(oldId));
                }
                remap[oldId] = newId;
            }
            int size = newIds.size();
            int bits = Math.max(4, bitsFor(size));
            long[] data = new long[encodedLength(4096, bits)];
            for (int i = 0; i < 4096; i++) {
                setPacked(data, bits, i, remap[section.states[i]]);
            }
            CompoundTag blockStates = new CompoundTag();
            ListTag paletteList = new ListTag(Nbt.Type.COMPOUND);
            paletteList.values().addAll(newPalette);
            blockStates.put("palette", paletteList);
            if (size > 1) {
                blockStates.put("data", new LongArrayTag(data));
            }
            section.nbt.put("block_states", blockStates);
            section.dirty = false;
        }
    }

    private void decode(Section section) {
        CompoundTag blockStates = section.nbt.getCompound("block_states");
        ListTag paletteList = blockStates.getList("palette");
        if (paletteList == null || paletteList.isEmpty()) {
            section.palette.add(AIR);
            section.paletteTags.add(new CompoundTag().putString("Name", AIR));
            return;
        }
        for (Tag tag : paletteList.values()) {
            CompoundTag entry = (CompoundTag) tag;
            section.palette.add(entry.getString("Name", AIR));
            section.paletteTags.add(entry);
        }
        int paletteSize = section.palette.size();
        if (paletteSize == 1) {
            return;
        }
        Tag dataTag = blockStates.get("data");
        if (!(dataTag instanceof LongArrayTag longArray)) {
            return;
        }
        int bits = Math.max(4, bitsFor(paletteSize));
        long[] data = longArray.value;
        int mask = (1 << bits) - 1;
        for (int i = 0; i < 4096; i++) {
            section.states[i] = getPacked(data, bits, mask, i);
        }
    }

    private static int getPacked(long[] data, int bits, int mask, int index) {
        if (bits <= 8) {
            int valuesPerLong = 64 / bits;
            long value = data[index / valuesPerLong];
            return (int) ((value >>> ((index % valuesPerLong) * bits)) & mask);
        }
        long bitIndex = (long) index * bits;
        int longIndex = (int) (bitIndex >>> 6);
        int offset = (int) (bitIndex & 63);
        long value = data[longIndex] >>> offset;
        if (offset + bits > 64) {
            value |= data[longIndex + 1] << (64 - offset);
        }
        return (int) (value & mask);
    }

    private static void setPacked(long[] data, int bits, int index, int value) {
        if (bits <= 8) {
            int valuesPerLong = 64 / bits;
            int longIndex = index / valuesPerLong;
            int offset = (index % valuesPerLong) * bits;
            long mask = ((1L << bits) - 1) << offset;
            data[longIndex] = (data[longIndex] & ~mask) | (((long) value << offset) & mask);
            return;
        }
        long bitIndex = (long) index * bits;
        int longIndex = (int) (bitIndex >>> 6);
        int offset = (int) (bitIndex & 63);
        long mask = ((1L << bits) - 1) << offset;
        data[longIndex] = (data[longIndex] & ~mask) | (((long) value << offset) & mask);
        if (offset + bits > 64) {
            int highBits = offset + bits - 64;
            long highMask = (1L << highBits) - 1;
            data[longIndex + 1] = (data[longIndex + 1] & ~highMask) | (((long) value >>> (64 - offset)) & highMask);
        }
    }

    private static int bitsFor(int paletteSize) {
        return 32 - Integer.numberOfLeadingZeros(Math.max(1, paletteSize - 1));
    }

    private static int encodedLength(int count, int bits) {
        if (bits <= 8) {
            int valuesPerLong = 64 / bits;
            return (count + valuesPerLong - 1) / valuesPerLong;
        }
        return (int) (((long) count * bits + 63) / 64);
    }

    private static int index(int localX, int localY, int localZ) {
        return (localY << 8) | (localZ << 4) | localX;
    }

    /** Stable global-ish block id helper for callers that want cheap comparisons instead of strings. */
    public int internId(String blockName) {
        return nameIds.computeIfAbsent(blockName, key -> {
            int id = idNames.size();
            idNames.put(id, key);
            return id;
        });
    }

    public String nameOf(int id) {
        return idNames.get(id);
    }
}
