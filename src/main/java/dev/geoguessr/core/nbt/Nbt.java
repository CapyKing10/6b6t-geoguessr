package dev.geoguessr.core.nbt;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Small, dependency-free NBT reader/writer. It preserves tag types exactly and
 * is shared by the cutter and the world generator.
 */
public final class Nbt {
    private Nbt() {
    }

    public enum Type {
        END(0), BYTE(1), SHORT(2), INT(3), LONG(4), FLOAT(5), DOUBLE(6),
        BYTE_ARRAY(7), STRING(8), LIST(9), COMPOUND(10), INT_ARRAY(11), LONG_ARRAY(12);

        public final int id;

        Type(int id) {
            this.id = id;
        }

        public static Type byId(int id) {
            for (Type type : values()) {
                if (type.id == id) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unknown NBT tag type " + id);
        }
    }

    public abstract static class Tag {
        public abstract Type type();
    }

    public static final class ByteTag extends Tag {
        public final byte value;

        public ByteTag(byte value) {
            this.value = value;
        }

        @Override public Type type() { return Type.BYTE; }
    }

    public static final class ShortTag extends Tag {
        public final short value;

        public ShortTag(short value) {
            this.value = value;
        }

        @Override public Type type() { return Type.SHORT; }
    }

    public static final class IntTag extends Tag {
        public final int value;

        public IntTag(int value) {
            this.value = value;
        }

        @Override public Type type() { return Type.INT; }
    }

    public static final class LongTag extends Tag {
        public final long value;

        public LongTag(long value) {
            this.value = value;
        }

        @Override public Type type() { return Type.LONG; }
    }

    public static final class FloatTag extends Tag {
        public final float value;

        public FloatTag(float value) {
            this.value = value;
        }

        @Override public Type type() { return Type.FLOAT; }
    }

    public static final class DoubleTag extends Tag {
        public final double value;

        public DoubleTag(double value) {
            this.value = value;
        }

        @Override public Type type() { return Type.DOUBLE; }
    }

    public static final class ByteArrayTag extends Tag {
        public final byte[] value;

        public ByteArrayTag(byte[] value) {
            this.value = value;
        }

        @Override public Type type() { return Type.BYTE_ARRAY; }
    }

    public static final class StringTag extends Tag {
        public final String value;

        public StringTag(String value) {
            this.value = value;
        }

        @Override public Type type() { return Type.STRING; }
    }

    public static final class ListTag extends Tag {
        private Type elementType;
        private final List<Tag> values;

        public ListTag(Type elementType) {
            this.elementType = elementType;
            this.values = new ArrayList<>();
        }

        public ListTag(Type elementType, List<Tag> values) {
            this.elementType = elementType;
            this.values = new ArrayList<>(values);
            if (!this.values.isEmpty() && elementType == Type.END) {
                this.elementType = this.values.get(0).type();
            }
        }

        public static ListTag of(Type elementType, Tag... tags) {
            ListTag list = new ListTag(elementType);
            for (Tag tag : tags) {
                list.add(tag);
            }
            return list;
        }

        public Type elementType() { return elementType; }
        public int size() { return values.size(); }
        public boolean isEmpty() { return values.isEmpty(); }
        public Tag get(int index) { return values.get(index); }
        public List<Tag> values() { return values; }

        public void add(Tag tag) {
            if (tag.type() == Type.END) {
                throw new IllegalArgumentException("END cannot be a list element");
            }
            if (values.isEmpty()) {
                elementType = tag.type();
            } else if (tag.type() != elementType) {
                throw new IllegalArgumentException("List element type mismatch: " + elementType + " vs " + tag.type());
            }
            values.add(tag);
        }

        public void add(int index, Tag tag) {
            if (tag.type() == Type.END) {
                throw new IllegalArgumentException("END cannot be a list element");
            }
            if (values.isEmpty()) {
                elementType = tag.type();
            } else if (tag.type() != elementType) {
                throw new IllegalArgumentException("List element type mismatch: " + elementType + " vs " + tag.type());
            }
            values.add(index, tag);
        }

