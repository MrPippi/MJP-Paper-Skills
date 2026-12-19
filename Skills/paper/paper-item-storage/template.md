# Paper Item Storage — Code Template

Full, compile-verified source for [`SKILL.md`](SKILL.md). The base package is `com.example.vault`; rename it to your `base_package`. Rules, thread safety and the fallback table are in `SKILL.md`.

## `StoredItems.java`

```java
package com.example.vault.store;

import java.util.Objects;

/**
 * Serialized item stacks as they are stored. {@code dataVersion} is the Minecraft data version of the server that wrote them;
 * it is kept next to the bytes so that it can be checked without parsing them.
 */
public record StoredItems(byte[] data, int dataVersion) {

    public StoredItems {
        Objects.requireNonNull(data, "data");
    }
}
```

## `ItemDataException.java`

```java
package com.example.vault.store;

/** Stored items could not be read. Checked on purpose: the caller must not continue with an empty inventory and save over the data. */
public final class ItemDataException extends Exception {

    public ItemDataException(String message) {
        super(message);
    }

    public ItemDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

## `ItemCodec.java`

```java
package com.example.vault.store;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

/**
 * Item stacks to bytes and back with Paper's own format: compressed NBT with the data version, so items written by an older
 * server are upgraded while reading. Slots are kept; empty slots cost 4 bytes.
 */
public final class ItemCodec {

    private ItemCodec() {
    }

    /** Null and empty stacks are allowed. Main thread: the array usually belongs to a live inventory. */
    public static StoredItems encode(ItemStack[] contents) {
        return new StoredItems(ItemStack.serializeItemsAsBytes(contents), currentDataVersion());
    }

    /** One entry per stored slot; empty slots are {@link ItemStack#empty()}, never null. */
    public static ItemStack[] decode(StoredItems stored) throws ItemDataException {
        if (stored.dataVersion() > currentDataVersion()) {
            throw new ItemDataException("Items were saved by a newer Minecraft version (data version " + stored.dataVersion()
                    + ", this server has " + currentDataVersion() + ")");
        }
        try {
            return ItemStack.deserializeItemsFromBytes(stored.data());
        } catch (RuntimeException e) {
            // damaged bytes, or an item that no longer exists (a removed data pack enchantment, for example)
            throw new ItemDataException("Stored items cannot be read", e);
        }
    }

    @SuppressWarnings("deprecation")              // UnsafeValues is not stable API, but there is no other way to ask for this number
    private static int currentDataVersion() {
        return Bukkit.getUnsafe().getDataVersion();
    }
}
```

## `VaultStore.java`

```java
package com.example.vault.store;

import java.util.Optional;
import java.util.UUID;

/** Blocking persistence, called from one thread only (see {@link VaultSaver}). Throws unchecked exceptions on failure. */
public interface VaultStore extends AutoCloseable {

    Optional<StoredItems> load(UUID id);

    /** Inserts or replaces. */
    void save(UUID id, StoredItems items);

    @Override
    void close();
}
```

## `SqliteVaultStore.java`

```java
package com.example.vault.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;
import java.util.UUID;

/** One BLOB per vault. For more tables and schema changes use the migrations of {@code paper-sqlite-repository}. */
public final class SqliteVaultStore implements VaultStore {

    private final Connection connection;

    public SqliteVaultStore(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA busy_timeout=3000");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS vaults (
                            id           TEXT PRIMARY KEY,
                            contents     BLOB NOT NULL,
                            data_version INTEGER NOT NULL,
                            updated_at   INTEGER NOT NULL
                        )
                        """);
            }
        } catch (IOException | ClassNotFoundException | SQLException e) {
            throw new IllegalStateException("Failed to open " + file, e);
        }
    }

    @Override
    public Optional<StoredItems> load(UUID id) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT contents, data_version FROM vaults WHERE id = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(new StoredItems(rows.getBytes(1), rows.getInt(2))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load vault " + id, e);
        }
    }

    @Override
    public void save(UUID id, StoredItems items) {
        String sql = """
                INSERT INTO vaults (id, contents, data_version, updated_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET
                    contents = excluded.contents, data_version = excluded.data_version, updated_at = excluded.updated_at
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id.toString());
            statement.setBytes(2, items.data());
            statement.setInt(3, items.dataVersion());
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save vault " + id, e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to close the vault database", e);
        }
    }
}
```

## `VaultSaver.java`

```java
package com.example.vault.store;

import org.slf4j.Logger;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Runs every read and write on one thread, so a load that follows a save always sees it. Items that could not be written stay in
 * memory, are used by later loads and are tried again.
 */
public final class VaultSaver {

