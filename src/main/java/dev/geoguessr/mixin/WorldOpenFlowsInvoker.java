package dev.geoguessr.mixin;

import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes the final world-load step so temp worlds skip the vanilla backup/experimental prompts. */
@Mixin(WorldOpenFlows.class)
public interface WorldOpenFlowsInvoker {
    @Invoker("openWorldDoLoad")
    void geoguessr$openWorldDoLoad(LevelStorageSource.LevelStorageAccess access, WorldStem stem, PackRepository packRepository);
}