        public Tag remove(int index) {
            Tag removed = values.remove(index);
            if (values.isEmpty()) {
                elementType = Type.END;
            }
            return removed;
        }

        @Override public Type type() { return Type.LIST; }
    }

    public static final class CompoundTag extends Tag {
        private final LinkedHashMap<String, Tag> entries = new LinkedHashMap<>();

        public Set<String> keys() { return entries.keySet(); }
        public Map<String, Tag> entries() { return entries; }
        public int size() { return entries.size(); }
        public boolean contains(String key) { return entries.containsKey(key); }
        public Tag get(String key) { return entries.get(key); }
        public Tag remove(String key) { return entries.remove(key); }

        public CompoundTag put(String key, Tag tag) {
            if (tag == null) {
                entries.remove(key);
            } else {
                entries.put(key, tag);
            }
            return this;
        }

        public CompoundTag putByte(String key, byte value) { return put(key, new ByteTag(value)); }
        public CompoundTag putBoolean(String key, boolean value) { return putByte(key, (byte) (value ? 1 : 0)); }
        public CompoundTag putShort(String key, short value) { return put(key, new ShortTag(value)); }
        public CompoundTag putInt(String key, int value) { return put(key, new IntTag(value)); }
        public CompoundTag putLong(String key, long value) { return put(key, new LongTag(value)); }
        public CompoundTag putFloat(String key, float value) { return put(key, new FloatTag(value)); }
        public CompoundTag putDouble(String key, double value) { return put(key, new DoubleTag(value)); }
        public CompoundTag putString(String key, String value) { return put(key, new StringTag(value)); }
        public CompoundTag putIntArray(String key, int[] value) { return put(key, new IntArrayTag(value)); }

        public CompoundTag getCompound(String key) {
            Tag tag = entries.get(key);
            return tag instanceof CompoundTag compound ? compound : null;
        }

        public CompoundTag getOrCreateCompound(String key) {
            CompoundTag existing = getCompound(key);
            if (existing != null) {
                return existing;
            }
            CompoundTag created = new CompoundTag();
            entries.put(key, created);
            return created;
        }

        public ListTag getList(String key) {
            Tag tag = entries.get(key);
            return tag instanceof ListTag list ? list : null;
        }

        public String getString(String key, String fallback) {
            Tag tag = entries.get(key);
            return tag instanceof StringTag string ? string.value : fallback;
        }

        public int getInt(String key, int fallback) {
            Tag tag = entries.get(key);
            return tag instanceof IntTag integer ? integer.value : fallback;
        }

        public int[] getIntArray(String key) {
            Tag tag = entries.get(key);
            return tag instanceof IntArrayTag array ? array.value : null;
        }

        @Override public Type type() { return Type.COMPOUND; }
    }

    public static final class IntArrayTag extends Tag {
        public final int[] value;

        public IntArrayTag(int[] value) {
            this.value = value;
        }

        @Override public Type type() { return Type.INT_ARRAY; }
    }

    public static final class LongArrayTag extends Tag {
        public final long[] value;

        public LongArrayTag(long[] value) {
            this.value = value;
        }

        @Override public Type type() { return Type.LONG_ARRAY; }
    }

    public static CompoundTag read(byte[] bytes) throws IOException {
        return read(new ByteArrayInputStream(bytes));
    }

