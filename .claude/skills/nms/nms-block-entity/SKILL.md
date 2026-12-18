---
name: nms-block-entity
description: "以原版方塊實體的子類別實作自定義方塊實體：資料存 PersistentDataContainer、定時執行邏輯、區塊載入或重啟後自動換回（Paper NMS + Mojang-mapped）/ Custom block entities as subclasses of a vanilla one (a barrel in the template): data in the PersistentDataContainer, logic every second, put back after chunk loads and restarts"
---

# NMS Block Entity

## Skill Name

`nms-block-entity`

## Purpose

Give a placed block its own server-side behavior and data by replacing its block entity with a subclass of the vanilla one (here a barrel): data survives restarts, logic runs every second, and the container still works as usual.

### Why a subclass of a vanilla block entity

- A block entity type of your own cannot be used by a plugin: the registry is frozen before plugins load, and a vanilla client that receives an unknown type id in a chunk packet is disconnected
- So the block and its type stay vanilla (`minecraft:barrel`). The server writes and loads it as a barrel: fields of the subclass would be lost, but its `PersistentDataContainer` is kept. All custom data therefore lives there, and the custom class is put back when the chunk loads
- The client only knows a barrel. Show custom data with a Display entity, the action bar or a menu

If you only need data on a block, `TileState#getPersistentDataContainer` (Bukkit API) is enough, without NMS.

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (Minecraft is no longer obfuscated since 26.1)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- 「BlockEntity」「TileEntity」「自定義方塊實體」「block entity」「tile entity」
- 「方塊 tick」「block tick」「BlockEntityTicker」「方塊 NBT」「block nbt」
- 「自定義方塊 NMS」「custom block nms」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.block` | Package for the generated classes |
| `entity_class_name` | `GeneratorBlockEntity` | BlockEntity subclass name |
| `has_ticker` | `true` | Whether tick logic is needed |
| `base_block` | `BARREL` | Vanilla block with a block entity to use as the carrier; extend the matching class |

## Outputs

- `CustomBlockEntity.java` — the subclass: data in the PersistentDataContainer, tick logic
- `CustomBlockEntities.java` — installs it on a block, puts it back after a chunk load or restart, ticks it
- `BlockEntityHelper.java` — utility for getting a BlockEntity in the world

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Key dependency:

```groovy
dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}
```

## Code Template

### `CustomBlockEntity.java`

```java
package com.example.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

/**
 * A barrel that stores energy. Custom data is read from and written to the PersistentDataContainer directly: it is the only part of
 * this class that vanilla saves. Main thread only.
 */
@SuppressWarnings("UnstableApiUsage")
public class CustomBlockEntity extends BarrelBlockEntity {

    static final int MAX_ENERGY = 1000;
    private static final int ENERGY_PER_SECOND = 10;

    /** Marks the block as ours and holds the energy. Use your plugin's own namespace. */
    static final NamespacedKey ENERGY = new NamespacedKey("myplugin", "stored_energy");
    private static final NamespacedKey OWNER = new NamespacedKey("myplugin", "owner_name");

    public CustomBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    /** Called once per second by {@link CustomBlockEntities} while the chunk is loaded. */
    void tickSecond() {
        if (getStoredEnergy() < MAX_ENERGY) {
            setStoredEnergy(getStoredEnergy() + ENERGY_PER_SECOND);
        }
    }

    public int getStoredEnergy() {
        return persistentDataContainer.getOrDefault(ENERGY, PersistentDataType.INTEGER, 0);
    }

    public void setStoredEnergy(int energy) {
        persistentDataContainer.set(ENERGY, PersistentDataType.INTEGER, Math.clamp(energy, 0, MAX_ENERGY));
        setChanged();   // otherwise the chunk may not be saved
    }

    public String getOwnerName() {
        return persistentDataContainer.getOrDefault(OWNER, PersistentDataType.STRING, "");
    }

