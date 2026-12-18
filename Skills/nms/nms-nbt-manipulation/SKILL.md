---
name: nms-nbt-manipulation
description: "直接操作 CompoundTag 讀寫物品、實體、方塊實體的 NBT 資料（Paper NMS + Mojang-mapped）/ Read and write NBT data on items, entities, and block entities via CompoundTag"
---

# NMS NBT Manipulation

## Skill Name

`nms-nbt-manipulation`

## Purpose

Read and write NBT data on items, entities, and block entities directly through the NMS `CompoundTag` for lower-level persistence and data manipulation.

### Alternatives

For your own data, use the Paper API first: `PersistentDataContainer` (on entities, block entities and `ItemStack#editPersistentDataContainer`) and `DataComponentTypes.CUSTOM_DATA`. Use this skill when you must read or write vanilla NBT keys or other components directly.

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (Minecraft is no longer obfuscated since 26.1)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- "NBT", "CompoundTag", "NBT 讀寫", "物品 NBT", "實體 NBT"
- "nbt manipulation", "compound tag", "item nbt", "entity nbt", "nbt data"
- "持久化", "NBT 持久化", "nbt persistence"

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.nbt` | Package of the generated classes |
| `target` | `item` / `entity` / `block` | Operation target (item, entity, block entity) |
| `class_name` | `NbtHelper` | Utility class name |

## Outputs

- `ItemNbtHelper.java` - Item NBT read/write utility
- `EntityNbtHelper.java` - Entity NBT read/write utility
- `NbtSerializer.java` (optional) - NBT serialization utility for custom objects

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Key dependency:

```groovy
dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}
```

## Code Template

### `ItemNbtHelper.java`

```java
package com.example.nbt;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.bukkit.craftbukkit.inventory.CraftItemStack;

import java.util.Optional;

/**
 * Reads and writes custom item NBT.
 * Since 1.20.5 items no longer have getTag()/getOrCreateTag(); custom NBT is stored in the {@code minecraft:custom_data} component.
 */
@SuppressWarnings("UnstableApiUsage")
public final class ItemNbtHelper {

    private ItemNbtHelper() {}

    /** Reads a copy of the item's custom_data (an empty CompoundTag if absent). */
    private static CompoundTag readTag(org.bukkit.inventory.ItemStack item) {
        ItemStack nms = CraftItemStack.asNMSCopy(item);
        return nms.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    /** Reads a string NBT value. */
    public static Optional<String> getString(org.bukkit.inventory.ItemStack item, String key) {
        // 1.21.5+ CompoundTag getters return Optional directly
        return readTag(item).getString(key);
    }

    /** Writes a string NBT value and returns the modified Bukkit ItemStack (immutable pattern). */
    public static org.bukkit.inventory.ItemStack setString(
            org.bukkit.inventory.ItemStack item, String key, String value) {
        ItemStack nms = CraftItemStack.asNMSCopy(item);
        CustomData.update(DataComponents.CUSTOM_DATA, nms, tag -> tag.putString(key, value));
        return CraftItemStack.asBukkitCopy(nms);
    }

    /** Reads an integer NBT value. */
    public static int getInt(org.bukkit.inventory.ItemStack item, String key, int def) {
        return readTag(item).getIntOr(key, def);
    }

    /** Writes an integer NBT value and returns the modified Bukkit ItemStack. */
    public static org.bukkit.inventory.ItemStack setInt(
            org.bukkit.inventory.ItemStack item, String key, int value) {
        ItemStack nms = CraftItemStack.asNMSCopy(item);
        CustomData.update(DataComponents.CUSTOM_DATA, nms, tag -> tag.putInt(key, value));
        return CraftItemStack.asBukkitCopy(nms);
    }

    /** Removes the given NBT key (the component is removed when custom_data becomes empty). */
    public static org.bukkit.inventory.ItemStack removeKey(
            org.bukkit.inventory.ItemStack item, String key) {
        ItemStack nms = CraftItemStack.asNMSCopy(item);
        CustomData.update(DataComponents.CUSTOM_DATA, nms, tag -> tag.remove(key));
        return CraftItemStack.asBukkitCopy(nms);
    }

    /** Checks whether the given key exists. */
    public static boolean hasKey(org.bukkit.inventory.ItemStack item, String key) {
        ItemStack nms = CraftItemStack.asNMSCopy(item);
        return nms.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(key);
    }
}
```

### `EntityNbtHelper.java`

```java
package com.example.nbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.bukkit.craftbukkit.entity.CraftEntity;

import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public final class EntityNbtHelper {

    /** Identity, position and passengers belong to the world, not to the entity's data: changing them by load() corrupts its tracking. */
    private static final List<String> PROTECTED_KEYS = List.of("id", "UUID", "Pos", "Passengers");

    private EntityNbtHelper() {}

    /**
     * Reads the entity's full NBT CompoundTag (position, motion, custom data, etc.).
     * Must be called on the main thread.
     */
    public static CompoundTag getTag(org.bukkit.entity.Entity entity) {
        Entity nms = ((CraftEntity) entity).getHandle();
        // 1.21.6+ Entity serialization goes through ValueOutput; TagValueOutput is backed by a CompoundTag
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, nms.registryAccess());
        nms.saveWithoutId(output);
        return output.buildResult();
    }

