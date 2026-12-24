---
name: paper-temporary-inventory
description: "暫時取走玩家背包並安全歸還：Kit 編輯器、競技場與小遊戲發裝、觀戰、管理員模式；真實物品存進玩家自己的 PDC，與背包一起存檔，斷線、死亡、關服、當機都不會遺失或複製；編輯期間防止撿取、丟棄、放進箱子、游標與合成格流出 / Replace a player's inventory for a while and give it back safely: kit editors, arena and minigame loadouts, spectating, staff mode; the real items go into the player's own PDC and are saved together with the inventory, so quit, death, shutdown and crash neither lose nor duplicate them; guards against pickup, drop, containers, cursor and crafting grid"
---

# Paper Temporary Inventory

## Skill Name

`paper-temporary-inventory`

## Purpose

Any feature that puts a player's real items aside and gives them other ones for a while: a kit editor, a duel or minigame loadout, spectating, staff mode. The easy part is `getContents()` and `setContents()`. The part that loses players' items is what happens in between.

**The rule: store the real items in the player's own `PersistentDataContainer`, not in a separate file, database or map.** The server writes the inventory and the PDC into the same player file in one go, so the two can never disagree:

| Where the real items wait | Server killed after an autosave during the loan | Server killed just after the loan ended |
|------|------|------|
| A `Map` in memory | real items gone | real items gone |
| A separate file or database, deleted at the end | restored | **real items gone**: the copy is deleted, but the player file on disk still holds the borrowed items |
| The player's PDC (this template) | restored | restored: the player file still holds both |

A separate file can only be made safe by calling `player.saveData()` before deleting it. The PDC needs no order at all.

| Problem | Approach in this template |
|------|------|
| Player quits, or the server stops | Give the items back in `PlayerQuitEvent` and `onDisable`; both run before the player file is written |
| Server is killed | `PlayerJoinEvent` finds the PDC entry and gives the items back |
| Player dies | The borrowed items are taken out of the drops; the real items drop (or stay, with `keepInventory`) exactly once |
| Items on the cursor or in the 2x2 crafting grid | They are not part of `getContents()`. Both are emptied before the real items return, otherwise closing the inventory hands them over later |
| Picked up items vanish or end up in the kit | `LoanGuard` cancels pickup, drop, opening containers, placing and using items |
| Starting twice overwrites the real items with borrowed ones | `begin` refuses while a loan is active |

## Paper Version Requirements

- Paper 1.21.11 / 26.3: the same code on both; compile-verified on both
- `ItemStack.serializeItemsAsBytes` keeps all item data and upgrades it when Minecraft is updated
- **Folia**: every call must run on the player's region thread. Not tested on Folia
- **Spigot**: `serializeItemsAsBytes` is Paper API

## Triggers

- 「Kit 編輯器」「編輯背包」「暫存背包」「背包快照」「還原背包」「競技場發裝」「小遊戲背包」
- 「kit editor」「loadout」「save and restore inventory」「temporary inventory」「inventory snapshot」「staff mode inventory」「minigame inventory」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `borrowed` | the player's kit | What the player holds during the loan |
| `usable` | `false` for an editor, `true` for a duel | Whether the player may use, drop and pick up items; decides if `LoanGuard` is registered |

## Outputs

- `InventoryLoan.java` — puts the real items aside and gives them back; quit, join, death and disable
- `LoanGuard.java` — keeps items inside while the player only arranges them
- `LoanPlugin.java` — wiring

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). Only `paper-api` (`compileOnly`).

## Code Template

### `InventoryLoan.java`

```java
package com.example.loan;

import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Lends a player another inventory. The real items wait in the player's own data container, which the server saves in
 * the same file as the inventory: whatever is on disk, the two always belong together. Main thread only.
 */
public final class InventoryLoan implements Listener {

    private final NamespacedKey realItems;

    public InventoryLoan(Plugin plugin) {
        this.realItems = new NamespacedKey(plugin, "real_items");
    }

    public boolean isActive(Player player) {
        return player.getPersistentDataContainer().has(realItems, PersistentDataType.BYTE_ARRAY);
    }

    /**
     * Puts the real items aside and hands out {@code borrowed}, in the order of {@code getContents()}.
     *
     * @return false if a loan is already active (a second one would overwrite the real items) or the player is dead
     */
    public boolean begin(Player player, ItemStack[] borrowed) {
        if (isActive(player) || player.isDead()) {
            return false;
        }
        player.closeInventory();                             // returns the cursor and the crafting grid to the inventory first
        byte[] real = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
        player.getPersistentDataContainer().set(realItems, PersistentDataType.BYTE_ARRAY, real);
        player.getInventory().setContents(borrowed);
        return true;
    }

    /**
     * What the player holds now, for saving an arrangement. Call it before {@link #end}.
     * Items on the cursor or in the crafting grid are put back into the inventory first.
     */
    public ItemStack[] borrowedItems(Player player) {
        player.closeInventory();
        return player.getInventory().getContents();
    }

    /** Takes the borrowed items away and gives the real ones back in their slots. Does nothing without a loan. */
    public void end(Player player) {
        ItemStack[] real = take(player);
        if (real == null) {
            return;
        }
        clearLooseItems(player);
        player.getInventory().setContents(real);             // replaces every slot, so nothing borrowed is left
    }

    /** For onDisable, and for onEnable after a plugin reload. */
    public void endAll(Server server) {
        server.getOnlinePlayers().forEach(this::end);
    }

    private ItemStack[] take(Player player) {
        byte[] real = player.getPersistentDataContainer().get(realItems, PersistentDataType.BYTE_ARRAY);
        if (real == null) {
            return null;
        }
        ItemStack[] items = ItemStack.deserializeItemsFromBytes(real);   // throws on damaged data: then the entry must stay
        player.getPersistentDataContainer().remove(realItems);
        return items;
    }

    /** The cursor and the 2x2 grid are not in getContents(); closing the screen later would add them to the real items. */
    private static void clearLooseItems(Player player) {
        player.setItemOnCursor(null);
        if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid) {
            grid.clear();
        }
    }

    /** The loan did not end properly: the server was killed. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        end(event.getPlayer());
    }

    /** Runs before the player file is written. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        end(event.getPlayer());
    }

    /** First of all listeners, so that others see the real drops (graves, death chests, kill logs). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        ItemStack[] real = take(event.getPlayer());
        if (real == null) {
            return;
        }
        clearLooseItems(event.getPlayer());
        event.getPlayer().getInventory().setContents(real);  // the server empties it after the event unless keepInventory is on
        event.getDrops().clear();
        if (!event.getKeepInventory()) {
            for (ItemStack item : real) {
                if (item != null && !item.isEmpty()) {
                    event.getDrops().add(item);
                }
            }
        }
    }
}
```

