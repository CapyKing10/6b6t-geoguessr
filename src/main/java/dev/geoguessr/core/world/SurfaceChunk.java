package dev.geoguessr.core.world;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.ByteTag;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.LongArrayTag;
import dev.geoguessr.core.nbt.Nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lightweight column sampler for one chunk. Unlike {@link ChunkBlocks} it does
 * not decode whole sections: packed palette entries are read only for the
 * columns/y values actually queried. Used by the map renderer and spot finder.
 */
public final class SurfaceChunk {
    private static final class Section {
        int y;
        List<String> palette;
        long[] data;
        int bits;
        String single; // non-null when the palette has a single entry (no data array)
    }

    private final List<Section> sections = new ArrayList<>();
    private final int minSectionY;
    private final int maxSectionY;

    public SurfaceChunk(CompoundTag chunk) {
        ListTag sectionList = chunk.getList("sections");
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        if (sectionList != null) {
            for (Tag tag : sectionList.values()) {
                if (!(tag instanceof CompoundTag sectionNbt)) {
                    continue;
                }
                Tag yTag = sectionNbt.get("Y");
                if (!(yTag instanceof ByteTag byteY)) {
                    continue;
                }
                CompoundTag blockStates = sectionNbt.getCompound("block_states");
                if (blockStates == null) {
                    continue;
                }
                ListTag paletteList = blockStates.getList("palette");
                if (paletteList == null || paletteList.isEmpty()) {
                    continue;
                }
                Section section = new Section();
                section.y = byteY.value;
                section.palette = new ArrayList<>(paletteList.size());
                for (Tag entry : paletteList.values()) {
                    section.palette.add(((CompoundTag) entry).getString("Name", ChunkBlocks.AIR));
                }
                if (section.palette.size() == 1) {
                    section.single = section.palette.get(0);
                } else {
                    Tag dataTag = blockStates.get("data");
                    if (dataTag instanceof LongArrayTag longs) {
                        section.data = longs.value;
                        section.bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(section.palette.size() - 1));
                    } else {
                        section.single = section.palette.get(0);
                    }
                }
                sections.add(section);
                min = Math.min(min, section.y);
                max = Math.max(max, section.y);
            }
        }
        sections.sort(Comparator.comparingInt((Section s) -> s.y).reversed());
        this.minSectionY = min == Integer.MAX_VALUE ? 0 : min;
        this.maxSectionY = max == Integer.MIN_VALUE ? -1 : max;
    }

    public int minY() { return minSectionY * 16; }
    public int maxY() { return maxSectionY * 16 + 15; }

    /** Highest non-air block in a local column, or {@link #minY()}-1 if the column is empty. */
    public int highestY(int localX, int localZ) {
        for (Section section : sections) {
            if (section.single != null) {
                if (!isAir(section.single)) {
                    return section.y * 16 + 15;
                }
                continue;
            }
            for (int ly = 15; ly >= 0; ly--) {
                if (!isAir(section.palette.get(paletteIndex(section, localX, ly, localZ)))) {
                    return section.y * 16 + ly;
                }
            }
        }
        return minY() - 1;
    }

    /** Block name at a local position; air when the section/block is absent. */
    public String blockAt(int localX, int y, int localZ) {
        int sectionY = Math.floorDiv(y, 16);
        for (Section section : sections) {
            if (section.y == sectionY) {
                if (section.single != null) {
                    return section.single;
                }
                return section.palette.get(paletteIndex(section, localX, y & 15, localZ));
            }
            if (section.y < sectionY) {
                break;
            }
        }
        return ChunkBlocks.AIR;
    }

    private static int paletteIndex(Section section, int lx, int ly, int lz) {
        long[] data = section.data;
        if (data == null) {
            return 0;
        }
        int index = ((ly & 15) << 8) | ((lz & 15) << 4) | (lx & 15);
        int bits = section.bits;
        int mask = (1 << bits) - 1;
        if (bits <= 8) {
            int perLong = 64 / bits;
            return (int) ((data[index / perLong] >>> ((index % perLong) * bits)) & mask);
        }
        long bitIndex = (long) index * bits;
        int longIndex = (int) (bitIndex >>> 6);
        int offset = (int) (bitIndex & 63);
        long value = data[longIndex] >>> offset;
        if (offset + bits > 64 && longIndex + 1 < data.length) {
            value |= data[longIndex + 1] << (64 - offset);
        }
        return (int) (value & mask);
    }

    public static boolean isAir(String block) {
        return ChunkBlocks.AIR.equals(block) || "minecraft:cave_air".equals(block) || "minecraft:void_air".equals(block);
    }
}
