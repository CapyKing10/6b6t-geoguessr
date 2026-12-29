package dev.geoguessr.core;

/**
 * A horizontal relocation by whole chunks. Whole-region relocations are a
 * multiple of 32 chunks (512 blocks).
 */
public record CoordinateShift(int chunkDx, int chunkDz) {
    public static final int CHUNKS_PER_REGION = 32;
    public static final int BLOCKS_PER_REGION = 512;

    public CoordinateShift {
        if (chunkDx == 0 && chunkDz == 0) {
            // Identity shifts are valid (useful in tests and for unrelocated data).
        }
    }

    public static CoordinateShift ofRegions(int regionDx, int regionDz) {
        return new CoordinateShift(regionDx * CHUNKS_PER_REGION, regionDz * CHUNKS_PER_REGION);
    }

    public static CoordinateShift ofBlocks(int blockDx, int blockDz) {
        if ((blockDx & 15) != 0 || (blockDz & 15) != 0) {
            throw new IllegalArgumentException("Block shift must be a multiple of 16: " + blockDx + "," + blockDz);
        }
        return new CoordinateShift(blockDx >> 4, blockDz >> 4);
    }

    public int blockDx() { return chunkDx * 16; }
    public int blockDz() { return chunkDz * 16; }
    public int regionDx() { return chunkDx / CHUNKS_PER_REGION; }
    public int regionDz() { return chunkDz / CHUNKS_PER_REGION; }
    public boolean isRegionAligned() {
        return chunkDx % CHUNKS_PER_REGION == 0 && chunkDz % CHUNKS_PER_REGION == 0;
    }

    public int shiftBlockX(int x) { return x + blockDx(); }
    public int shiftBlockZ(int z) { return z + blockDz(); }
    public int shiftChunkX(int chunkX) { return chunkX + chunkDx; }
    public int shiftChunkZ(int chunkZ) { return chunkZ + chunkDz; }
}
