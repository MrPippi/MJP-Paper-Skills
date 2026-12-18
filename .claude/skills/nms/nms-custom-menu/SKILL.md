---
name: nms-custom-menu
description: "繼承 AbstractContainerMenu 建立自定義容器 GUI，支援 slot 事件攔截與資料同步（Paper NMS + Mojang-mapped）/ Build custom container GUIs by extending AbstractContainerMenu with slot event handling"
---

# NMS Custom Menu

## Skill Name

`nms-custom-menu`

## Purpose

Implement custom container GUIs by extending NMS `AbstractContainerMenu`. Supports slot interaction interception and integration with Bukkit `InventoryView`.

### Alternatives

- Forms, confirmation windows, settings pages -> Paper Dialog API, see [`paper-dialog-ui`](../../paper/paper-dialog-ui/SKILL.md)
- Regular chest GUIs (shops, lists, pagination) -> Bukkit `InventoryHolder`, see [`paper-chest-gui`](../../paper/paper-chest-gui/SKILL.md)
- Vanilla workbench, anvil, or merchant screens without NMS -> Paper API `MenuType`, see [`paper-menu-type-gui`](../../paper/paper-menu-type-gui/SKILL.md)
- Use this skill only when you need custom slot behavior or server-side container logic that those cannot give you

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (Minecraft is no longer obfuscated since 26.1)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- "custom menu", "AbstractContainerMenu", "自定義容器", "NMS GUI", "container menu"
- "slot intercept", "inventory nms", "custom MenuType"
- For a regular chest GUI use `paper-chest-gui`; for forms use `paper-dialog-ui`

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.gui` | Package of the generated classes |
| `menu_class_name` | `ShopMenu` | Menu class name |
| `menu_type` | `GENERIC_9x3` | MenuType; the template fixes it to `GENERIC_9x3`, so change the `MenuType` argument and the slot loops for another one |
| `rows` | `3` | Row count; the template fixes `ROWS = 3`, so change that constant (and the `MenuType`) for another size |

## Outputs

- `CustomMenu.java` — AbstractContainerMenu implementation
- `CustomMenuProvider.java` — MenuProvider (used by ServerPlayer.openMenu)
- `CustomMenuListener.java` — Bukkit event bridge (InventoryClickEvent, etc.)

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Key dependency:

```groovy
dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}
```

## Code Template

### `CustomMenu.java`

```java
package com.example.gui;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.SimpleContainer;
import org.bukkit.craftbukkit.inventory.CraftInventory;
import org.bukkit.craftbukkit.inventory.CraftInventoryView;
import org.bukkit.inventory.InventoryView;

@SuppressWarnings("UnstableApiUsage")
public class CustomMenu extends AbstractContainerMenu {

    private static final int ROWS = 3;
    private static final int SIZE = ROWS * 9;

    private final CustomMenuHolder holder;
    private final SimpleContainer menuInventory;
    private final Inventory playerInventory;
    private CraftInventoryView<CustomMenu, org.bukkit.inventory.Inventory> bukkitView;

    public CustomMenu(int syncId, Inventory playerInventory) {
        this(syncId, playerInventory, new CustomMenuHolder());
    }

    public CustomMenu(int syncId, Inventory playerInventory, CustomMenuHolder holder) {
        super(MenuType.GENERIC_9x3, syncId);
        this.playerInventory = playerInventory;
        this.holder = holder;
        // Use the holder as the Container owner so Bukkit's getTopInventory().getHolder() is the CustomMenuHolder
        this.menuInventory = new SimpleContainer(SIZE, holder);
        holder.setInventory(new CraftInventory(menuInventory));

        // Register GUI slots (top container area)
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < 9; col++) {
                int index = col + row * 9;
                addSlot(new Slot(menuInventory, index, 8 + col * 18, 18 + row * 18));
            }
        }

        // Register the player inventory (3 rows) and the hotbar below it with the vanilla helper (for 3 rows the top is y = 85)
        addStandardInventorySlots(playerInventory, 8, 85);
    }

    /** Controls whether the menu stays valid for the player (returning false closes it). */
    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    /** Intercepts shift-click logic. */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY; // Disallow shift-click
    }

    /** Gets the Bukkit InventoryView (used by Bukkit events). */
    @Override
    public InventoryView getBukkitView() {
        if (bukkitView == null) {
            bukkitView = new CraftInventoryView<>(
                playerInventory.player.getBukkitEntity(), holder.getInventory(), this);
        }
        return bukkitView;
    }
}
```

### `CustomMenuProvider.java`

```java
package com.example.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

@SuppressWarnings("UnstableApiUsage")
public class CustomMenuProvider implements MenuProvider {

    private final String title;

    public CustomMenuProvider(String title) {
        this.title = title;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal(title);
    }

    @Override
    public AbstractContainerMenu createMenu(int syncId, Inventory inventory, Player player) {
        return new CustomMenu(syncId, inventory);
    }
}
```

### `CustomMenuHolder.java`

```java
package com.example.gui;

import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Bukkit InventoryHolder for the custom GUI; the listener identifies it with instanceof and dispatches clicks. Override the callbacks to implement behavior. */
public class CustomMenuHolder implements InventoryHolder {

    private Inventory inventory;

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /** Called when a top GUI slot (0-26) is clicked. */
    public void handleSlotClick(int slot, HumanEntity who) {
    }

    /** Called when the GUI is closed. */
    public void onClose(HumanEntity who) {
    }
}
```

### `CustomMenuListener.java` (Bukkit event bridge)

```java
package com.example.gui;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.InventoryView;

public class CustomMenuListener implements Listener {

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryView view = event.getView();
        if (!(view.getTopInventory().getHolder() instanceof CustomMenuHolder holder)) return;

        event.setCancelled(true); // Cancel all clicks by default
        int slot = event.getRawSlot();
        if (slot >= 0 && slot < 27) {
            holder.handleSlotClick(slot, event.getWhoClicked());
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof CustomMenuHolder)) return;

        // A drag across the GUI slots would put items into the container, where they are lost on close
        if (event.getRawSlots().stream().anyMatch(slot -> slot < 27)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        InventoryView view = event.getView();
        if (view.getTopInventory().getHolder() instanceof CustomMenuHolder holder) {
            holder.onClose(event.getPlayer());
        }
    }
}
```

### Opening the GUI

```java
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

@SuppressWarnings("UnstableApiUsage")
public static void openMenu(Player player, String title) {
    ServerPlayer nms = ((CraftPlayer) player).getHandle();
    nms.openMenu(new CustomMenuProvider(title));
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── gui/
    ├── CustomMenu.java
    ├── CustomMenuProvider.java
    ├── CustomMenuHolder.java
    └── CustomMenuListener.java
```

## Thread Safety

- ⚠️ `nms.openMenu()` and all GUI operations **must be called on the main thread**
- ✅ Bukkit event callbacks (InventoryClickEvent) already fire on the main thread, so NMS can be used safely
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| GUI closes immediately after opening | `stillValid()` returns false | Verify the player distance or conditions are correct |
| Slot index out of range | Container size mismatch | Make sure the number of registered slots matches the MenuType |
| Items dragged over the GUI are lost | Only `InventoryClickEvent` was cancelled | Cancel `InventoryDragEvent` for raw slots below 27 (`CustomMenuListener`) |
| Shift-click passes through the GUI | `quickMoveStack` is not implemented correctly | Return `ItemStack.EMPTY` to block the action |