    public void setOwnerName(String name) {
        persistentDataContainer.set(OWNER, PersistentDataType.STRING, name);
        setChanged();
    }
}
```

### `CustomBlockEntities.java` (install, reload, tick)

```java
package com.example.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Main thread only. Create it once and call {@link #start()} in onEnable. */
@SuppressWarnings("UnstableApiUsage")
public final class CustomBlockEntities implements Listener {

    private static final Material CARRIER = Material.BARREL;   // must match the superclass of CustomBlockEntity
    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final Set<CustomBlockEntity> active = new HashSet<>();

    public CustomBlockEntities(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickAll, TICKS_PER_SECOND, TICKS_PER_SECOND);
        for (World world : plugin.getServer().getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                restore(chunk);
            }
        }
    }

    /** Turns the block into a custom one. A barrel that is already there keeps its contents; any other block is replaced. */
    public CustomBlockEntity place(Block block, String ownerName) {
        if (block.getType() != CARRIER) {
            block.setType(CARRIER);
        }
        CustomBlockEntity custom = install(block);
        custom.setStoredEnergy(custom.getStoredEnergy());   // writes the marker
        custom.setOwnerName(ownerName);
        return custom;
    }

    /** The chunk was loaded with plain barrels; those carrying our data become custom again. */
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        restore(event.getChunk());
    }

    private void restore(Chunk chunk) {
        for (BlockState state : List.copyOf(chunk.getTileEntities(block -> block.getType() == CARRIER, false))) {
            if (state instanceof TileState tile && tile.getPersistentDataContainer().has(CustomBlockEntity.ENERGY)) {
                install(state.getBlock());
            }
        }
    }

    private CustomBlockEntity install(Block block) {
        ServerLevel level = ((CraftWorld) block.getWorld()).getHandle();
        BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        BlockEntity old = level.getBlockEntity(pos);
        if (old instanceof CustomBlockEntity custom) {
            active.add(custom);
            return custom;
        }
        CustomBlockEntity custom = new CustomBlockEntity(pos, level.getBlockState(pos));
        if (old != null) {   // contents, name, lock and PersistentDataContainer
            custom.loadWithComponents(TagValueInput.create(
                ProblemReporter.DISCARDING, level.registryAccess(), old.saveWithFullMetadata(level.registryAccess())));
        }
        level.setBlockEntity(custom);
        active.add(custom);
        return custom;
    }

    private void tickAll() {
        active.removeIf(BlockEntity::isRemoved);   // broken, replaced, or its chunk was unloaded
        active.forEach(CustomBlockEntity::tickSecond);
    }
}
```

### `BlockEntityHelper.java`(world operation utility)

```java
package com.example.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;

import java.util.Optional;

@SuppressWarnings("UnstableApiUsage")
public final class BlockEntityHelper {

    private BlockEntityHelper() {}

    /** Gets the BlockEntity at the given location (returns empty if the type does not match). */
    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity> Optional<T> get(
            Location loc, Class<T> type) {
        net.minecraft.world.level.Level level = ((CraftWorld) loc.getWorld()).getHandle();
        BlockPos pos = new BlockPos(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        BlockEntity be = level.getBlockEntity(pos);
        if (type.isInstance(be)) return Optional.of(type.cast(be));
        return Optional.empty();
    }

    /** Gets the custom BlockEntity at the given location. */
    public static Optional<CustomBlockEntity> getCustom(Location loc) {
        return get(loc, CustomBlockEntity.class);
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── block/
    ├── CustomBlockEntity.java
    ├── CustomBlockEntities.java
    └── BlockEntityHelper.java
```

## Thread Safety

- ⚠️ All BlockEntity operations (read, modify, install) **must be called on the main thread**
- ⚠️ `tickSecond()` runs on the main thread for every loaded custom block; do not perform blocking IO inside it
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| Custom data is gone after a restart | It was kept in fields or in extra NBT keys; the block is loaded as the vanilla class, which drops unknown keys | Keep it in `persistentDataContainer` and call `setChanged()` |
| `getCustom()` is empty after a restart or chunk reload | The custom class was not put back | Register `CustomBlockEntities` and call `start()` in `onEnable` |
| `getBlockEntity()` returns null | No BlockEntity at the block position | Verify the block type supports a BlockEntity |
| `Trying to set block entity ... but state ... does not allow it` | The superclass does not belong to this block | Extend the vanilla class of the carrier block (barrel -> `BarrelBlockEntity`) |
| `IllegalStateException: Registry is already frozen` when creating a `BlockEntityType` | Plugins cannot add block entity types | Reuse the vanilla type as described above |
| Broken block drops a plain barrel | Breaking a block discards its block entity | Handle `BlockBreakEvent` and copy the data to the dropped item |
| `NoSuchMethodError` after a Paper update | The server-side signatures changed | Keep all of this in one package behind a version guard (`references/paper-nms-platform.md` §8) |
