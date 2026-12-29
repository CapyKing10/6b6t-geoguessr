package dev.geoguessr.core;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;

import java.io.IOException;
import java.io.UncheckedIOException;

final class TestNbt {
    private TestNbt() {
    }

    static byte[] levelDat(int spawnX, int spawnY, int spawnZ) {
        CompoundTag data = new CompoundTag();
        data.putInt("SpawnX", spawnX);
        data.putInt("SpawnY", spawnY);
        data.putInt("SpawnZ", spawnZ);
        data.putString("LevelName", "original");
        data.put("Player", new CompoundTag());
        data.putString("singleplayer_uuid", "00000000-0000-0000-0000-000000000000");
        CompoundTag spawn = new CompoundTag();
        spawn.putIntArray("pos", new int[]{spawnX, spawnY, spawnZ});
        spawn.putString("dimension", "minecraft:overworld");
        data.put("spawn", spawn);
        CompoundTag settings = new CompoundTag();
        settings.putLong("seed", 6666L);
        CompoundTag dimensions = new CompoundTag();
        CompoundTag overworld = new CompoundTag();
        CompoundTag generator = new CompoundTag();
        generator.putString("type", "minecraft:noise");
        overworld.put("generator", generator);
        overworld.putString("type", "minecraft:overworld");
        dimensions.put("minecraft:overworld", overworld);
        dimensions.put("minecraft:the_nether", new CompoundTag());
        settings.put("dimensions", dimensions);
        data.put("WorldGenSettings", settings);
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", 4671);
        root.put("Data", data);
        try {
            return Nbt.write(root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
