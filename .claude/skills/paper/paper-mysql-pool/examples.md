# Paper MySQL Pool — Examples

## Example 1: Player data that follows the player between servers

**Input:**
```
players switch between two survival servers behind Velocity; their data must be saved by the first server before the second one loads it
```

**Output — a lock per player in the database, taken during login and released after saving:**

```java
package com.example.coins.session;

import com.example.coins.db.Database;
import com.example.coins.db.Migrations;
import com.example.coins.db.Uuids;

import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * At most one login session per player in the whole network. The token is new for every login, so a quick reconnect to the same
 * server also waits until the previous session has been saved. A crashed server stops renewing and its locks expire.
 */
public final class PlayerSessions {

    public static final Migrations SCHEMA = new Migrations("player_sessions_schema", List.of(
            """
            CREATE TABLE player_sessions (
                player     BINARY(16)  NOT NULL PRIMARY KEY,
                token      BINARY(16)  NOT NULL,
                expires_at DATETIME(3) NOT NULL
            ) ENGINE=InnoDB
            """));

    private final Database database;
    private final int lifetimeSeconds;

    /** @param lifetimeSeconds at least three times the interval of {@link #renew} */
    public PlayerSessions(Database database, int lifetimeSeconds) {
        this.database = database;
        this.lifetimeSeconds = lifetimeSeconds;
    }

    /** True if this login now owns the player. Times are the database's clock: the clocks of two servers differ. */
    public CompletableFuture<Boolean> acquire(UUID player, UUID token) {
        return database.run(connection -> {
            try (PreparedStatement takeOver = connection.prepareStatement("""
                    UPDATE player_sessions SET token = ?, expires_at = NOW(3) + INTERVAL ? SECOND
                    WHERE player = ? AND expires_at < NOW(3)
                    """)) {
                takeOver.setBytes(1, Uuids.toBytes(token));
                takeOver.setInt(2, lifetimeSeconds);
                takeOver.setBytes(3, Uuids.toBytes(player));
                if (takeOver.executeUpdate() == 1) {
                    return true;
                }
            }
            // IGNORE: somebody else has the row, 0 rows inserted
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT IGNORE INTO player_sessions (player, token, expires_at)
                    VALUES (?, ?, NOW(3) + INTERVAL ? SECOND)
                    """)) {
                insert.setBytes(1, Uuids.toBytes(player));
                insert.setBytes(2, Uuids.toBytes(token));
                insert.setInt(3, lifetimeSeconds);
                return insert.executeUpdate() == 1;
            }
        });
    }

    /** Call every {@code lifetimeSeconds / 3} with the sessions of all online players. */
    public CompletableFuture<Void> renew(Map<UUID, UUID> tokensByPlayer) {
        Map<UUID, UUID> snapshot = Map.copyOf(tokensByPlayer);
        return database.run(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE player_sessions SET expires_at = NOW(3) + INTERVAL ? SECOND WHERE player = ? AND token = ?")) {
                for (Map.Entry<UUID, UUID> session : snapshot.entrySet()) {
                    statement.setInt(1, lifetimeSeconds);
                    statement.setBytes(2, Uuids.toBytes(session.getKey()));
                    statement.setBytes(3, Uuids.toBytes(session.getValue()));
                    statement.addBatch();
                }
                statement.executeBatch();
                return null;
            }
        });
    }

    /** Only after the data has been saved. Does nothing if the session has expired and belongs to another server now. */
    public CompletableFuture<Void> release(UUID player, UUID token) {
        return database.run(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM player_sessions WHERE player = ? AND token = ?")) {
                statement.setBytes(1, Uuids.toBytes(player));
                statement.setBytes(2, Uuids.toBytes(token));
                statement.executeUpdate();
                return null;
            }
        });
    }
}
```

