package dev.geoguessr.tools.cutter;

import dev.geoguessr.core.anvil.RegionFile;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.world.ChunkBlocks;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Renders a north-up top-down surface map of the whole map area to map.png. */
final class MapRenderer {
    private static final int VOID_COLOR = 0x101014;

    private MapRenderer() {
    }

    static void render(WorldSource world, int x1, int z1, int x2, int z2, int size, Path output) throws IOException {
        int widthBlocks = x2 - x1;
        int depthBlocks = z2 - z1;
        int widthPx = size;
        int heightPx = Math.max(1, (int) Math.round((double) size * depthBlocks / widthBlocks));
        int[] colors = new int[widthPx * heightPx];
        int[] heights = new int[widthPx * heightPx];
        java.util.Arrays.fill(colors, VOID_COLOR);
        java.util.Arrays.fill(heights, Short.MIN_VALUE);

        for (int[] regionCoord : world.regionCoords()) {
            RegionFile region = world.region(regionCoord[0], regionCoord[1]);
            if (region == null) {
                continue;
            }
            for (Map.Entry<Integer, RegionFile.Chunk> entry : region.chunks().entrySet()) {
                int localX = entry.getKey() & 31;
                int localZ = entry.getKey() >> 5;
                int chunkX = region.regionX() * 32 + localX;
                int chunkZ = region.regionZ() * 32 + localZ;
                int chunkMinX = chunkX * 16;
                int chunkMinZ = chunkZ * 16;
                if (chunkMinX + 15 < x1 || chunkMinX >= x2 || chunkMinZ + 15 < z1 || chunkMinZ >= z2) {
                    continue;
                }
                CompoundTag chunk = region.readNbt(localX, localZ);
                if (chunk == null) {
                    continue;
                }
                ChunkBlocks blocks = new ChunkBlocks(chunk);
                int minY = blocks.minY();
                int[] columnColor = new int[256];
                int[] columnHeight = new int[256];
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        int top = blocks.highestBlockY(lx, lz);
                        int index = lz * 16 + lx;
                        if (top < minY) {
                            columnColor[index] = VOID_COLOR;
                            columnHeight[index] = Short.MIN_VALUE;
                        } else {
                            String name = blocks.getLocalBlock(lx, top, lz);
                            columnColor[index] = colorFor(name);
                            columnHeight[index] = top;
                        }
                    }
                }
                // Pixel centers sample the block at floor((p + 0.5) * blocks / pixels), so the
                // pixel range owned by [min, max) is ceil(min*pixels/blocks - 0.5) .. ceil(max*... - 0.5).
                int px0 = clamp((int) Math.ceil((chunkMinX - x1) * (double) widthPx / widthBlocks - 0.5), 0, widthPx);
                int px1 = clamp((int) Math.ceil((chunkMinX + 16 - x1) * (double) widthPx / widthBlocks - 0.5), 0, widthPx);
                int py0 = clamp((int) Math.ceil((chunkMinZ - z1) * (double) heightPx / depthBlocks - 0.5), 0, heightPx);
                int py1 = clamp((int) Math.ceil((chunkMinZ + 16 - z1) * (double) heightPx / depthBlocks - 0.5), 0, heightPx);
                for (int py = py0; py < py1; py++) {
                    int bz = z1 + (int) Math.floor((py + 0.5) * depthBlocks / heightPx);
                    int lz = bz - chunkMinZ;
                    if (lz < 0 || lz > 15) {
                        continue;
                    }
                    for (int px = px0; px < px1; px++) {
                        int bx = x1 + (int) Math.floor((px + 0.5) * widthBlocks / widthPx);
                        int lx = bx - chunkMinX;
                        if (lx < 0 || lx > 15) {
                            continue;
                        }
                        int index = lz * 16 + lx;
                        colors[py * widthPx + px] = columnColor[index];
                        heights[py * widthPx + px] = columnHeight[index];
                    }
                }
            }
        }

        BufferedImage image = new BufferedImage(widthPx, heightPx, BufferedImage.TYPE_INT_RGB);
        for (int py = 0; py < heightPx; py++) {
            for (int px = 0; px < widthPx; px++) {
                int index = py * widthPx + px;
                int color = colors[index];
                int height = heights[index];
                if (height == Short.MIN_VALUE) {
                    image.setRGB(px, py, VOID_COLOR);
                    continue;
                }
                int prevHeight = height;
                int prevColor = color;
                if (px > 0 && py > 0) {
                    int prev = (py - 1) * widthPx + (px - 1);
                    if (heights[prev] != Short.MIN_VALUE) {
                        prevHeight = heights[prev];
                        prevColor = colors[prev];
                    }
                }
                double shade = 1.0;
                if (height != prevHeight) {
                    shade = 1.0 + (height - prevHeight) * 0.035;
                    shade = Math.max(0.72, Math.min(1.30, shade));
                }
                int r = (int) Math.round(((color >> 16) & 0xFF) * shade);
                int g = (int) Math.round(((color >> 8) & 0xFF) * shade);
                int b = (int) Math.round((color & 0xFF) * shade);
                if (prevColor == color && height == prevHeight) {
                    r = (color >> 16) & 0xFF;
                    g = (color >> 8) & 0xFF;
                    b = color & 0xFF;
                }
                r = Math.max(0, Math.min(255, r));
                g = Math.max(0, Math.min(255, g));
                b = Math.max(0, Math.min(255, b));
                image.setRGB(px, py, (r << 16) | (g << 8) | b);
            }
        }
        Files.createDirectories(output.toAbsolutePath().getParent());
        ImageIO.write(image, "png", output.toFile());
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static int colorFor(String blockName) {
        String name = blockName.contains(":") ? blockName.substring(blockName.indexOf(':') + 1) : blockName;
        if (name.equals("obsidian") || name.equals("crying_obsidian")) return 0x2A1247;
        if (name.equals("water") || name.equals("bubble_column")) return 0x3F76E4;
        if (name.contains("lava")) return 0xE0641A;
        if (name.equals("grass_block") || name.equals("moss_block") || name.equals("moss_carpet")) return 0x6FA43F;
        if (name.equals("podzol")) return 0x6B4D22;
        if (name.equals("mycelium")) return 0x6F6265;
        if (name.contains("dirt") || name.equals("farmland")) return 0x866043;
        if (name.equals("coarse_dirt")) return 0x77553B;
        if (name.equals("rooted_dirt")) return 0x906237;
        if (name.equals("dirt_path")) return 0x9B7C4D;
        if (name.equals("stone") || name.equals("cobblestone") || name.equals("stone_bricks")) return 0x7F7F7F;
        if (name.contains("deepslate") || name.equals("bedrock")) return 0x4D4D52;
        if (name.equals("granite")) return 0x9A6C5A;
        if (name.equals("diorite") || name.equals("calcite")) return 0xBCBCBC;
        if (name.equals("andesite") || name.equals("tuff") || name.equals("gravel")) return 0x88847E;
        if (name.startsWith("dripstone")) return 0x866B5C;
        if (name.equals("sand") || name.equals("sandstone") || name.equals("smooth_sandstone")) return 0xDBD3A0;
        if (name.contains("red_sand")) return 0xBE6621;
        if (name.equals("clay")) return 0x9EA4B0;
        if (name.equals("snow_block") || name.equals("powder_snow")) return 0xF0F8FF;
        if (name.equals("snow") || name.equals("snow_layer")) return 0xFFFFFF;
        if (name.equals("ice") || name.equals("frosted_ice")) return 0x9FC6F5;
        if (name.equals("packed_ice")) return 0x8DB4E2;
        if (name.equals("blue_ice")) return 0x74A5E0;
        if (name.contains("leaves")) return leavesColor(name);
        if (name.contains("log") || name.contains("wood") || name.contains("stem") || name.contains("hyphae")) return logColor(name);
        if (name.contains("terracotta")) return 0x9D5B43;
        if (name.contains("concrete")) return concreteColor(name);
        if (name.contains("wool") || name.contains("carpet")) return woolColor(name);
        if (name.contains("netherrack")) return 0x6E2D2D;
        if (name.contains("magma")) return 0x8E3F1E;
        if (name.contains("cactus")) return 0x3E8A34;
        if (name.contains("pumpkin")) return 0xC87A1A;
        if (name.contains("melon")) return 0x7BA82A;
        if (name.contains("hay")) return 0xB89B2A;
        if (name.contains("mushroom")) return 0x9B6A5A;
        if (name.contains("flower") || name.contains("tulip") || name.contains("orchid")
                || name.contains("lilac") || name.contains("rose") || name.contains("peony")
                || name.contains("daisy") || name.contains("cornflower") || name.contains("sunflower")) return 0xB88A3E;
        if (name.contains("coral")) return 0xE06A7A;
        if (name.equals("air") || name.contains("cave_air") || name.contains("void_air")) return VOID_COLOR;
        // Stable fallback for less common blocks.
        int hash = name.hashCode();
        int r = 96 + ((hash >> 16) & 0x3F);
        int g = 90 + ((hash >> 8) & 0x3F);
        int b = 80 + (hash & 0x3F);
        return (r << 16) | (g << 8) | b;
    }

    private static int leavesColor(String name) {
        if (name.startsWith("cherry")) return 0xE8A7C8;
        if (name.startsWith("birch")) return 0x6FA84C;
        if (name.startsWith("spruce")) return 0x3C5D3A;
        if (name.startsWith("jungle")) return 0x3E9B25;
        if (name.startsWith("acacia")) return 0x6E8B3A;
        if (name.startsWith("dark_oak")) return 0x3B5B1E;
        if (name.startsWith("mangrove")) return 0x4D7A2A;
        if (name.startsWith("azalea")) return 0x5E8C3A;
        if (name.startsWith("pale_oak")) return 0x6C7A5A;
        return 0x4C8C2B;
    }

    private static int logColor(String name) {
        if (name.startsWith("birch")) return 0xD7CBAF;
        if (name.startsWith("spruce")) return 0x3D2B1A;
        if (name.startsWith("jungle")) return 0x574321;
        if (name.startsWith("acacia")) return 0x69615A;
        if (name.startsWith("dark_oak")) return 0x3B2A17;
        if (name.startsWith("cherry")) return 0x3A1E25;
        if (name.startsWith("crimson")) return 0x6A2C4A;
        if (name.startsWith("warped")) return 0x2A5A55;
        if (name.startsWith("mangrove")) return 0x5A3424;
        if (name.startsWith("pale_oak")) return 0x5B5A4E;
        return 0x6B5130;
    }

    private static int concreteColor(String name) {
        if (name.startsWith("white")) return 0xCFD5D6;
        if (name.startsWith("black")) return 0x080A0F;
        if (name.startsWith("red")) return 0x8E2121;
        if (name.startsWith("blue")) return 0x2C2D8F;
        if (name.startsWith("yellow")) return 0xF0AF15;
        if (name.startsWith("green")) return 0x495B24;
        if (name.startsWith("lime")) return 0x5EA818;
        if (name.startsWith("orange")) return 0xE06101;
        if (name.startsWith("cyan")) return 0x157788;
        if (name.startsWith("purple")) return 0x64209C;
        if (name.startsWith("magenta")) return 0xA9309F;
        if (name.startsWith("pink")) return 0xD5658E;
        if (name.startsWith("brown")) return 0x603B1F;
        if (name.startsWith("gray")) return 0x36393D;
        if (name.startsWith("light_gray")) return 0x7D7D73;
        return 0x8A8A8A;
    }

    private static int woolColor(String name) {
        // Wool is close enough to concrete colours for a map; lighten slightly.
        int base = concreteColor(name);
        int r = Math.min(255, ((base >> 16) & 0xFF) + 20);
        int g = Math.min(255, ((base >> 8) & 0xFF) + 20);
        int b = Math.min(255, (base & 0xFF) + 20);
        return (r << 16) | (g << 8) | b;
    }
}
