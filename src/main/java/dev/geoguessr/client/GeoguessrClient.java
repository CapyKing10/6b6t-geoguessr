package dev.geoguessr.client;

import dev.geoguessr.GeoguessrMod;
import net.fabricmc.api.ClientModInitializer;

public final class GeoguessrClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        GeoguessrMod.LOGGER.info("6b6t GeoGuessr client initialized");
    }
}
