---
name: paper-item-storage
description: "Paper 物品序列化與儲存：serializeItemsAsBytes 存進資料庫、保留格子與全部元件、跨版本自動升級；個人倉庫（/vault）與背包物品，非同步讀寫、單一共用介面防複製、存檔失敗留在記憶體重試、資料損壞時拒絕開啟而不是清空、停用時存檔 / Item serialization and storage for Paper: serializeItemsAsBytes into a database, keeping slots and every component, upgraded across versions; player vaults and backpack items with async reads and writes, one shared inventory against duplication, failed writes kept and retried, damaged data refused instead of wiped, saving on disable"
---

# Paper Item Storage

## Skill Name

`paper-item-storage`

## Purpose

Store `ItemStack`s outside the world: player vaults, backpacks, mail, auction houses. Turning items into bytes is one call; the template is about not losing or duplicating them around that call.

| Problem | Approach in this template |
|------|------|
| Names, enchantments, PDC or shulker contents get lost | `ItemStack.serializeItemsAsBytes`: the complete item in Minecraft's own format, with the data version |
| Items move to other slots | The array keeps empty slots |
| Damaged data opens as an empty vault, and closing it overwrites the real items | `ItemCodec.decode` throws a checked exception; the vault stays closed and the row is untouched |
| Two players (or two windows) open the same vault and both take the items | One live `Inventory` per vault id, shared by all viewers |
| Reopening shows the old contents because the write is still queued | All reads and writes run on one thread, and unsaved items are read from memory |
| The database fails for a moment | The items stay in memory and are written on the next retry |
| Items in open vaults are lost on shutdown | `close()` saves them directly; a plugin that is being disabled gets no `InventoryCloseEvent` |
| A crash duplicates or deletes moved items | The player file is saved right after the vault |

Observed at runtime (Paper 26.3 and 1.21.11, two simulated players, SQLite):

| Behavior | Result |
|------|------|
| Round trip of a named, enchanted sword with PDC and a filled shulker box | equal to the original (`ItemStack#equals`), slots kept |
| Bytes written by 1.21.11, read by 26.3 | the same items |
| Half of the bytes missing | exception, vault not opened, row unchanged |
| Data version newer than the server | `IllegalArgumentException: Newer version! Server downgrades are not supported!` on both versions; the template refuses before that |
| `null` in the array | comes back as an empty stack, never as `null` |
| Close and reopen in the same tick | the new contents |
| Write fails, vault opened again, database works again | items visible all the time, written on the next retry |
| Service closed while a vault is open, then a restart | everything there |

## Paper Version Requirements

- Paper 1.21.11 / 26.3: `serializeItemsAsBytes`, `deserializeItemsFromBytes`, `serializeAsBytes`, `deserializeBytes` have the same signatures and the same format on both; compile-verified on both
- **Folia**: needs changes. A vault with viewers in different regions cannot share one `Inventory`; allow one viewer at a time and use the entity scheduler (see `paper-folia-scheduler`)
- **Spigot**: Paper only. Spigot has no byte format for items; `BukkitObjectOutputStream` is the usual replacement there

## Triggers

- 「物品序列化」「ItemStack 存資料庫」「serializeAsBytes」「serializeItemsAsBytes」「item serialization」「Base64 物品」
- 「個人倉庫」「player vault」「背包插件」「backpack」「遠端儲物箱」「物品複製漏洞」「BukkitObjectOutputStream」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `base_package` | `com.example.vault` | Root package |
| `size` | `27` | Slots per vault, a multiple of 9 up to 54 |
| `allowed` | no backpacks | Items that may not be stored |
| `store` | SQLite | Where the bytes go; `VaultStore` is the only class that knows |

## Outputs

- `StoredItems.java`, `ItemDataException.java`, `ItemCodec.java` — items to bytes and back
- `VaultStore.java`, `SqliteVaultStore.java` — one BLOB per vault
- `VaultSaver.java` — single storage thread, unsaved items, retry
- `VaultMenu.java`, `VaultService.java` — the shared inventory, opening, closing, autosave
- `VaultPlugin.java` — wiring and `/vault`

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). `paper-api` (`compileOnly`) and `org.xerial:sqlite-jdbc` in `libraries:` of `plugin.yml`.

