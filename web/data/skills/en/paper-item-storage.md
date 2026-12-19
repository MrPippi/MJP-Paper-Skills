# Paper Item Storage

## Purpose

Store items outside the world: player vaults, backpacks, mail, auctions. Turning items into bytes is one call; the template is about not losing or duplicating them around that call.

| Problem | Approach |
|------|------|
| Damaged data opens as an empty vault, and closing it overwrites the real items | Decoding throws a checked exception; the vault stays closed, the data untouched |
| Two people open one vault and both take the items | One `Inventory` per vault id, shared by everyone |
| Reopening at once shows old contents | Reads and writes use one thread; unsaved items come from memory |
| The database fails for a moment | Items stay in memory until the next retry |
| Open vaults are lost on shutdown | `close()` saves directly; a plugin being disabled gets no `InventoryCloseEvent` |
| A crash duplicates or deletes items | The player file is saved right after the vault |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: same signatures and format, compile- and runtime-verified on both. Items written by 1.21.11 are read by 26.3; the other way round throws
- **Folia**: needs changes, players in different regions cannot share an inventory
- **Spigot**: has no such byte format

---

## Generated Code

| File | Role |
|------|------|
| `ItemCodec.java` | Item arrays to bytes and back |
| `VaultStore.java`, `SqliteVaultStore.java` | One BLOB per vault |
| `VaultSaver.java` | Single storage thread, unsaved items, retry |
| `VaultMenu.java` | The one inventory of a vault |
| `VaultService.java` | Open, close, autosave |
| `VaultPlugin.java` | Wiring and `/vault` |

### Encode and decode

```java
byte[] data = ItemStack.serializeItemsAsBytes(inventory.getContents());

try {
    return ItemStack.deserializeItemsFromBytes(stored.data());
} catch (RuntimeException e) {
    throw new ItemDataException("Stored items cannot be read", e);   // never continue with an empty inventory
}
```

---

## Rules

- Never replace unreadable data with an empty inventory
- A backpack item stores only an id, the contents go into the database. Contents inside the item grow until the player is disconnected at every login
- Keep the data version next to the bytes, so a downgrade is refused early
- Do not decode bytes that come from a client; the parser has no size limit
- For a few hand-edited items (kits) use YAML: `config.set("item", stack)`

---

## Thread Safety

- Encode on the main thread and hand only the bytes to the storage thread
- When several servers share the database, use the lock from `paper-mysql-pool` so a vault is not opened twice
