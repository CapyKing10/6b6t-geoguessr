package dev.geoguessr.game;

import java.util.List;

/** JSON shape of the cutter's manifest.json (and per-location answers). */
public record PackManifest(int format, String name, MapInfo map, List<LocationEntry> locations) {
    public record MapInfo(String image, int x1, int z1, int x2, int z2, int widthBlocks, int depthBlocks,
                          int widthPx, int heightPx, double scale) {
    }

    public record LocationEntry(String id, String zip, Vec3 answer, Vec3 spawn, Vec3 fakeSpawn,
                                RegionOffset regionOffset, String layout, int chunks) {
    }

    public record Vec3(double x, double y, double z) {
    }

    public record RegionOffset(int x, int z) {
    }
}