## Code Template

Read [`template.md`](template.md) before writing code. It contains the full source, one section per file:

| File | Package | Role |
|------|------|------|
| `StoredItems.java` | `com.example.vault.store` | Bytes plus data version |
| `ItemDataException.java` | `com.example.vault.store` | Checked: stored items could not be read |
| `ItemCodec.java` | `com.example.vault.store` | `encode` / `decode` |
| `VaultStore.java` | `com.example.vault.store` | Blocking persistence interface |
| `SqliteVaultStore.java` | `com.example.vault.store` | SQLite implementation |
| `VaultSaver.java` | `com.example.vault.store` | Storage thread, unsaved items, retry, shutdown |
| `VaultMenu.java` | `com.example.vault` | The one live inventory of a vault |
| `VaultService.java` | `com.example.vault` | Open, close, autosave, forbidden items |
| `VaultPlugin.java` | `com.example.vault` | Wiring, `/vault` command |

### Which format

| Format | Use it for | Notes |
|------|------|------|
| `serializeItemsAsBytes(items)` | Inventories in a database | Keeps slots; compressed; upgraded when read by a newer server |
| `item.serializeAsBytes()` | One item per row (auction, mail) | Throws for empty stacks. Base64-encode it for a text column |
| `YamlConfiguration.set(path, item)` | Files people edit (kits, shop icons) | Readable, larger, upgraded as well |
| `BukkitObjectOutputStream` | Only to read old data | Java serialization: slow, large, and unsafe with data from others |
| Single fields (material, name, lore) | Nothing | Loses every component you did not think of |

### Rules

- **Never replace unreadable data with an empty inventory.** Stop, log, keep the bytes
- **Never keep two inventories for one vault.** That includes an admin looking at a player's vault
- Keep the data version next to the bytes: a database that a newer server has written cannot be read after a downgrade, and the check tells you before anything is parsed
- Do not read item bytes that come from a client or another untrusted source: the parser has no size limit
- For `/vault <player>`, resolve the name asynchronously, then call `open(viewer, uuid)`

## Recommended Directory Structure

```
src/main/java/com/example/vault/
├── VaultPlugin.java
├── VaultService.java         <- main thread
├── VaultMenu.java
└── store/
    ├── ItemCodec.java
    ├── ItemDataException.java
    ├── StoredItems.java
    ├── VaultSaver.java       <- storage thread
    ├── VaultStore.java
    └── SqliteVaultStore.java
```

## Thread Safety

- `VaultService` and `ItemCodec` run on the main thread: an open inventory changes between ticks, so encode it there and hand only the bytes to the storage thread
- `VaultStore` is used by the storage thread; only `close()` runs elsewhere, after that thread has ended
- See [`references/paper-threading.md`](references/paper-threading.md)

### Several servers, one database

With a shared MySQL database the single inventory per vault holds only within one server. Two servers can still open the same vault. Lock the vault id in the database while it is open; the session lock in `paper-mysql-pool` (example 1) does this.

## Fallback

| Error | Cause | Fix |
|------|------|------|
| `IllegalArgumentException: Newer version! Server downgrades are not supported!` | Items saved by a newer Minecraft version | Run that version again, or restore a backup. Do not delete the row |
| `IllegalArgumentException` from `serializeAsBytes()` | The stack is empty | Skip empty slots, or use `serializeItemsAsBytes` for whole inventories |
| `ItemDataException: Stored items cannot be read` after removing a data pack | The item uses an enchantment or other registry entry that no longer exists | Put the data pack back; the bytes are still intact |
| Vault empty after a plugin update | Loading failed and the empty inventory was saved | `decode` with a checked exception (this template) |
| Items duplicated when two players use a vault | Each got their own inventory | One `VaultMenu` per id |
| Items gone after `/stop` with an open vault | Relied on `InventoryCloseEvent` during disable | Save in `onDisable` (`VaultService.close`) |
| Player kicked every time they join | An item with very large contents (nested backpacks) | Store an id in the item, not the contents (example 1) |
| `NullPointerException` after loading | Code expects `null` for empty slots | Check `item == null \|\| item.isEmpty()` |
