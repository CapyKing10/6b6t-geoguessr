package dev.geoguessr.core;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.LongArrayTag;
import dev.geoguessr.core.world.ChunkBlocks;
import dev.geoguessr.core.world.WorldLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkBlocksTest {
    @TempDir
    Path tempDir;

    @Test
    void decodesAndMutatesPaletteSections() throws Exception {
        // Everything is air except a single stone block at (5, local y=0, 7): index 117.
        CompoundTag chunk = chunkWithSection(-4, List.of("minecraft:stone", "minecraft:air"), 1, Map.of(117, 0));
        ChunkBlocks blocks = new ChunkBlocks(chunk);
        assertEquals(-64, blocks.minY());
        assertEquals(-49, blocks.maxY());
        assertEquals("minecraft:stone", blocks.getBlock(5, -64, 7));
        assertEquals("minecraft:air", blocks.getBlock(5, -63, 7));
        assertEquals(-64, blocks.highestBlockY(5, 7));

        blocks.setLocalBlock(5, -64, 7, "minecraft:obsidian");
        blocks.setLocalBlock(5, -63, 7, "minecraft:obsidian");
        assertEquals("minecraft:obsidian", blocks.getLocalBlock(5, -64, 7));
        blocks.writeBack();

        ChunkBlocks reread = new ChunkBlocks(Nbt.read(Nbt.write(chunk)));
        assertEquals("minecraft:obsidian", reread.getLocalBlock(5, -64, 7));
        assertEquals("minecraft:obsidian", reread.getLocalBlock(5, -63, 7));
        assertEquals("minecraft:air", reread.getLocalBlock(6, -64, 7));
        assertEquals(-63, reread.highestBlockY(5, 7));
    }

    @Test
    void handlesPalettesLargerThan256Entries() throws Exception {
        List<String> palette = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            palette.add("test:block_" + i);
        }
        CompoundTag big = chunkWithSection(-4, palette, 0, Map.of());
        ChunkBlocks blocks = new ChunkBlocks(big);
        assertEquals("test:block_0", blocks.getBlock(0, -64, 0));
        blocks.setLocalBlock(15, -64, 15, "test:new_block");
        blocks.writeBack();
        ChunkBlocks reread = new ChunkBlocks(Nbt.read(Nbt.write(big)));
        assertEquals("test:new_block", reread.getLocalBlock(15, -64, 15));
        assertEquals("test:block_0", reread.getLocalBlock(14, -64, 15));
    }

    @Test
    void detectsBothWorldLayouts() throws Exception {
        Path legacy = tempDir.resolve("legacy");
        Files.createDirectories(legacy.resolve("region"));
        Files.writeString(legacy.resolve("level.dat"), "stub");
        WorldLayout legacyLayout = WorldLayout.detect(legacy);
        assertFalse(legacyLayout.modern());
        assertEquals(legacy.resolve("region"), legacyLayout.regionDir());
        assertEquals(legacy.resolve("playerdata"), legacyLayout.playerDataDir());

        Path modern = tempDir.resolve("modern");
        Path overworld = modern.resolve("dimensions/minecraft/overworld");
        Files.createDirectories(overworld.resolve("region"));
        Files.writeString(modern.resolve("level.dat"), "stub");
        WorldLayout modernLayout = WorldLayout.detect(modern);
        assertTrue(modernLayout.modern());
        assertEquals(overworld.resolve("region"), modernLayout.regionDir());
        assertEquals(overworld.resolve("entities"), modernLayout.entitiesDir());
        assertEquals(modern.resolve("players/data"), modernLayout.playerDataDir());
        assertEquals(modern.resolve("data"), modernLayout.dataDir());
    }

    private static CompoundTag chunkWithSection(int sectionY, List<String> palette, int defaultState, Map<Integer, Integer> overrides) {
        CompoundTag section = new CompoundTag();
        section.putByte("Y", (byte) sectionY);
        CompoundTag blockStates = new CompoundTag();
        ListTag paletteList = new ListTag(Nbt.Type.COMPOUND);
        for (String name : palette) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", name);
            paletteList.add(entry);
        }
        blockStates.put("palette", paletteList);
        if (palette.size() > 1) {
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            long[] data = new long[(int) Math.ceil(4096.0 * bits / 64.0)];
            for (int i = 0; i < 4096; i++) {
                setPacked(data, bits, i, defaultState);
            }
            for (Map.Entry<Integer, Integer> override : overrides.entrySet()) {
                setPacked(data, bits, override.getKey(), override.getValue());
            }
            blockStates.put("data", new LongArrayTag(data));
        }
        section.put("block_states", blockStates);
        CompoundTag chunk = new CompoundTag();
        chunk.putInt("DataVersion", 4671);
        chunk.putInt("xPos", 0);
        chunk.putInt("zPos", 0);
        ListTag sections = new ListTag(Nbt.Type.COMPOUND);
        sections.add(section);
        chunk.put("sections", sections);
        return chunk;
    }

    private static void setPacked(long[] data, int bits, int index, int value) {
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
}
