# examples — nms-block-entity

## Example 1: Read BlockEntity data

**Input:**
```
package_name: com.example.block
entity_class_name: GeneratorBlockEntity
has_ticker: true
```

**Output — show stored energy when a player right-clicks the block:**
```java
@EventHandler
public void onInteract(PlayerInteractEvent event) {
    if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
    if (event.getHand() != EquipmentSlot.HAND) return;   // the event also fires for the off hand
    Block block = event.getClickedBlock();
    if (block == null) return;

    BlockEntityHelper.getCustom(block.getLocation()).ifPresent(be -> {
        event.getPlayer().sendMessage(Component.text("Stored energy: ", NamedTextColor.GOLD)
            .append(Component.text(be.getStoredEnergy(), NamedTextColor.YELLOW)));
        event.getPlayer().sendMessage(Component.text("Owner: ", NamedTextColor.GOLD)
            .append(Component.text(String.valueOf(be.getOwnerName()), NamedTextColor.WHITE)));
    });
}
```

---

## Example 2: Place a generator and charge it

**Input:**
```
package_name: com.example.block
base_block: BARREL
```

**Output — main thread only:**
```java
private CustomBlockEntities generators;

@Override
public void onEnable() {
    generators = new CustomBlockEntities(this);
    generators.start();   // also restores generators in chunks that are already loaded
}

public void createGenerator(Player player, Block block) {
    generators.place(block, player.getName());
}

public void chargeGenerator(Location loc, int amount) {
    BlockEntityHelper.getCustom(loc).ifPresent(be ->
        be.setStoredEnergy(be.getStoredEnergy() + amount)); // capped at MAX_ENERGY and marked for saving
}
```

---

## Example 3: Different logic per second

**Input:**
```
package_name: com.example.block
has_ticker: true
```

Vanilla calls a `BlockEntityTicker` that belongs to the *block*, and a barrel has none, so `CustomBlockEntities` ticks the blocks itself.
Change `tickSecond()` for other logic, for example turning energy into items (`BarrelBlockEntity` is a `Container`):

```java
void tickSecond() {
    if (getStoredEnergy() < 100) {
        setStoredEnergy(getStoredEnergy() + 10);
        return;
    }
    org.bukkit.inventory.Inventory inventory = new org.bukkit.craftbukkit.inventory.CraftInventory(this);
    if (inventory.addItem(org.bukkit.inventory.ItemStack.of(org.bukkit.Material.DIAMOND)).isEmpty()) {
        setStoredEnergy(0);
    }
}
```

---

## Example 4: Check that the data survives a restart

**Input:**
```
package_name: com.example.block
```

1. Place a generator with `createGenerator`, note its energy, and put an item into the barrel
2. Restart the server and right-click the block (Example 1): owner, energy and the item are still there, and the energy keeps rising
3. Remove the plugin and start again: the block is an ordinary barrel with its contents; the world still loads
