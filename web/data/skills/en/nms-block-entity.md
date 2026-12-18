# NMS Block Entity

## Purpose

Replace the block entity of a vanilla block with a subclass of it (a barrel in the template), so the block has its own server-side behavior and data: data survives restarts, logic runs every second, and the container still works.

A plugin cannot use a `BlockEntityType` of its own: the registry is frozen before plugins load, and a vanilla client that receives an unknown type is disconnected. So the block and its type stay vanilla, custom data goes into the `PersistentDataContainer`, which vanilla saves along, and the custom class is put back when the chunk loads. If you only need to store data, Bukkit's `TileState#getPersistentDataContainer` is enough.

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (no longer obfuscated since Minecraft 26.1)
- Java 21 (1.21.11) / 25 (26.3)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper

---

## Generated Code

### CustomBlockEntity.java

```java
public class CustomBlockEntity extends BarrelBlockEntity {

    static final NamespacedKey ENERGY = new NamespacedKey("myplugin", "stored_energy");

    public CustomBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public int getStoredEnergy() {
        return persistentDataContainer.getOrDefault(ENERGY, PersistentDataType.INTEGER, 0);
    }

    public void setStoredEnergy(int energy) {
        persistentDataContainer.set(ENERGY, PersistentDataType.INTEGER, Math.clamp(energy, 0, MAX_ENERGY));
        setChanged();   // otherwise the chunk may not be saved
    }
}
```

### CustomBlockEntities.java

```java
CustomBlockEntities generators = new CustomBlockEntities(plugin);
generators.start();                              // registers events, restores blocks in loaded chunks, ticks every second
generators.place(block, player.getName());       // keeps the contents if it already is a barrel
```

### BlockEntityHelper.java

```java
Optional<CustomBlockEntity> be = BlockEntityHelper.getCustom(location);
```

---

## Rules

- Custom fields and extra NBT keys are lost, because after a restart the block is loaded as the vanilla class
- The client only knows a barrel: show custom data with a Display entity, the action bar or a menu
- Breaking the block discards its block entity; copy the data to the drop in `BlockBreakEvent` if you need it
- Runtime-verified on Paper 26.3 and 1.21.11: the barrel keeps its contents, it ticks every second, and after a restart owner, energy and contents are still there and it keeps ticking

---

## Thread Safety

- All BlockEntity operations **must be called on the main thread**
