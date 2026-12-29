package dev.geoguessr.core;

import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionFileTest {
    @TempDir
    Path tempDir;

    @Test
    void chunkNbtRoundTripsThroughAllTagTypes() throws Exception {
        CompoundTag root = new CompoundTag();
        root.putByte("byte", (byte) -5);
        root.putShort("short", (short) 1234);
        root.putInt("int", 0x12345678);
        root.putLong("long", -1234567890123L);
        root.putFloat("float", 1.5f);
        root.putDouble("double", -2.25);
        root.putString("string", "hello world");
        root.put("byteArray", new Nbt.ByteArrayTag(new byte[]{1, 2, 3}));
        root.put("intArray", new Nbt.IntArrayTag(new int[]{7, 8, 9}));
        root.put("longArray", new Nbt.LongArrayTag(new long[]{10L, 11L}));
        Nbt.CompoundTag nested = new Nbt.CompoundTag();
        nested.putString("name", "minecraft:stone");
        Nbt.ListTag list = new Nbt.ListTag(Nbt.Type.COMPOUND);
        list.add(nested);
        root.put("list", list);
        root.put("emptyList", new Nbt.ListTag(Nbt.Type.END));

        CompoundTag reread = Nbt.read(Nbt.write(root));

        assertEquals((byte) -5, ((Nbt.ByteTag) reread.get("byte")).value);
        assertEquals((short) 1234, ((Nbt.ShortTag) reread.get("short")).value);
        assertEquals(0x12345678, ((Nbt.IntTag) reread.get("int")).value);
        assertEquals(-1234567890123L, ((Nbt.LongTag) reread.get("long")).value);
        assertEquals(1.5f, ((Nbt.FloatTag) reread.get("float")).value);
        assertEquals(-2.25, ((Nbt.DoubleTag) reread.get("double")).value);
        assertEquals("hello world", reread.getString("string", ""));
        assertArrayEquals(new byte[]{1, 2, 3}, ((Nbt.ByteArrayTag) reread.get("byteArray")).value);
        assertArrayEquals(new int[]{7, 8, 9}, reread.getIntArray("intArray"));
        assertArrayEquals(new long[]{10L, 11L}, ((Nbt.LongArrayTag) reread.get("longArray")).value);
        assertEquals("minecraft:stone", ((CompoundTag) reread.getList("list").get(0)).getString("name", ""));
        assertEquals(Nbt.Type.END, reread.getList("emptyList").elementType());
        assertEquals(0, reread.getList("emptyList").size());
    }

    @Test
    void regionRoundTripPreservesChunksAndCoordinates() throws Exception {
        RegionFile region = new RegionFile(-2, 3);
        CompoundTag chunkA = new CompoundTag();
        chunkA.putInt("xPos", -33);
        chunkA.putInt("zPos", 100);
        chunkA.putString("note", "alpha");
        CompoundTag chunkB = new CompoundTag();
        chunkB.putInt("xPos", -64);
        chunkB.putInt("zPos", 127);
        chunkB.putString("note", "beta");
        region.putNbt(31, 4, chunkA);   // -33 & 31 = 31
        region.putNbt(0, 31, chunkB);
        Path file = tempDir.resolve("r.-2.3.mca");
        region.write(file);

        assertTrue(Files.size(file) >= RegionFile.SECTOR_BYTES * 2);
        RegionFile reread = RegionFile.read(file);
        assertEquals(-2, reread.regionX());
        assertEquals(3, reread.regionZ());
        assertEquals(2, reread.chunks().size());
        CompoundTag readA = reread.readNbt(31, 4);
        assertNotNull(readA);
        assertEquals(-33, readA.getInt("xPos", 0));
        assertEquals("alpha", readA.getString("note", ""));
        CompoundTag readB = reread.readNbt(0, 31);
        assertNotNull(readB);
        assertEquals(127, readB.getInt("zPos", 0));
        assertEquals("beta", readB.getString("note", ""));
        assertNull(reread.readNbt(5, 5));

        reread.remove(0, 31);
        Path second = tempDir.resolve("edited").resolve("r.-2.3.mca");
        reread.write(second);
        RegionFile again = RegionFile.read(second);
        assertEquals(1, again.chunks().size());
        assertNotNull(again.readNbt(31, 4));
    }

    @Test
    void largeChunkSpansMultipleSectors() throws Exception {
        RegionFile region = new RegionFile(0, 0);
        CompoundTag big = new CompoundTag();
        byte[] noise = new byte[20_000];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = (byte) (i * 31 + 7);
        }
        big.put("blob", new Nbt.ByteArrayTag(noise));
        big.putInt("after", 42);
        region.putNbt(1, 2, big);
        Path file = tempDir.resolve("r.0.0.mca");
        region.write(file);

        // Verify the on-disk Anvil contract: length counts compression byte + payload and
        // the header's sector count fits 4 + length without being larger than necessary.
        byte[] raw = Files.readAllBytes(file);
        int index = RegionFile.index(1, 2);
        int location = java.nio.ByteBuffer.wrap(raw).getInt(index * 4);
        int offset = location >>> 8;
        int sectors = location & 0xFF;
        int length = java.nio.ByteBuffer.wrap(raw, offset * RegionFile.SECTOR_BYTES, 4).getInt();
        int storedBytes = region.chunks().get(index).compressed().length;
        assertEquals(storedBytes + 1, length);
        assertTrue(4 + length <= sectors * RegionFile.SECTOR_BYTES);
        assertTrue(4 + length > (sectors - 1) * RegionFile.SECTOR_BYTES);

        RegionFile reread = RegionFile.read(file);
        CompoundTag read = reread.readNbt(1, 2);
        assertArrayEquals(noise, ((Nbt.ByteArrayTag) read.get("blob")).value);
        assertEquals(42, read.getInt("after", 0));
    }

    @Test
    void rejectsTruncatedRegionAndUnknownCompression() throws Exception {
        Path bad = tempDir.resolve("r.0.0.mca");
        Files.write(bad, new byte[10]);
        assertThrows(Exception.class, () -> RegionFile.read(bad));
        assertThrows(Exception.class, () -> RegionFile.decompress(99, new byte[]{1, 2}));
    }
}
