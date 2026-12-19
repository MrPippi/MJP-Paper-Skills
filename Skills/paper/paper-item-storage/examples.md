# Paper Item Storage — Examples

## Example 1: Backpack item

**Input:**
```
a backpack item: right-click opens 27 slots that belong to the item, whoever carries it. Backpacks must not be put into backpacks
```

**Output — the item holds only an id, the contents live in the vault store:**

```java
package com.example.vault.backpack;

import com.example.vault.VaultService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/**
 * Create the {@link VaultService} with {@code item -> !Backpacks.isBackpack(plugin, item)}, so a backpack put into a vault or
 * backpack is handed back on closing.
 */
public final class Backpacks implements Listener {

    private static final String KEY = "backpack_id";

    private final Plugin plugin;
    private final VaultService vaults;

    public Backpacks(Plugin plugin, VaultService vaults) {
        this.plugin = plugin;
        this.vaults = vaults;
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.BROWN_WOOL);
        item.editMeta(meta -> {
            meta.itemName(Component.text("Backpack", NamedTextColor.GOLD));
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(key(plugin), PersistentDataType.STRING, UUID.randomUUID().toString());
        });
        return item;
    }

    public static boolean isBackpack(Plugin plugin, ItemStack item) {
        return item != null && item.getPersistentDataContainer().has(key(plugin), PersistentDataType.STRING);
    }

    public void open(Player player, ItemStack backpack) {
        vaults.open(player, UUID.fromString(backpack.getPersistentDataContainer().get(key(plugin), PersistentDataType.STRING)));
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick() || !isBackpack(plugin, event.getItem())) {
            return;
        }
        event.setCancelled(true);                    // do not place the wool
        open(event.getPlayer(), event.getItem());
    }

    private static NamespacedKey key(Plugin plugin) {
        return new NamespacedKey(plugin, KEY);
    }
}
```

Points:
- The contents are **not** stored in the item. An item that carries its contents is sent to every player who sees it, grows with every nested backpack, and when it gets too large the client is disconnected each time it logs in
- A copied backpack (creative mode, a duplication bug) has the same id and opens the same contents, so the copy creates no items
- Contents stay in the database after the item burns. Delete rows by `updated_at` if that matters

---

## Example 2: Kits in an editable YAML file

**Input:**
```
admins save their current inventory as a kit and can edit the file by hand afterwards
```

**Output — the readable format for few, hand-edited items:**

```java
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class KitFile {

    private KitFile() {
    }

    static void save(File file, Player from) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack item : from.getInventory().getStorageContents()) {
            if (item != null && !item.isEmpty()) {
                items.add(item);
            }
        }
        yaml.set("items", items);
        yaml.save(file);
    }

    /** load(...) throws on a broken file; loadConfiguration(...) would log it and return an empty kit. */
    static List<ItemStack> load(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        List<ItemStack> items = new ArrayList<>();
        for (Object entry : yaml.getList("items", List.of())) {
            if (!(entry instanceof ItemStack item)) {
                throw new InvalidConfigurationException("Not an item: " + entry);
            }
            items.add(item);
        }
        return List.copyOf(items);
    }
}
```

Points:
- YAML stores the item components as text together with the `DataVersion`, so files from older servers are upgraded as well
- Load kits once at startup and hand out `item.clone()`
- For player data use the byte format of the template: smaller, faster and not editable by accident