    /** Reads a top-level string of the entity's vanilla NBT. For your own data use the PersistentDataContainer, see {@link #mergeTag}. */
    public static String getString(org.bukkit.entity.Entity entity, String key, String def) {
        return getTag(entity).getStringOr(key, def);
    }

    /**
     * Changes vanilla values of an entity, like /data merge entity: {@code {Health:12f}}, {@code {NoAI:1b}}. Must be called on the main thread.
     * Keys the entity class does not know are dropped right away, so this cannot store custom data. UUID, position and passengers in
     * the patch are ignored; teleport with the Bukkit API.
     *
     * @throws IllegalArgumentException for players: load() is only valid before a player joins, and would desync client and server
     */
    public static void mergeTag(org.bukkit.entity.Entity entity, CompoundTag patch) {
        Entity nms = ((CraftEntity) entity).getHandle();
        if (nms instanceof Player) {
            throw new IllegalArgumentException("Cannot merge NBT into a player; use the Bukkit API or the PersistentDataContainer");
        }
        CompoundTag changes = patch.copy();
        PROTECTED_KEYS.forEach(changes::remove);
        CompoundTag current = getTag(entity);
        current.merge(changes);
        nms.load(TagValueInput.create(ProblemReporter.DISCARDING, nms.registryAccess(), current));
    }
}
```

### `NbtSerializer.java` (custom object serialization example)

```java
package com.example.nbt;

import net.minecraft.nbt.CompoundTag;

/** Demonstrates serializing/deserializing a custom object to/from a CompoundTag. */
public final class NbtSerializer {

    private NbtSerializer() {}

    public record PlayerData(String name, int level, double exp) {}

    public static CompoundTag serialize(PlayerData data) {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", data.name());
        tag.putInt("level", data.level());
        tag.putDouble("exp", data.exp());
        return tag;
    }

    public static PlayerData deserialize(CompoundTag tag) {
        // 1.21.5+: getXxx(key) returns Optional, getXxxOr(key, default) returns the raw value
        return new PlayerData(
            tag.getStringOr("name", ""),
            tag.getIntOr("level", 0),
            tag.getDoubleOr("exp", 0.0)
        );
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── nbt/
    ├── ItemNbtHelper.java
    ├── EntityNbtHelper.java
    └── NbtSerializer.java
```

## Thread Safety

- ✅ `ItemNbtHelper` methods operate on NMS copies (the original is not modified) and can be called from any thread
- ⚠️ `EntityNbtHelper.getTag()` / `mergeTag()` access entity state and **must be called on the main thread**
- ⚠️ `nms.save()` / `nms.load()` are not thread-safe; make sure they are called inside the Bukkit scheduler
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| `getTag()` / `getOrCreateTag()` method not found | Since 1.20.5 item NBT lives in the `minecraft:custom_data` component | Use `ItemNbtHelper` (`DataComponents.CUSTOM_DATA` + `CustomData.update()`) |
| Entity duplicates, vanishes or cannot be targeted after merging data | `load()` overwrote its position or UUID while it is tracked by the world | Use `mergeTag`, which ignores `id`, `UUID`, `Pos` and `Passengers` |
| `IllegalArgumentException: Cannot merge NBT into a player` | `load()` on an online player resets state the client does not learn about | Change players through the Bukkit API |
| `ClassCastException: CraftEntity` | A plugin replaced the entity implementation | Use `nms-reflection-bridge` to obtain the handle |
| Custom entity NBT key is gone right after writing | Entities keep only the keys their class reads; unknown ones are dropped by `load()` | Store custom entity data in the PersistentDataContainer (examples.md, Example 3); items are different, their `custom_data` component keeps any key |
