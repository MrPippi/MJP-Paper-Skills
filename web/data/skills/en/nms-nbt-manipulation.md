# NMS NBT Manipulation

## Purpose

Read and write NBT data on items, entities, and block entities directly through NMS `CompoundTag`. For your own data use the Paper API (`PersistentDataContainer`, `DataComponentTypes.CUSTOM_DATA`) first; use this skill for vanilla NBT keys and low-level data manipulation.

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with trailing `// @1.21.11:` comments)
- Paperweight userdev 2.0.0-beta.24+
- Official Mojang names (no longer obfuscated since Minecraft 26.1)
- Java 21 (1.21.11) / 25 (26.3)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper

---

## Generated Code

### ItemNbtHelper.java

```java
// Read string NBT
Optional<String> getString(ItemStack item, String key)

// Write string NBT (returns an immutable copy)
ItemStack setString(ItemStack item, String key, String value)

// Read integer NBT
int getInt(ItemStack item, String key, int def)

// Write integer NBT
ItemStack setInt(ItemStack item, String key, int value)
```

### EntityNbtHelper.java

```java
// Read the entity's full CompoundTag
CompoundTag getTag(Entity entity)

// Change vanilla values, e.g. {Health:12f}, {NoAI:1b}; rejects players, ignores UUID, Pos and Passengers in the patch
void mergeTag(Entity entity, CompoundTag patch)
```

---

## Rules

- An entity keeps only the NBT keys its class knows, so a custom key written with `mergeTag` disappears at once: store custom entity data in the `PersistentDataContainer`
- Items are different: the `minecraft:custom_data` component keeps any key

---

## Thread Safety

- `ItemNbtHelper` operates on an NMS copy and can be called from any thread
- `EntityNbtHelper` accesses entity state and **must be called on the main thread**