    public static CompoundTag read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(input));
        Type rootType = Type.byId(in.readUnsignedByte());
        if (rootType != Type.COMPOUND) {
            throw new IOException("NBT root must be a compound, got " + rootType);
        }
        readString(in); // root name
        return readCompound(in, 0);
    }

    public static byte[] write(CompoundTag root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        write(root, bytes);
        return bytes.toByteArray();
    }

    public static void write(CompoundTag root, OutputStream output) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(output));
        out.writeByte(Type.COMPOUND.id);
        out.writeUTF("");
        writePayload(out, root, 0);
        out.flush();
    }

    private static CompoundTag readCompound(DataInputStream in, int depth) throws IOException {
        if (depth > 512) {
            throw new IOException("NBT nesting too deep");
        }
        CompoundTag compound = new CompoundTag();
        while (true) {
            int id = in.readUnsignedByte();
            if (id == 0) {
                return compound;
            }
            Type type = Type.byId(id);
            String name = readString(in);
            compound.put(name, readPayload(in, type, depth + 1));
        }
    }

    private static Tag readPayload(DataInputStream in, Type type, int depth) throws IOException {
        return switch (type) {
            case BYTE -> new ByteTag(in.readByte());
            case SHORT -> new ShortTag(in.readShort());
            case INT -> new IntTag(in.readInt());
            case LONG -> new LongTag(in.readLong());
            case FLOAT -> new FloatTag(in.readFloat());
            case DOUBLE -> new DoubleTag(in.readDouble());
            case BYTE_ARRAY -> {
                int length = readLength(in);
                byte[] value = new byte[length];
                in.readFully(value);
                yield new ByteArrayTag(value);
            }
            case STRING -> new StringTag(readString(in));
            case LIST -> {
                Type elementType = Type.byId(in.readUnsignedByte());
                int length = readLength(in);
                List<Tag> values = new ArrayList<>(Math.min(length, 1024));
                for (int i = 0; i < length; i++) {
                    values.add(readPayload(in, elementType, depth + 1));
                }
                yield new ListTag(elementType, values);
            }
            case COMPOUND -> readCompound(in, depth);
            case INT_ARRAY -> {
                int length = readLength(in);
                int[] value = new int[length];
                for (int i = 0; i < length; i++) {
                    value[i] = in.readInt();
                }
                yield new IntArrayTag(value);
            }
            case LONG_ARRAY -> {
                int length = readLength(in);
                long[] value = new long[length];
                for (int i = 0; i < length; i++) {
                    value[i] = in.readLong();
                }
                yield new LongArrayTag(value);
            }
            case END -> throw new IOException("Unexpected END tag");
        };
    }

    private static void writePayload(DataOutputStream out, Tag tag, int depth) throws IOException {
        if (depth > 512) {
            throw new IOException("NBT nesting too deep");
        }
        switch (tag.type()) {
            case BYTE -> out.writeByte(((ByteTag) tag).value);
            case SHORT -> out.writeShort(((ShortTag) tag).value);
            case INT -> out.writeInt(((IntTag) tag).value);
            case LONG -> out.writeLong(((LongTag) tag).value);
            case FLOAT -> out.writeFloat(((FloatTag) tag).value);
            case DOUBLE -> out.writeDouble(((DoubleTag) tag).value);
            case BYTE_ARRAY -> {
                byte[] value = ((ByteArrayTag) tag).value;
                out.writeInt(value.length);
                out.write(value);
            }
            case STRING -> out.writeUTF(((StringTag) tag).value);
            case LIST -> {
                ListTag list = (ListTag) tag;
                out.writeByte(list.isEmpty() ? 0 : list.elementType().id);
                out.writeInt(list.size());
                for (Tag value : list.values()) {
                    writePayload(out, value, depth + 1);
                }
            }
            case COMPOUND -> {
                CompoundTag compound = (CompoundTag) tag;
                for (Map.Entry<String, Tag> entry : compound.entries().entrySet()) {
                    Tag value = entry.getValue();
                    if (value == null) {
                        continue;
                    }
                    out.writeByte(value.type().id);
                    out.writeUTF(entry.getKey());
                    writePayload(out, value, depth + 1);
                }
                out.writeByte(0);
            }
            case INT_ARRAY -> {
                int[] value = ((IntArrayTag) tag).value;
                out.writeInt(value.length);
                for (int i : value) {
                    out.writeInt(i);
                }
            }
            case LONG_ARRAY -> {
                long[] value = ((LongArrayTag) tag).value;
                out.writeInt(value.length);
                for (long v : value) {
                    out.writeLong(v);
                }
            }
            case END -> throw new IOException("Unexpected END tag");
        }
    }

    private static int readLength(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0) {
            throw new IOException("Negative NBT length " + length);
        }
        return length;
    }

    private static String readString(DataInputStream in) throws IOException {
        try {
            return in.readUTF();
        } catch (EOFException e) {
            throw new IOException("Truncated NBT string", e);
        }
    }
}