```java
package com.example.coins.session;

import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.slf4j.Logger;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Takes the session before the player joins and gives it back after their data is saved. */
public final class SessionListener implements Listener {

    private static final int ATTEMPTS = 20;
    private static final long ATTEMPT_DELAY_MS = 250;

    private final PlayerSessions sessions;
    private final Function<UUID, CompletableFuture<Void>> load;
    private final Function<UUID, CompletableFuture<Void>> save;
    private final Logger logger;
    /** Logins that have not joined yet. They are not renewed: if the login fails there is no quit event, and the lock must expire. */
    private final Map<UUID, UUID> joining = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> online = new ConcurrentHashMap<>();

    /**
     * @param load loads the player's data into your cache
     * @param save takes a snapshot of the data when called (main thread), then writes it
     */
    public SessionListener(PlayerSessions sessions, Function<UUID, CompletableFuture<Void>> load,
                           Function<UUID, CompletableFuture<Void>> save, Logger logger) {
        this.sessions = sessions;
        this.load = load;
        this.save = save;
        this.logger = logger;
    }

    /** This event runs on its own thread for every login, so waiting is allowed here. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID player = event.getUniqueId();
        UUID token = UUID.randomUUID();
        try {
            if (!waitForSession(player, token)) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Your data is still being saved. Try again in a moment."));
                return;
            }
            load.apply(player).join();
            joining.put(player, token);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("The server is stopping."));
        } catch (RuntimeException e) {
            // never let a player in without their data: an empty profile would be saved over the real one
            logger.error("Failed to load the data of {}", player, e);
            sessions.release(player, token);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Your data could not be loaded."));
        }
    }

    private boolean waitForSession(UUID player, UUID token) throws InterruptedException {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            if (sessions.acquire(player, token).join()) {
                return true;
            }
            Thread.sleep(ATTEMPT_DELAY_MS);
        }
        return false;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        UUID token = joining.remove(player);
        if (token != null) {
            online.put(player, token);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        UUID token = online.remove(player);
        if (token == null) {
            return;
        }
        save.apply(player).thenCompose(done -> sessions.release(player, token)).whenComplete((done, error) -> {
            if (error != null) {
                // keep the lock: it expires, and until then no other server loads outdated data
                logger.error("Failed to save the data of {}", player, error);
            }
        });
    }

    /** Pass this to {@link PlayerSessions#renew} from a repeating async task. */
    public Map<UUID, UUID> active() {
        return Map.copyOf(online);
    }
}
```

Points:
- Order: take the lock, load, play, save, release. Without it the second server often loads before the first one has saved, and the player loses the last minutes
- `save` must copy the data before it returns; the write itself is asynchronous
- A login that fails after this event (rejected by another plugin, connection lost) leaves the lock behind until it expires. Use about 60 seconds: long enough for a join with a resource pack prompt, short enough after a crash
- Remove cached data of players who never joined, for example together with the renewal task
- In `onDisable`, save all online players and wait for the futures before `database.close()`
- The same class locks other shared things, such as the vaults of `paper-item-storage`: use the vault id as key

---

## Example 2: Statistics from several servers

**Input:**
```
count kills and play time per player on all servers; do not write to the database on every kill
```

**Output — collect differences in memory and add them in one batch:**

```java
package com.example.coins.stats;

import com.example.coins.db.Database;
import com.example.coins.db.Uuids;
import org.slf4j.Logger;

import java.sql.PreparedStatement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Table: {@code stats (player BINARY(16) PRIMARY KEY, kills BIGINT NOT NULL, seconds BIGINT NOT NULL)}. */
public final class StatsBuffer {

    private record Delta(long kills, long seconds) {
        Delta plus(Delta other) {
            return new Delta(kills + other.kills, seconds + other.seconds);
        }
    }

    private final Database database;
    private final Logger logger;
    private Map<UUID, Delta> pending = new HashMap<>();

    public StatsBuffer(Database database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    public synchronized void add(UUID player, long kills, long seconds) {
        pending.merge(player, new Delta(kills, seconds), Delta::plus);
    }

    /** Call every 30 seconds, and once in onDisable ({@code flush().join()}) before closing the database. */
    public CompletableFuture<Void> flush() {
        Map<UUID, Delta> batch = take();
        if (batch.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Void> written = database.transaction(connection -> {
            // VALUES(...) and not bound parameters here: this form can be sent as one multi-row INSERT
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO stats (player, kills, seconds) VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE kills = kills + VALUES(kills), seconds = seconds + VALUES(seconds)
                    """)) {
                for (Map.Entry<UUID, Delta> entry : batch.entrySet()) {
                    statement.setBytes(1, Uuids.toBytes(entry.getKey()));
                    statement.setLong(2, entry.getValue().kills());
                    statement.setLong(3, entry.getValue().seconds());
                    statement.addBatch();
                }
                statement.executeBatch();
                return null;
            }
        });
        return written.whenComplete((done, error) -> {
            if (error != null) {
                logger.error("Failed to write {} statistics row(s); trying again with the next flush", batch.size(), error);
                batch.forEach((player, delta) -> add(player, delta.kills(), delta.seconds()));
            }
        });
    }

    private synchronized Map<UUID, Delta> take() {
        Map<UUID, Delta> taken = pending;
        pending = new HashMap<>();
        return taken;
    }
}
```

Points:
- Each server writes **how much was added**, not the total. Totals from two servers would overwrite each other
- One transaction, so a failed batch is written completely or not at all and can be added back
- `rewriteBatchedStatements=true` (set in `Database`) turns the batch into one multi-row statement
