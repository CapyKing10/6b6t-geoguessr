package dev.geoguessr.core;

import dev.geoguessr.core.nbt.Nbt.CompoundTag;
import dev.geoguessr.core.nbt.Nbt.ListTag;
import dev.geoguessr.core.nbt.Nbt.StringTag;
import dev.geoguessr.core.nbt.Nbt.Tag;

import java.util.ArrayList;
import java.util.Set;

/**
 * Removes data that could leak the original world location: player-authored
 * text, saved maps/books, frames/paintings/armour stands, command/structure
 * blocks and other player-placed metadata. Terrain and ordinary mobs/chests stay.
 */
public final class WorldScrubber {
    private static final Set<String> BANNED_BLOCK_ENTITIES = Set.of(
            "sign", "hanging_sign", "banner", "wall_banner", "map", "lectern", "jukebox",
            "decorated_pot", "chiseled_bookshelf", "command_block", "repeating_command_block",
            "chain_command_block", "structure_block", "jigsaw", "structure_void"
    );
    private static final Set<String> BANNED_ENTITY_IDS = Set.of(
            "item_frame", "glow_item_frame", "painting", "armor_stand", "player", "item",
            "leash_knot", "mannequin"
    );
    private static final Set<String> BANNED_ITEM_IDS = Set.of(
            "filled_map", "map", "written_book", "writable_book", "knowledge_book", "debug_stick",
            "structure_block", "jigsaw", "command_block", "repeating_command_block", "chain_command_block"
    );
    private static final Set<String> CONTAINER_LIST_KEYS = Set.of(
            "Items", "items", "Inventory", "inventory", "container", "EnderItems"
    );
    private static final Set<String> TEXT_KEYS = Set.of(
            "CustomName", "custom_name", "Lore", "lore", "ItemName", "item_name",
            "filtered_custom_name", "filtered_item_name"
    );
    private static final Set<String> TEXT_COMPONENTS = Set.of(
            "minecraft:custom_name", "minecraft:item_name", "minecraft:lore",
            "minecraft:written_book_content", "minecraft:writable_book_content",
            "minecraft:map_id", "minecraft:map_color", "minecraft:map_decorations",
            "minecraft:container_loot"
    );
    private static final Set<String> MAP_COMPONENTS = Set.of(
            "minecraft:map_id", "minecraft:map_color", "minecraft:map_decorations",
            "minecraft:written_book_content", "minecraft:writable_book_content"
    );

    private WorldScrubber() {
    }

    public static void scrubChunk(CompoundTag chunk) {
        scrubContainerList(chunk.getList("block_entities"), "id", BANNED_BLOCK_ENTITIES);
        scrubContainerList(chunk.getList("Entities"), "id", BANNED_ENTITY_IDS);
        scrubRecursively(chunk, 0);
    }

    public static void scrubEntityChunk(CompoundTag root) {
        scrubContainerList(root.getList("Entities"), "id", BANNED_ENTITY_IDS);
        scrubRecursively(root, 0);
    }

    public static void scrubEntity(CompoundTag entity) {
        scrubRecursively(entity, 0);
    }

    private static void scrubContainerList(ListTag list, String idKey, Set<String> bannedIds) {
        if (list == null) {
            return;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            Tag tag = list.get(i);
            if (tag instanceof CompoundTag compound) {
                String id = stripNamespace(compound.getString(idKey, ""));
                if (bannedIds.contains(id)) {
                    list.remove(i);
                }
            }
        }
    }

    private static void scrubRecursively(CompoundTag compound, int depth) {
        if (depth > 64) {
            return;
        }
        for (String key : new ArrayList<>(compound.keys())) {
            if (TEXT_KEYS.contains(key)) {
                compound.remove(key);
                continue;
            }
            Tag tag = compound.get(key);
            if (CONTAINER_LIST_KEYS.contains(key) && tag instanceof ListTag list) {
                scrubItemStacks(list);
                continue;
            }
            if (tag instanceof CompoundTag child) {
                if (child.contains("id") && isItemStackLike(child)) {
                    // Single item stack under keys such as Item, Book, record_item.
                    if (isBannedItemStack(child)) {
                        compound.remove(key);
                    } else {
                        scrubItemStack(child, depth + 1);
                    }
                } else {
                    scrubRecursively(child, depth + 1);
                }
            } else if (tag instanceof ListTag list) {
                for (int i = list.size() - 1; i >= 0; i--) {
                    Tag element = list.get(i);
                    if (element instanceof CompoundTag child) {
                        if (child.contains("id") && isItemStackLike(child)
                                && !child.contains("Pos") && !child.contains("Brain")) {
                            if (isBannedItemStack(child)) {
                                list.remove(i);
                            } else {
                                scrubItemStack(child, depth + 1);
                            }
                        } else {
                            scrubRecursively(child, depth + 1);
                        }
                    }
                }
            }
        }
    }

    private static boolean isItemStackLike(CompoundTag compound) {
        // Item stacks have an id, a count (or Count), and never a Pos list / entity brain.
        if (!(compound.get("id") instanceof StringTag)) {
            return false;
        }
        return compound.contains("count") || compound.contains("Count");
    }

    private static boolean isBannedItemStack(CompoundTag stack) {
        String id = stripNamespace(stack.getString("id", ""));
        if (BANNED_ITEM_IDS.contains(id)) {
            return true;
        }
        CompoundTag components = stack.getCompound("components");
        if (components != null && hasAny(components, MAP_COMPONENTS)) {
            return true;
        }
        CompoundTag legacyTag = stack.getCompound("tag");
        return legacyTag != null && (legacyTag.contains("map") || legacyTag.contains("Map")
                || legacyTag.contains("pages") || legacyTag.contains("author")
                || legacyTag.contains("Decorations") || legacyTag.contains("map_decorations"));
    }

    private static void scrubItemStacks(ListTag list) {
        for (int i = list.size() - 1; i >= 0; i--) {
            Tag element = list.get(i);
            if (element instanceof CompoundTag stack && isItemStackLike(stack)) {
                if (isBannedItemStack(stack)) {
                    list.remove(i);
                } else {
                    scrubItemStack(stack, 0);
                }
            }
        }
    }

    private static void scrubItemStack(CompoundTag stack, int depth) {
        CompoundTag components = stack.getCompound("components");
        if (components != null) {
            for (String key : new ArrayList<>(components.keys())) {
                if (TEXT_COMPONENTS.contains(key)) {
                    components.remove(key);
                }
            }
        }
        CompoundTag legacyTag = stack.getCompound("tag");
        if (legacyTag != null) {
            legacyTag.remove("display");
            legacyTag.remove("pages");
            legacyTag.remove("author");
            legacyTag.remove("title");
            legacyTag.remove("Decorations");
            legacyTag.remove("Map");
            legacyTag.remove("map");
            // Nested container items (shulker boxes, bundles) are scrubbed too.
            scrubRecursively(legacyTag, depth + 1);
        }
    }

    private static boolean hasAny(CompoundTag compound, Set<String> keys) {
        for (String key : keys) {
            if (compound.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private static String stripNamespace(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
