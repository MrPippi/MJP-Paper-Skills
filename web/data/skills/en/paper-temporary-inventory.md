# Paper Temporary Inventory

## Purpose

Any feature that takes a player's items away for a while and hands out others: kit editors, duel and minigame loadouts, spectating, staff mode. Swapping the inventory is easy; the template is about not losing or duplicating items when something happens in between.

**The rule: keep the real items in the player's own `PersistentDataContainer`, not in a file, database or map.** The server writes the inventory and the PDC into the same player file at once, so they always match.

| Where the real items wait | Killed after an autosave during the loan | Killed just after the loan |
|------|------|------|
| A `Map` in memory | items gone | items gone |
| A separate file, deleted at the end | restored | **items gone**: the copy is deleted, the player file still holds the borrowed items |
| The player's PDC (this template) | restored | restored |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: identical code, compile- and runtime-verified on both
- **Folia**: must run on the player's region thread; not tested on Folia
- **Spigot**: has no `serializeItemsAsBytes`

---

## Generated Code

| File | Role |
|------|------|
| `InventoryLoan.java` | Puts items aside and gives them back; quit, join, death, disable |
| `LoanGuard.java` | Blocks pickup, drop, containers, placing and using during editing |
| `LoanPlugin.java` | Wiring |

### Starting a loan

```java
player.closeInventory();                             // cursor and crafting grid go back first
byte[] real = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
player.getPersistentDataContainer().set(key, PersistentDataType.BYTE_ARRAY, real);
player.getInventory().setContents(borrowed);
```

---

## Rules

- Never start a second loan while one is active: the borrowed items would overwrite the real ones
- The cursor and the 2x2 crafting grid are not in `getContents()`; empty them before giving the items back
- On death the real items drop exactly once, and the borrowed ones are removed from the drops
- When saving a kit, rebuild the arrangement from the allowed items instead of trusting what the player holds
- Treat game mode, location and health the same way; a teleport during the quit event is ignored, so do it one tick after the join

---

## Thread Safety

- Everything runs on the main thread
- Load the kit first, then start the loan; do not wait for a database in between
