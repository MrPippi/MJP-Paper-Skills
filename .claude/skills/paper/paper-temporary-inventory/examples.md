# Paper Temporary Inventory — Examples

## Example 1: A kit editor that uses the player's own inventory

**Input:**
```
/kit edit lets players arrange their kit in their own inventory, /kit save stores it, /kit cancel throws the changes away
```

**Output — what the player holds is only read as an arrangement; the kit is rebuilt from the allowed items:**

```java
package com.example.loan.kit;

import com.example.loan.InventoryLoan;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Main thread only, except for the loaded kits, which another thread may fill in. */
public final class KitEditor {

    private final InventoryLoan loans;
    private final ItemStack[] defaultKit;                                  // in the order of PlayerInventory#getContents()
    private final Map<UUID, ItemStack[]> kits = new ConcurrentHashMap<>();   // load and save it like any other player data

    public KitEditor(InventoryLoan loans, ItemStack[] defaultKit) {
        this.loans = loans;
        this.defaultKit = copy(defaultKit);
    }

    public ItemStack[] kit(UUID player) {
        return copy(kits.getOrDefault(player, defaultKit));
    }

    public boolean edit(Player player) {
        return loans.begin(player, kit(player.getUniqueId()));
    }

    public void finish(Player player, boolean save) {
        if (!loans.isActive(player)) {
            return;                                                        // without this, the real items would become the kit
        }
        if (save) {
            kits.put(player.getUniqueId(), arrange(loans.borrowedItems(player), defaultKit));
        }
        loans.end(player);
    }

    /** The items of {@code allowed}, placed where the player put them. Anything else is ignored, missing items are added. */
    static ItemStack[] arrange(ItemStack[] held, ItemStack[] allowed) {
        ItemStack[] result = new ItemStack[Math.max(held.length, allowed.length)];
        for (int from = 0; from < allowed.length; from++) {
            if (allowed[from] == null || allowed[from].isEmpty()) {
                continue;
            }
            int left = allowed[from].getAmount();
            for (int slot = 0; slot < held.length && left > 0; slot++) {
                if (held[slot] != null && result[slot] == null && held[slot].isSimilar(allowed[from])) {
                    int amount = Math.min(left, held[slot].getAmount());
                    result[slot] = allowed[from].asQuantity(amount);
                    left -= amount;
                }
            }
            for (int slot = 0; slot < 36 && left > 0; slot++) {              // lost or split off: the first free slot
                if (result[slot] == null && (slot >= held.length || held[slot] == null || !isAllowed(held[slot], allowed))) {
                    result[slot] = allowed[from].asQuantity(left);
                    left = 0;
                }
            }
        }
        return result;
    }

    private static boolean isAllowed(ItemStack item, ItemStack[] allowed) {
        for (ItemStack other : allowed) {
            if (other != null && item.isSimilar(other)) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack[] copy(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }
}
```

## Example 2: A duel loadout

**Input:**
```
two players get the same loadout, fight, and have their own items back afterwards, also when one of them disconnects
```

**Output — `LoanGuard` is not registered, because the players use the items; dying in a duel drops nothing:**

```java
package com.example.loan.duel;

import com.example.loan.InventoryLoan;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;

public final class DuelLoadouts implements Listener {

    private final InventoryLoan loans;

    public DuelLoadouts(InventoryLoan loans) {
        this.loans = loans;
    }

    /** Both or nobody. */
    public boolean start(Player first, Player second, ItemStack[] loadout) {
        if (!loans.begin(first, loadout)) {
            return false;
        }
        if (!loans.begin(second, loadout)) {
            loans.end(first);
            return false;
        }
        return true;
    }

    public void stop(Player first, Player second) {
        loans.end(first);                                    // does nothing for a player who quit: that already ended it
        loans.end(second);
    }

    /**
     * A duel must not cost the real items. InventoryLoan handles the death at LOWEST as well; registered before it,
     * this turns on keepInventory first, so the real items simply stay.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        if (loans.isActive(event.getPlayer())) {
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }
    }

    /** Loadout items thrown on the ground would survive the duel. */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (loans.isActive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
}
```

- Listeners with the same priority run in the order they were registered: register `DuelLoadouts` before `InventoryLoan`
- Blocks and items the players leave in the arena belong to the arena reset, see `paper-disposable-world`
