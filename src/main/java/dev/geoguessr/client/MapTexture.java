package dev.geoguessr.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.geoguessr.GeoguessrMod;
import dev.geoguessr.client.screen.GuessMapScreen;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;

/** Loads the pack's map.png once as a dynamic GUI texture. */
public final class MapTexture {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("geoguessr", "pack_map");
    private static boolean loaded;
    private static int width;
    private static int height;

    private MapTexture() {
    }

    public static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        try (InputStream in = GeoSession.source().open(GeoSession.manifest().map().image())) {
            NativeImage pixels = NativeImage.read(in);
            width = pixels.getWidth();
            height = pixels.getHeight();
            Minecraft.getInstance().getTextureManager().register(ID,
                    new DynamicTexture(() -> "GeoGuessr pack map", pixels));
            loaded = true;
        } catch (Exception e) {
            GeoguessrMod.LOGGER.error("Could not load pack map texture", e);
        }
    }

    public static Identifier id() { return ID; }
    public static int width() { return width; }
    public static int height() { return height; }
    public static boolean isLoaded() { return loaded; }
}
