package dev.geoguessr.core;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.DoubleTag;
import dev.geoguessr.core.nbt.Nbt.IntArrayTag;
import dev.geoguessr.core.nbt.Nbt.IntTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelocatorTest {
    private static final CoordinateShift SHIFT = CoordinateShift.ofRegions(7, -3); // +3584, -1536 blocks

    @Test
    void regionShiftIsWholeRegionsAndChunkAligned() {
        assertTrue(SHIFT.isRegionAligned());
        assertEquals(3584, SHIFT.blockDx());
        assertEquals(-1536, SHIFT.blockDz());
        assertEquals(224, SHIFT.chunkDx());
        assertEquals(-96, SHIFT.chunkDz());
        assertEquals(SHIFT, CoordinateShift.ofBlocks(3584, -1536));
    }

    @Test
    void relocatesChunkCoordinatesBlockEntitiesAndTicks() throws Exception {
        CompoundTag chunk = sampleChunk(10, -20);

        Relocator.relocateChunk(chunk, SHIFT);

        assertEquals(234, chunk.getInt("xPos", 0));
        assertEquals(-116, chunk.getInt("zPos", 0));

        CompoundTag blockEntity = (CompoundTag) chunk.getList("block_entities").get(0);
        assertEquals(10 * 16 + 3 + 3584, blockEntity.getInt("x", 0));
        assertEquals(70, blockEntity.getInt("y", 0));
        assertEquals(-20 * 16 + 4 - 1536, blockEntity.getInt("z", 0));

        CompoundTag blockTick = (CompoundTag) chunk.getList("block_ticks").get(0);
        assertEquals(10 * 16 + 1 + 3584, blockTick.getInt("x", 0));
        assertEquals(-20 * 16 + 2 - 1536, blockTick.getInt("z", 0));
        assertEquals(40, blockTick.getInt("t", 0));

        CompoundTag fluidTick = (CompoundTag) chunk.getList("fluid_ticks").get(0);
        assertEquals(10 * 16 + 5 + 3584, fluidTick.getInt("x", 0));
        assertEquals(-20 * 16 + 6 - 1536, fluidTick.getInt("z", 0));

        // Local data stays untouched.
        CompoundTag section = (CompoundTag) chunk.getList("sections").get(0);
        assertEquals((byte) -4, ((Nbt.ByteTag) section.get("Y")).value);
    }

    @Test
    void relocatesStructureStartsChildrenAndReferences() {
        CompoundTag chunk = sampleChunk(2, 3);
        long refKey = pack(2, 3);
        long negativeRefKey = pack(-1, -2);
        Relocator.relocateChunk(chunk, SHIFT);

        CompoundTag structures = chunk.getCompound("structures");
        CompoundTag start = structures.getCompound("starts").getCompound("minecraft:village_plains");
        assertEquals(2 + SHIFT.chunkDx(), start.getInt("ChunkX", 0));
        assertEquals(3 + SHIFT.chunkDz(), start.getInt("ChunkZ", 0));
        int[] box = start.getIntArray("BB");
        assertEquals(2 * 16 + SHIFT.blockDx(), box[0]);
        assertEquals(3 * 16 + SHIFT.blockDz(), box[2]);
        assertEquals(2 * 16 + 20 + SHIFT.blockDx(), box[3]);
        assertEquals(3 * 16 + 10 + SHIFT.blockDz(), box[5]);
        assertEquals(60, box[1]);
        assertEquals(75, box[4]);

        CompoundTag references = start.getCompound("references");
        assertFalse(references.contains(Long.toString(refKey)));
        assertTrue(references.contains(Long.toString(pack(2 + SHIFT.chunkDx(), 3 + SHIFT.chunkDz()))));
        assertTrue(references.contains(Long.toString(pack(-1 + SHIFT.chunkDx(), -2 + SHIFT.chunkDz()))));

        CompoundTag child = (CompoundTag) start.getList("Children").get(0);
        assertEquals(2 + SHIFT.chunkDx(), child.getInt("ChunkX", 0));
        assertEquals(3 + SHIFT.chunkDz(), child.getInt("ChunkZ", 0));
        int[] childBox = child.getIntArray("BB");
        assertEquals(2 * 16 + 4 + SHIFT.blockDx(), childBox[0]);
        assertEquals(3 * 16 + 4 + SHIFT.blockDz(), childBox[2]);
        assertEquals(2 * 16 + 8 + SHIFT.blockDx(), childBox[3]);
        assertEquals(3 * 16 + 8 + SHIFT.blockDz(), childBox[5]);
        assertEquals(2 * 16 + 12 + SHIFT.blockDx(), child.getInt("TPX", 0));
        assertEquals(3 * 16 + 14 + SHIFT.blockDz(), child.getInt("TPZ", 0));

        Nbt.LongArrayTag topReferences = (Nbt.LongArrayTag) structures.getCompound("References")
                .entries().get("minecraft:village_plains");
        assertEquals(pack(2 + SHIFT.chunkDx(), 3 + SHIFT.chunkDz()), topReferences.value[0]);
        assertEquals(pack(-1 + SHIFT.chunkDx(), -2 + SHIFT.chunkDz()), topReferences.value[1]);
    }

    @Test
    void relocatesEntityPositionsBlockPosBrainMemoriesAndLeash() {
        CompoundTag entityChunk = new CompoundTag();
        entityChunk.putIntArray("Position", new int[]{2, 3});
        ListTag entities = new ListTag(Nbt.Type.COMPOUND);
        CompoundTag villager = new CompoundTag();
        villager.putString("id", "minecraft:villager");
        villager.put("Pos", new ListTag(Nbt.Type.DOUBLE, List.of(
                new DoubleTag(40.5), new DoubleTag(70.0), new DoubleTag(-60.25))));
        villager.putIntArray("blockPos", new int[]{40, 70, -61});
        CompoundTag brain = new CompoundTag();
        CompoundTag memories = new CompoundTag();
        CompoundTag home = new CompoundTag();
        CompoundTag homeValue = new CompoundTag();
        homeValue.putIntArray("pos", new int[]{100, 64, 200});
        home.put("value", homeValue);
        memories.put("minecraft:home", home);
        brain.put("memories", memories);
        villager.put("Brain", brain);
        CompoundTag leash = new CompoundTag();
        leash.putInt("X", 12);
        leash.putInt("Y", 64);
        leash.putInt("Z", 34);
        villager.put("leash", leash);
        entities.add(villager);
        entityChunk.put("Entities", entities);

        Relocator.relocateEntityChunk(entityChunk, SHIFT);

        assertEquals(2 + SHIFT.chunkDx(), entityChunk.getIntArray("Position")[0]);
        assertEquals(3 + SHIFT.chunkDz(), entityChunk.getIntArray("Position")[1]);
        CompoundTag relocated = (CompoundTag) entityChunk.getList("Entities").get(0);
        ListTag pos = relocated.getList("Pos");
        assertEquals(40.5 + SHIFT.blockDx(), ((DoubleTag) pos.get(0)).value, 1e-9);
        assertEquals(70.0, ((DoubleTag) pos.get(1)).value, 1e-9);
        assertEquals(-60.25 + SHIFT.blockDz(), ((DoubleTag) pos.get(2)).value, 1e-9);
        assertEquals(40 + SHIFT.blockDx(), relocated.getIntArray("blockPos")[0]);
        assertEquals(-61 + SHIFT.blockDz(), relocated.getIntArray("blockPos")[2]);
        int[] memoryPos = relocated.getCompound("Brain").getCompound("memories")
                .getCompound("minecraft:home").getCompound("value").getIntArray("pos");
        assertEquals(100 + SHIFT.blockDx(), memoryPos[0]);
        assertEquals(200 + SHIFT.blockDz(), memoryPos[2]);
        assertEquals(12 + SHIFT.blockDx(), relocated.getCompound("leash").getInt("X", 0));
        assertEquals(34 + SHIFT.blockDz(), relocated.getCompound("leash").getInt("Z", 0));
    }

    @Test
    void levelDataSpawnIsShiftedAndVoidGeneratorInstalled() throws Exception {
        CompoundTag root = Nbt.read(TestNbt.levelDat(100, 64, -200));
        Relocator.relocateLevelData(root, SHIFT, 100 + 3584, 75, -200 - 1536, "loc-01", 12345L);
        CompoundTag data = root.getCompound("Data");
        assertEquals(100 + 3584, data.getInt("SpawnX", 0));
        assertEquals(75, data.getInt("SpawnY", 0));
        assertEquals(-200 - 1536, data.getInt("SpawnZ", 0));
        assertEquals("loc-01", data.getString("LevelName", ""));
        assertNull(data.get("Player"));
        assertNull(data.get("singleplayer_uuid"));
        assertArrayEquals(new int[]{100 + 3584, 75, -200 - 1536}, data.getCompound("spawn").getIntArray("pos"));
        assertEquals(2, data.getInt("GameType", -1));
        CompoundTag overworld = data.getCompound("WorldGenSettings").getCompound("dimensions")
                .getCompound("minecraft:overworld");
        CompoundTag generator = overworld.getCompound("generator");
        assertEquals("minecraft:flat", generator.getString("type", ""));
        CompoundTag settings = generator.getCompound("settings");
        assertEquals("minecraft:the_void", settings.getString("biome", ""));
        assertEquals(0, settings.getList("layers").size());
        assertEquals(12345L, data.getCompound("WorldGenSettings").entries().get("seed") instanceof Nbt.LongTag l ? l.value : -1L);

        // Round-trip through NBT bytes to prove the rewritten compound is serializable.
        CompoundTag reread = Nbt.read(Nbt.write(root));
        assertEquals(100 + 3584, reread.getCompound("Data").getInt("SpawnX", 0));
    }

    @Test
    void scrubberRemovesLeakyContentButKeepsNormalContent() {
        CompoundTag chunk = sampleChunk(1, 1);
        ListTag blockEntities = chunk.getList("block_entities");
        blockEntities.values().clear();
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putInt("x", 20);
        chest.putInt("y", 64);
        chest.putInt("z", 20);
        chest.putString("CustomName", "My secret base at 123 456");
        ListTag items = new ListTag(Nbt.Type.COMPOUND);
        items.add(stack("minecraft:diamond", 3));
        items.add(stack("minecraft:filled_map", 1));
        CompoundTag mapInChest = stack("minecraft:filled_map", 1);
        ((CompoundTag) mapInChest.getCompound("components")).putString("minecraft:map_id", "7");
        items.add(mapInChest);
        items.add(stack("minecraft:written_book", 1));
        chest.put("Items", items);
        blockEntities.add(chest);
        CompoundTag sign = new CompoundTag();
        sign.putString("id", "minecraft:sign");
        sign.putInt("x", 21);
        sign.putInt("y", 64);
        sign.putInt("z", 21);
        sign.putString("Text1", "{\"text\":\"base coords\"}");
        blockEntities.add(sign);
        CompoundTag command = new CompoundTag();
        command.putString("id", "minecraft:command_block");
        blockEntities.add(command);

        ListTag entities = new ListTag(Nbt.Type.COMPOUND);
        entities.add(entity("minecraft:item_frame"));
        entities.add(entity("minecraft:armor_stand"));
        CompoundTag cow = entity("minecraft:cow");
        cow.putString("CustomName", "Moo at spawn");
        entities.add(cow);
        chunk.put("Entities", entities);

        WorldScrubber.scrubChunk(chunk);

        ListTag scrubbed = chunk.getList("block_entities");
        assertEquals(1, scrubbed.size());
        CompoundTag keptChest = (CompoundTag) scrubbed.get(0);
        assertEquals("minecraft:chest", keptChest.getString("id", ""));
        assertNull(keptChest.get("CustomName"));
        ListTag keptItems = keptChest.getList("Items");
        assertEquals(1, keptItems.size());
        assertEquals("minecraft:diamond", ((CompoundTag) keptItems.get(0)).getString("id", ""));
        assertEquals(1, chunk.getList("Entities").size());
        assertNull(((CompoundTag) chunk.getList("Entities").get(0)).get("CustomName"));
    }

    private static CompoundTag stack(String id, int count) {
        CompoundTag stack = new CompoundTag();
        stack.putString("id", id);
        stack.putInt("count", count);
        stack.put("components", new CompoundTag());
        return stack;
    }

    private static CompoundTag entity(String id) {
        CompoundTag entity = new CompoundTag();
        entity.putString("id", id);
        entity.put("Pos", new ListTag(Nbt.Type.DOUBLE, List.of(new DoubleTag(0), new DoubleTag(64), new DoubleTag(0))));
        return entity;
    }

    private static long pack(int x, int z) {
        return (long) x & 0xFFFFFFFFL | ((long) z & 0xFFFFFFFFL) << 32;
    }

    private static CompoundTag sampleChunk(int chunkX, int chunkZ) {
        CompoundTag chunk = new CompoundTag();
        chunk.putInt("DataVersion", 4671);
        chunk.putInt("xPos", chunkX);
        chunk.putInt("zPos", chunkZ);

        ListTag blockEntities = new ListTag(Nbt.Type.COMPOUND);
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putInt("x", chunkX * 16 + 3);
        chest.putInt("y", 70);
        chest.putInt("z", chunkZ * 16 + 4);
        blockEntities.add(chest);
        chunk.put("block_entities", blockEntities);

        ListTag ticks = new ListTag(Nbt.Type.COMPOUND);
        CompoundTag tick = new CompoundTag();
        tick.putString("i", "minecraft:water");
        tick.putInt("x", chunkX * 16 + 1);
        tick.putInt("y", 63);
        tick.putInt("z", chunkZ * 16 + 2);
        tick.putInt("t", 40);
        tick.putInt("p", 0);
        ticks.add(tick);
        chunk.put("block_ticks", ticks);

        ListTag fluidTicks = new ListTag(Nbt.Type.COMPOUND);
        CompoundTag fluid = new CompoundTag();
        fluid.putString("i", "minecraft:lava");
        fluid.putInt("x", chunkX * 16 + 5);
        fluid.putInt("y", 20);
        fluid.putInt("z", chunkZ * 16 + 6);
        fluid.putInt("t", 10);
        fluid.putInt("p", 0);
        fluidTicks.add(fluid);
        chunk.put("fluid_ticks", fluidTicks);

        CompoundTag structures = new CompoundTag();
        CompoundTag starts = new CompoundTag();
        CompoundTag start = new CompoundTag();
        start.putString("id", "minecraft:village_plains");
        start.putInt("ChunkX", chunkX);
        start.putInt("ChunkZ", chunkZ);
        start.putIntArray("BB", new int[]{chunkX * 16, 60, chunkZ * 16, chunkX * 16 + 20, 75, chunkZ * 16 + 10});
        CompoundTag references = new CompoundTag();
        references.put(Long.toString(pack(chunkX, chunkZ)), new ListTag(Nbt.Type.COMPOUND));
        references.put(Long.toString(pack(-1, -2)), new ListTag(Nbt.Type.COMPOUND));
        start.put("references", references);
        ListTag children = new ListTag(Nbt.Type.COMPOUND);
        CompoundTag child = new CompoundTag();
        // In 1.21.x structure children do not carry ChunkX/ChunkZ; the test keeps the
        // assertion shape simple by adding a dummy one and relying on BB/TPX/TPZ.
        child.putInt("ChunkX", chunkX);
        child.putInt("ChunkZ", chunkZ);
        child.putInt("TPX", chunkX * 16 + 12);
        child.putInt("TPZ", chunkZ * 16 + 14);
        child.putIntArray("BB", new int[]{chunkX * 16 + 4, 62, chunkZ * 16 + 4, chunkX * 16 + 8, 68, chunkZ * 16 + 8});
        children.add(child);
        start.put("Children", children);
        starts.put("minecraft:village_plains", start);
        structures.put("starts", starts);
        CompoundTag topReferences = new CompoundTag();
        topReferences.put("minecraft:village_plains", new Nbt.LongArrayTag(new long[]{
                pack(chunkX, chunkZ), pack(-1, -2)}));
        structures.put("References", topReferences);
        chunk.put("structures", structures);

        CompoundTag section = new CompoundTag();
        section.putByte("Y", (byte) -4);
        ListTag sections = new ListTag(Nbt.Type.COMPOUND);
        sections.add(section);
        chunk.put("sections", sections);
        return chunk;
    }
}