### `LoanGuard.java`

Register it when the player only arranges items. Leave it out when they are meant to fight or build with them.

```java
package com.example.loan;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** During a loan nothing enters or leaves the player's inventory. */
public final class LoanGuard implements Listener {

    private final InventoryLoan loans;

    public LoanGuard(InventoryLoan loans) {
        this.loans = loans;
    }

    private void block(Player player, Cancellable event) {
        if (loans.isActive(player)) {
            event.setCancelled(true);
        }
    }

    /** Would end up in the arrangement, or disappear when the real items return. */
    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            block(player, event);
        }
    }

    /** Q, clicking outside the window, and dropping from the cursor. */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        block(event.getPlayer(), event);
    }

    /** Chests, ender chests, other plugins' menus. The player's own inventory screen does not fire this event. */
    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            block(player, event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        block(event.getPlayer(), event);
    }

    /** Eating, drinking, throwing, putting an item into a block. */
    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        block(event.getPlayer(), event);
    }

    /** Item frames, allays, trading. */
    @EventHandler(ignoreCancelled = true)
    public void onUseOnEntity(PlayerInteractEntityEvent event) {
        block(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        block(event.getPlayer(), event);
    }
}
```

### `LoanPlugin.java`

```java
package com.example.loan;

import org.bukkit.plugin.java.JavaPlugin;

public final class LoanPlugin extends JavaPlugin {

    private InventoryLoan loans;

    @Override
    public void onEnable() {
        loans = new InventoryLoan(this);
        getServer().getPluginManager().registerEvents(loans, this);
        getServer().getPluginManager().registerEvents(new LoanGuard(loans), this);
        loans.endAll(getServer());                           // players who are online after a plugin reload
    }

    @Override
    public void onDisable() {
        if (loans != null) {
            loans.endAll(getServer());                       // the server saves the players after disabling plugins
        }
    }

    /** For the feature that lends the items (command, menu, arena). */
    public InventoryLoan loans() {
        return loans;
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/loan/
├── InventoryLoan.java   <- PDC, begin / end, quit, join, death
├── LoanGuard.java       <- only for editors
└── LoanPlugin.java
```

## Thread Safety

- Main thread only: inventory, PDC and events. Serializing one inventory is fast enough for the main thread
- Never load the borrowed items between putting the real ones aside and handing out the others. Load the kit first, then call `begin`
- See [`references/paper-threading.md`](references/paper-threading.md)

### Rules for features built on it

| Topic | Rule |
|------|------|
| Saving an arrangement | Do not trust what the player holds: rebuild it from the allowed items (see `examples.md`). Items can still enter through `/give`, other plugins or creative mode |
| Other player state | Game mode, location, health, experience and effects follow the same rule: put them in the PDC, and restore them on quit **and** on join. A teleport during `PlayerQuitEvent` is ignored, so restore the location one tick after the join |
| Where the kit itself is stored | A file or database is fine: it is a copy, nobody loses items if it is old |
| Two features at once | One `InventoryLoan` for the whole plugin. Two that nest would hand out each other's items |
| Uninstalling the plugin | Real items stay in the PDC of players who were offline after a crash; keep the plugin until they have joined once |

## Fallback

| Error | Cause | Fix |
|------|------|------|
| After a crash the player has the borrowed items and the real ones are gone | The real items were in a map, or in a file that was deleted before the player file was saved | Keep them in the PDC (this template) |
| Real items are doubled after a death | They dropped and were given back as well | Take the entry out of the PDC in the death event, before anything else |
| Dying during the loan drops nothing | The real inventory was empty at that moment | Add the real items to `getDrops()` (this template) |
| Borrowed items appear in the inventory a moment after the end | They were on the cursor or in the crafting grid | `clearLooseItems` before `setContents` |
| `begin` returns `false` for one player only | An entry from an earlier loan is left | Call `end` first; never overwrite the entry |