    private final VaultStore store;
    private final Logger logger;
    private final Map<UUID, StoredItems> unsaved = new ConcurrentHashMap<>();
    private final ExecutorService thread = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "Vault-storage");
        t.setDaemon(true);
        return t;
    });

    public VaultSaver(VaultStore store, Logger logger) {
        this.store = store;
        this.logger = logger;
    }

    public CompletableFuture<Optional<StoredItems>> load(UUID id) {
        return CompletableFuture.supplyAsync(() -> {
            StoredItems newer = unsaved.get(id);
            return newer != null ? Optional.of(newer) : store.load(id);
        }, thread);
    }

    public void save(UUID id, StoredItems items) {
        unsaved.put(id, items);
        thread.execute(() -> write(id));
    }

    /** Call from a repeating task: tries failed writes again. */
    public void retryFailed() {
        if (!unsaved.isEmpty()) {
            thread.execute(this::writeAll);
        }
    }

    /** Waits for the queue, writes what is left on the calling thread, then closes the store. */
    public void close(long timeoutSeconds) {
        thread.shutdown();
        try {
            if (!thread.awaitTermination(timeoutSeconds, TimeUnit.SECONDS)) {
                logger.error("Vault storage is still busy after {} s; {} vault(s) may not be saved", timeoutSeconds, unsaved.size());
                return;                               // the thread still uses the connection: do not close it underneath
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        writeAll();
        if (!unsaved.isEmpty()) {
            logger.error("Vaults not saved: {}", unsaved.keySet());
        }
        store.close();
    }

    private void writeAll() {
        unsaved.keySet().forEach(this::write);
    }

    private void write(UUID id) {
        StoredItems items = unsaved.get(id);
        if (items == null) {
            return;                                   // a newer save was written already
        }
        try {
            store.save(id, items);
            unsaved.remove(id, items);                // not if a newer one arrived meanwhile
        } catch (RuntimeException e) {
            logger.error("Failed to save vault {}; keeping it in memory and trying again", id, e);
        }
    }
}
```

## `VaultMenu.java`

```java
package com.example.vault;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** The one live inventory of a vault. Everyone who looks at the vault gets this instance. */
public final class VaultMenu implements InventoryHolder {

    private static final int ROW = 9;
    private static final int MAX_SIZE = 54;

    private final UUID id;
    private final Inventory inventory;

    /** At least {@code size} slots, more if more were stored: a smaller configured size must not delete items. */
    VaultMenu(UUID id, int size, Component title, ItemStack[] contents) {
        int slots = Math.max(size, (contents.length + ROW - 1) / ROW * ROW);
        if (slots > MAX_SIZE) {
            throw new IllegalArgumentException("Vault " + id + " has " + contents.length + " slots, more than a chest can show");
        }
        this.id = id;
        this.inventory = Bukkit.createInventory(this, slots, title);
        for (int slot = 0; slot < contents.length; slot++) {
            inventory.setItem(slot, contents[slot]);
        }
    }

    public UUID id() {
        return id;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
```

## `VaultService.java`

```java
package com.example.vault;

import com.example.vault.store.ItemCodec;
import com.example.vault.store.ItemDataException;
import com.example.vault.store.StoredItems;
import com.example.vault.store.VaultSaver;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Level;

/** Opens vaults and saves them. Main thread only; reading and writing happen in {@link VaultSaver}. */
public final class VaultService implements Listener {

    private final Plugin plugin;
    private final VaultSaver saver;
    private final int size;
    private final Component title;
    private final Predicate<ItemStack> allowed;
    private final Map<UUID, VaultMenu> open = new HashMap<>();
    /** Vaults being loaded, with the players waiting for them. */
    private final Map<UUID, Set<UUID>> loading = new HashMap<>();

    /**
     * @param size    slots, a multiple of 9 up to 54
     * @param allowed items for which this is false are handed back when the vault is closed
     */
    public VaultService(Plugin plugin, VaultSaver saver, int size, Component title, Predicate<ItemStack> allowed) {
        this.plugin = plugin;
        this.saver = saver;
        this.size = size;
        this.title = title;
        this.allowed = allowed;
    }

    /** Opens vault {@code id} for {@code viewer}: the player's own UUID, another player's, or any other fixed id. */
    public void open(Player viewer, UUID id) {
        VaultMenu menu = open.get(id);
        if (menu != null) {
            show(viewer, menu);                                     // shared instance: two copies would duplicate items
            return;
        }
        Set<UUID> waiting = loading.get(id);
        if (waiting != null) {
            waiting.add(viewer.getUniqueId());                      // load once, however often the command is typed
            return;
        }
        loading.put(id, new LinkedHashSet<>(List.of(viewer.getUniqueId())));
        saver.load(id).whenComplete((stored, error) -> {
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> loaded(id, stored, error));
            }
        });
    }

    private void loaded(UUID id, Optional<StoredItems> stored, Throwable error) {
        List<Player> viewers = loading.remove(id).stream().map(Bukkit::getPlayer).filter(p -> p != null && p.isOnline()).toList();
        if (viewers.isEmpty()) {
            return;
        }
        try {
            if (error != null) {
                throw new ItemDataException("Failed to load", error);
            }
            ItemStack[] contents = stored.isPresent() ? ItemCodec.decode(stored.get()) : new ItemStack[0];
            VaultMenu menu = new VaultMenu(id, size, title, contents);
            open.put(id, menu);
            viewers.forEach(viewer -> show(viewer, menu));
        } catch (ItemDataException | IllegalArgumentException e) {
            // Never open an empty vault instead: closing it would overwrite the stored items
            plugin.getLogger().log(Level.SEVERE, "Vault " + id + " stays closed, its data is untouched", e);
            viewers.forEach(v -> v.sendMessage(Component.text("This vault cannot be opened. Please tell an admin.", NamedTextColor.RED)));
        }
    }

    private void show(Player viewer, VaultMenu menu) {
        if (viewer.getOpenInventory().getTopInventory().getHolder() == menu) {
            return;                                                 // opening it again would close it first
        }
        viewer.openInventory(menu.getInventory());
        if (menu.getInventory().getViewers().isEmpty()) {
            open.remove(menu.id());                                 // InventoryOpenEvent was cancelled
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof VaultMenu menu) || open.get(menu.id()) != menu) {
            return;
        }
        Player viewer = (Player) event.getPlayer();
        handBackForbidden(menu.getInventory(), viewer);
        save(menu);
        // the closing player is still in the list during this event
        if (menu.getInventory().getViewers().stream().allMatch(v -> v.equals(viewer))) {
            open.remove(menu.id());
        }
        // next tick: the item on the cursor is returned to the player only after this event
        Bukkit.getScheduler().runTask(plugin, () -> savePlayer(viewer));
    }

    /** Autosave for vaults that stay open; call from a repeating task. */
    public void saveOpen() {
        for (VaultMenu menu : open.values()) {
            save(menu);
            List.copyOf(menu.getInventory().getViewers()).forEach(VaultService::savePlayer);
        }
        saver.retryFailed();
    }

    /** Call from onDisable. The plugin gets no InventoryCloseEvent any more at that point, so everything is saved here. */
    public void close(long timeoutSeconds) {
        for (VaultMenu menu : List.copyOf(open.values())) {
            List<HumanEntity> viewers = List.copyOf(menu.getInventory().getViewers());
            viewers.stream().findFirst().ifPresent(viewer -> handBackForbidden(menu.getInventory(), (Player) viewer));
            save(menu);
            open.remove(menu.id());
            viewers.forEach(HumanEntity::closeInventory);
        }
        saver.close(timeoutSeconds);
    }

    private void save(VaultMenu menu) {
        saver.save(menu.id(), ItemCodec.encode(menu.getInventory().getContents()));
    }

    /**
     * Writes the player file right after the vault. Otherwise a crash restores an older inventory next to a newer vault:
     * an item put into the vault would exist twice, an item taken out would be gone.
     */
    private static void savePlayer(HumanEntity viewer) {
        if (viewer instanceof Player player && player.isOnline()) {
            player.saveData();
        }
    }

    private void handBackForbidden(Inventory vault, Player viewer) {
        for (int slot = 0; slot < vault.getSize(); slot++) {
            ItemStack item = vault.getItem(slot);
            if (item != null && !item.isEmpty() && !allowed.test(item)) {
                vault.setItem(slot, null);
                viewer.getInventory().addItem(item).values()
                        .forEach(rest -> viewer.getWorld().dropItem(viewer.getLocation(), rest));
            }
        }
    }
}
```

## `VaultPlugin.java`

```java
package com.example.vault;

