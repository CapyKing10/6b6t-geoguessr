package dev.geoguessr.core.anvil;

import dev.geoguessr.core.nbt.Nbt;
import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import net.jpountz.lz4.LZ4BlockInputStream;
import net.jpountz.lz4.LZ4Factory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Reads and writes Anvil region files (.mca). Chunks are keyed by their
 * in-region coordinates (0..31) and stored with their compression type.
 */
public final class RegionFile {
    public static final int SECTOR_BYTES = 4096;
    private static final Pattern FILE_PATTERN = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    public static final class Chunk {
        private int compression;
        private byte[] compressed;

        Chunk(int compression, byte[] compressed) {
            this.compression = compression;
            this.compressed = compressed;
        }

        public int compression() { return compression; }
        public byte[] compressed() { return compressed; }
    }

    private final int regionX;
    private final int regionZ;
    private final Path source;
    private final Map<Integer, Chunk> chunks = new TreeMap<>();

    public RegionFile(int regionX, int regionZ) {
        this(regionX, regionZ, null);
    }

    private RegionFile(int regionX, int regionZ, Path source) {
        this.regionX = regionX;
        this.regionZ = regionZ;
        this.source = source;
    }

    public int regionX() { return regionX; }
    public int regionZ() { return regionZ; }
    public Path source() { return source; }
    public Map<Integer, Chunk> chunks() { return chunks; }

    public static int index(int localX, int localZ) {
        return (localX & 31) | ((localZ & 31) << 5);
    }

    public static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public static int keyX(long key) { return (int) (key >> 32); }
    public static int keyZ(long key) { return (int) key; }

    public static RegionFile read(Path path) throws IOException {
        Matcher matcher = FILE_PATTERN.matcher(path.getFileName().toString());
        if (!matcher.matches()) {
            throw new IOException("Not a region file: " + path);
        }
        int rx = Integer.parseInt(matcher.group(1));
        int rz = Integer.parseInt(matcher.group(2));
        RegionFile region = new RegionFile(rx, rz, path);
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length == 0) {
            // Minecraft creates zero-length region files before the first chunk is saved.
            return region;
        }
        if (bytes.length < SECTOR_BYTES * 2) {
            throw new IOException("Truncated region header: " + path);
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        for (int i = 0; i < 1024; i++) {
            int location = buffer.getInt(i * 4);
            if (location == 0) {
                continue;
            }
            int offset = location >>> 8;
            int sectorCount = location & 0xFF;
            if (sectorCount == 0) {
                continue;
            }
            long start = (long) offset * SECTOR_BYTES;
            if (start + 5 > bytes.length) {
                throw new IOException("Chunk header outside file in " + path + " at index " + i);
            }
            int pos = (int) start;
            int length = buffer.getInt(pos);
            int compression = buffer.get(pos + 4) & 0xFF;
            byte[] payload;
            if ((compression & 0x80) != 0) {
                compression &= 0x7F;
                Path external = path.resolveSibling("c." + (i & 31) + "." + (i >> 5) + ".mcc");
                payload = Files.readAllBytes(external);
            } else {
                if (length < 1 || start + 4L + length > bytes.length) {
                    throw new IOException("Chunk payload outside file in " + path + " at index " + i);
                }
                payload = new byte[length - 1];
                System.arraycopy(bytes, pos + 5, payload, 0, payload.length);
            }
            region.chunks.put(i, new Chunk(compression, payload));
        }
        return region;
    }

    public CompoundTag readNbt(int localX, int localZ) throws IOException {
        Chunk chunk = chunks.get(index(localX, localZ));
        if (chunk == null) {
            return null;
        }
        return Nbt.read(decompress(chunk.compression, chunk.compressed));
    }

    public void putNbt(int localX, int localZ, CompoundTag nbt) throws IOException {
        byte[] raw = Nbt.write(nbt);
        chunks.put(index(localX, localZ), new Chunk(2, compress(2, raw)));
    }

    public void remove(int localX, int localZ) {
        chunks.remove(index(localX, localZ));
    }

    public void write(Path path) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.write(path, toBytes());
    }

    public byte[] toBytes() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(SECTOR_BYTES * 2);
        byte[] header = new byte[SECTOR_BYTES * 2];
        ByteBuffer headerBuffer = ByteBuffer.wrap(header);
        int nextSector = 2;
        int timestamp = (int) (System.currentTimeMillis() / 1000L);
        for (Map.Entry<Integer, Chunk> entry : chunks.entrySet()) {
            Chunk chunk = entry.getValue();
            // Anvil: the 4-byte length counts the compression byte + compressed payload.
            int dataLength = 1 + chunk.compressed.length;
            int total = 4 + dataLength;
            int sectors = (total + SECTOR_BYTES - 1) / SECTOR_BYTES;
            if (nextSector + sectors > 0xFFFFFF) {
                throw new IOException("Region file too large");
            }
            int index = entry.getKey();
            headerBuffer.putInt(index * 4, (nextSector << 8) | sectors);
            headerBuffer.putInt(SECTOR_BYTES + index * 4, timestamp);

            byte[] sizeAndType = ByteBuffer.allocate(5)
                    .putInt(dataLength).put((byte) chunk.compression).array();
            out.write(sizeAndType);
            out.write(chunk.compressed);
            int written = total;
            int padded = sectors * SECTOR_BYTES;
            while (written < padded) {
                int zeroes = Math.min(4096, padded - written);
                out.write(new byte[zeroes], 0, zeroes);
                written += zeroes;
            }
            nextSector += sectors;
        }
        ByteArrayOutputStream file = new ByteArrayOutputStream(header.length + out.size());
        file.write(header);
        file.write(out.toByteArray());
        return file.toByteArray();
    }

    public static byte[] decompress(int compression, byte[] data) throws IOException {
        try (InputStream in = switch (compression) {
            case 1 -> new GZIPInputStream(new ByteArrayInputStream(data));
            case 2 -> new InflaterInputStream(new ByteArrayInputStream(data), new Inflater(), 8192);
            case 3 -> new ByteArrayInputStream(data);
            case 4 -> new LZ4BlockInputStream(new ByteArrayInputStream(data), LZ4Factory.fastestInstance().fastDecompressor());
            default -> throw new IOException("Unsupported region compression type " + compression);
        }) {
            return in.readAllBytes();
        } catch (EOFException e) {
            throw new IOException("Truncated compressed chunk", e);
        }
    }

    public static byte[] compress(int compression, byte[] data) throws IOException {
        return switch (compression) {
            case 1 -> {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
                    out.write(data);
                }
                yield bytes.toByteArray();
            }
            case 2 -> {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
                try (DeflaterOutputStream out = new DeflaterOutputStream(bytes, deflater, 8192)) {
                    out.write(data);
                } finally {
                    deflater.end();
                }
                yield bytes.toByteArray();
            }
            case 3 -> data;
            default -> throw new IOException("Unsupported write compression type " + compression);
        };
    }
}
