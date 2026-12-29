package dev.geoguessr;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GeoguessrMod implements ModInitializer {
    public static final String MOD_ID = "geoguessr";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("6b6t GeoGuessr common initialized");
    }
}