import com.example.vault.store.SqliteVaultStore;
import com.example.vault.store.VaultSaver;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class VaultPlugin extends JavaPlugin {

    private static final int SIZE = 27;
    private static final long AUTOSAVE_TICKS = 20L * 60;
    private static final long CLOSE_TIMEOUT_SECONDS = 10;

    private VaultService vaults;

    @Override
    public void onEnable() {
        VaultSaver saver = new VaultSaver(new SqliteVaultStore(getDataPath().resolve("vaults.db")), getSLF4JLogger());
        vaults = new VaultService(this, saver, SIZE, Component.text("Vault"), item -> true);
        getServer().getPluginManager().registerEvents(vaults, this);
        getServer().getScheduler().runTaskTimer(this, vaults::saveOpen, AUTOSAVE_TICKS, AUTOSAVE_TICKS);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                Commands.literal("vault")
                        .requires(source -> source.getSender() instanceof Player player && player.hasPermission("example.vault"))
                        .executes(context -> {
                            Player player = (Player) context.getSource().getSender();
                            vaults.open(player, player.getUniqueId());
                            return 1;
                        })
                        .build()));
    }

    @Override
    public void onDisable() {
        if (vaults != null) {
            vaults.close(CLOSE_TIMEOUT_SECONDS);
        }
    }
}
```
