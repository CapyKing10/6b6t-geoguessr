package dev.geoguessr.client;

import dev.geoguessr.GeoguessrMod;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
//? if <26.4 {
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import java.io.InputStream;
//?}

/** Loads the pack's map image once for use as a GUI texture. */
public final class MapTexture {
    //? if >=26.4 {
    /*private static final Identifier ID = Identifier.fromNamespaceAndPath("geoguessr", "textures/gui/pack_map.png");
    *///?} else {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("geoguessr", "pack_map");
    //?}
    private static boolean loaded;
    private static int width;
    private static int height;

    private MapTexture() {
    }

    public static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            //? if >=26.4 {
            /*// 26.4+ loads textures from the resource manager; the build puts map.png at this path.
            mc.getTextureManager().getTexture(ID);
            width = GeoSession.manifest().map().widthPx();
            height = GeoSession.manifest().map().heightPx();
            *///?} else {
            try (InputStream in = GeoSession.source().open(GeoSession.manifest().map().image())) {
                NativeImage pixels = NativeImage.read(in);
                width = pixels.getWidth();
                height = pixels.getHeight();
                mc.getTextureManager().register(ID, new DynamicTexture(() -> "GeoGuessr pack map", pixels));
            }
            //?}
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
