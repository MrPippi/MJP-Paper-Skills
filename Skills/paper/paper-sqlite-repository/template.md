# Paper SQLite Repository — Code Template

Full, compile-verified source for [`SKILL.md`](SKILL.md). Package names are examples; rename them to your `base_package`. Rules, thread safety and the fallback table are in `SKILL.md`.

## `DataAccessException.java`

```java
package com.example.homes.persistence;

/** Data access failure. Unchecked, so both the catch in onEnable and error handling in async tasks can catch it. */
public final class DataAccessException extends RuntimeException {

    public DataAccessException(String message) {
        super(message);
    }

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

## `SqliteDatabase.java`

```java
package com.example.homes.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import org.slf4j.Logger;

/**
 * Connection lifecycle of one SQLite database: open, hand out the connection, close. It does not touch SQL and is not thread-safe;
 * the Repository that owns it decides how to serialize access (this template uses {@code synchronized}).
 */
public final class SqliteDatabase {

    private final String jdbcUrl;
    private final Path file;
    private final Logger logger;

    private Connection connection;

    /** File database; {@link #open()} creates the parent directory if it does not exist. */
    public SqliteDatabase(Path file, Logger logger) {
        this.file = file.toAbsolutePath();
        this.jdbcUrl = "jdbc:sqlite:" + this.file;
        this.logger = logger;
    }

    private SqliteDatabase(Logger logger) {
        this.file = null;
        this.jdbcUrl = "jdbc:sqlite::memory:";
        this.logger = logger;
    }

    /** For tests: {@code jdbc:sqlite::memory:}; each connection is its own database (so only a single connection can be used). */
    public static SqliteDatabase inMemory(Logger logger) {
        return new SqliteDatabase(logger);
    }

    /**
     * Opens the connection and applies pragmas.
     * <ul>
     *   <li>{@code journal_mode=WAL}: reads need not wait for writes (ignored by in-memory databases)</li>
     *   <li>{@code busy_timeout=3000}: wait three seconds for the lock instead of throwing SQLITE_BUSY immediately</li>
     *   <li>{@code foreign_keys=ON}: off by default in SQLite, and a per-connection setting</li>
     * </ul>
     */
    public void open() {
        if (isOpen()) {
            return;
        }
        try {
            if (file != null && file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            // Load the driver explicitly; the failure message is clearer than "No suitable driver"
            Class.forName("org.sqlite.JDBC");
            Connection opened = DriverManager.getConnection(jdbcUrl);
            try (Statement stmt = opened.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL");
                stmt.execute("PRAGMA busy_timeout=3000");
                stmt.execute("PRAGMA foreign_keys=ON");
            }
            this.connection = opened;
        } catch (ClassNotFoundException | IOException | SQLException e) {
            throw new DataAccessException("Failed to open database " + jdbcUrl, e);
        }
    }

    /** The open connection. Always go through here; do not store it in a field (delayed tasks after close would get a closed connection). */
    public Connection connection() {
        if (connection == null) {
            throw new DataAccessException("Database is closed: " + jdbcUrl);
        }
        return connection;
    }

    public boolean isOpen() {
        if (connection == null) {
            return false;
        }
        try {
            return !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /** Safe for both "never opened" and "already closed"; this is the path taken when onEnable fails halfway. */
    public void close() {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            logger.warn("Error while closing database {}", jdbcUrl, e);
        } finally {
            connection = null;
        }
    }
}
```

## `SchemaMigrations.java`

```java
package com.example.homes.persistence;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.slf4j.Logger;

/**
 * Applies ordered migrations according to {@code PRAGMA user_version}.
 *
 * <p>Rules: the step list may only be <b>appended to</b>; published steps must not be reordered, modified or deleted.
 * After step N (0-based) succeeds, user_version becomes N+1. Each step runs in one transaction;
 * on failure it is rolled back and the database stays at the last complete version.
 */
public final class SchemaMigrations {

    private SchemaMigrations() {
    }

    /** One migration step: a list of SQL statements to run in order. */
    public record Step(List<String> sql) {

        public Step {
            sql = List.copyOf(sql);
        }

        public static Step of(String... sql) {
            return new Step(List.of(sql));
        }
    }

    /** Upgrades the database to {@code steps.size()}. Refuses to start when the database is newer than the code, to avoid data loss from a downgrade. */
    public static void run(Connection connection, List<Step> steps, Logger logger) throws SQLException {
        int current = currentVersion(connection);
        if (current > steps.size()) {
            throw new SQLException("Database schema version " + current
                + " is newer than this plugin supports (" + steps.size() + "). Update the plugin.");
        }
        for (int v = current; v < steps.size(); v++) {
            apply(connection, steps.get(v), v);
            logger.info("Database migrated to schema version {}", v + 1);
        }
    }

    private static void apply(Connection connection, Step step, int index) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement stmt = connection.createStatement()) {
            for (String sql : step.sql()) {
                stmt.executeUpdate(sql);
            }
            // PRAGMA cannot bind parameters; index is our own integer, not external input
            stmt.executeUpdate("PRAGMA user_version = " + (index + 1));
            connection.commit();
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }

    public static int currentVersion(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA user_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }
}
```

## `HomeSchema.java`

```java
package com.example.homes.persistence;

import java.util.List;

/** This plugin's migration steps. Append only; to change a column, add a new step instead of editing an old one. */
public final class HomeSchema {

    private HomeSchema() {
    }

    public static final List<SchemaMigrations.Step> STEPS = List.of(
        // v1
        SchemaMigrations.Step.of(
            """
            CREATE TABLE homes (
                owner TEXT NOT NULL,
                name  TEXT NOT NULL,
                world TEXT NOT NULL,
                x     REAL NOT NULL,
                y     REAL NOT NULL,
                z     REAL NOT NULL,
                yaw   REAL NOT NULL,
                pitch REAL NOT NULL,
                PRIMARY KEY (owner, name)
            )
            """
        )
        // v2 onward: append here, for example
        // , SchemaMigrations.Step.of("ALTER TABLE homes ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0")
    );
}
```

## `Home.java`

```java
package com.example.homes.domain;

import java.util.UUID;

/** A player's home. The domain type uses only JDK types, so it can be created and tested without Bukkit. */
public record Home(UUID owner, String name, String world, double x, double y, double z, float yaw, float pitch) {

    public Home {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Home name must not be blank");
        }
    }
}
```

## `HomeRepository.java`

```java
package com.example.homes.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence interface for homes. Implementations must be thread-safe (reads on async threads, writes on the single writer thread);
 * callers must not call it on the main thread (it performs disk IO).
 */
public interface HomeRepository {

    List<Home> findByOwner(UUID owner);

    Optional<Home> find(UUID owner, String name);

    /** Inserts or overwrites the home with the same owner + name. */
    void save(Home home);

    /** Deletes; returns false if it does not exist. */
    boolean delete(UUID owner, String name);

    /** Identifies one home: owner + name. */
    record Key(UUID owner, String name) {
    }

    /**
     * Writes and deletes in ONE transaction: all of it is applied, or none of it (rolled back on failure).
     * One commit for a whole batch is much cheaper than one auto-commit per row.
     */
    void applyChanges(List<Home> saves, List<Key> deletes);

    /** Inserts or overwrites all homes in one transaction. */
    default void saveAll(List<Home> homes) {
        applyChanges(homes, List.of());
    }
}
```

## `SqliteHomeRepository.java`

```java
package com.example.homes.persistence;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;

import com.example.homes.domain.Home;
import com.example.homes.domain.HomeRepository;

/**
 * Uses only PreparedStatement (values are always bound with {@code ?}) and always try-with-resources.
 * The single connection is shared by the writer thread and async reads, so every method is {@code synchronized}.
 */
public final class SqliteHomeRepository implements HomeRepository {

    private static final String SELECT_COLUMNS = "owner, name, world, x, y, z, yaw, pitch";

    private final SqliteDatabase database;
    private final Logger logger;

    public SqliteHomeRepository(SqliteDatabase database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    /** Opens the connection and runs migrations. Throws {@link DataAccessException} on failure; onEnable decides whether to disable the plugin. */
    public synchronized void initialize() {
        database.open();
        try {
            SchemaMigrations.run(database.connection(), HomeSchema.STEPS, logger);
        } catch (SQLException e) {
            throw new DataAccessException("Schema migration failed", e);
        }
    }

    @Override
    public synchronized List<Home> findByOwner(UUID owner) {
        String sql = "SELECT " + SELECT_COLUMNS + " FROM homes WHERE owner = ? ORDER BY name";
        try (PreparedStatement ps = database.connection().prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                List<Home> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(read(rs));
                }
                return List.copyOf(result);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to load homes of " + owner, e);
        }
    }

    @Override
    public synchronized Optional<Home> find(UUID owner, String name) {
        String sql = "SELECT " + SELECT_COLUMNS + " FROM homes WHERE owner = ? AND name = ?";
        try (PreparedStatement ps = database.connection().prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            ps.setString(2, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to load home " + name + " of " + owner, e);
        }
    }

    @Override
    public synchronized void save(Home home) {
        String sql = """
            INSERT INTO homes (owner, name, world, x, y, z, yaw, pitch)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (owner, name) DO UPDATE SET
                world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z,
                yaw = excluded.yaw, pitch = excluded.pitch
            """;
        try (PreparedStatement ps = database.connection().prepareStatement(sql)) {
            ps.setString(1, home.owner().toString());
            ps.setString(2, home.name());
            ps.setString(3, home.world());
            ps.setDouble(4, home.x());
            ps.setDouble(5, home.y());
            ps.setDouble(6, home.z());
            ps.setFloat(7, home.yaw());
            ps.setFloat(8, home.pitch());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to save home " + home.name() + " of " + home.owner(), e);
        }
    }

    @Override
    public synchronized boolean delete(UUID owner, String name) {
        try (PreparedStatement ps = database.connection()
                 .prepareStatement("DELETE FROM homes WHERE owner = ? AND name = ?")) {
            ps.setString(1, owner.toString());
            ps.setString(2, name);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to delete home " + name + " of " + owner, e);
        }
    }

    /** Wraps all writes in one transaction: much faster than per-row auto-commit, and never leaves a half-written state. */
    @Override
    public synchronized void applyChanges(List<Home> saves, List<Key> deletes) {
        if (saves.isEmpty() && deletes.isEmpty()) {
            return;
        }
        try {
            var connection = database.connection();
            connection.setAutoCommit(false);
            try {
                for (Home home : saves) {
                    save(home);
                }
                for (Key key : deletes) {
                    delete(key.owner(), key.name());
                }
                connection.commit();
            } catch (RuntimeException | SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DataAccessException(
                "Failed to apply " + saves.size() + " saves and " + deletes.size() + " deletes", e);
        }
    }

    private static Home read(ResultSet rs) throws SQLException {
        return new Home(
            UUID.fromString(rs.getString("owner")),
            rs.getString("name"),
            rs.getString("world"),
            rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"),
            rs.getFloat("yaw"), rs.getFloat("pitch"));
    }
}
```

## `HomeFlusher.java`

```java
package com.example.homes.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;

import com.example.homes.domain.Home;
import com.example.homes.domain.HomeRepository;

/**
 * write-behind: calling {@link #markSaved}/{@link #markDeleted} from any thread only changes the dirty map;
 * the single writer thread drains the dirty map into the database.
 *
 * <p>The dirty map values are the "latest intent": {@code Optional.of(home)} = write, {@code Optional.empty()} = delete.
 * Draining uses {@code remove(key, value)}, so if an update arrives during the write, the new value stays in the map for the next round.
 */
public final class HomeFlusher {

    private record Key(UUID owner, String name) {
    }

    private final HomeRepository repository;
    private final Logger logger;
    private final Map<Key, Optional<Home>> dirty = new ConcurrentHashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Homes-writer");
        thread.setDaemon(true);
        return thread;
    });

    public HomeFlusher(HomeRepository repository, Logger logger) {
        this.repository = repository;
        this.logger = logger;
    }

    public void markSaved(Home home) {
        dirty.put(new Key(home.owner(), home.name()), Optional.of(home));
    }

    public void markDeleted(UUID owner, String name) {
        dirty.put(new Key(owner, name), Optional.empty());
    }

    /** Called periodically by the scheduler (any thread): hands the drain work to the single writer thread. */
    public void requestFlush() {
        try {
            writer.execute(this::drain);
        } catch (RejectedExecutionException e) {
            logger.debug("Flush requested after shutdown; the final synchronous flush will cover it.");
        }
    }

    /**
     * Drains the dirty map in ONE transaction per call. Called only by the writer thread or {@link #close}.
     * If the batch fails it is rolled back as a whole, and the entries are written one by one instead, so a single
     * bad row cannot hold back the others; whatever still fails stays in the dirty map and is retried next round.
     */
    private void drain() {
        Map<Key, Optional<Home>> snapshot = Map.copyOf(dirty);
        if (snapshot.isEmpty()) {
            return;
        }
        List<Home> saves = new ArrayList<>();
        List<HomeRepository.Key> deletes = new ArrayList<>();
        snapshot.forEach((key, intent) -> {
            if (intent.isPresent()) {
                saves.add(intent.get());
            } else {
                deletes.add(new HomeRepository.Key(key.owner(), key.name()));
            }
        });
        try {
            repository.applyChanges(saves, deletes);
            snapshot.forEach(dirty::remove);          // remove(key, value): a newer value stays for the next round
        } catch (RuntimeException e) {
            logger.error("Batch of {} home change(s) failed and was rolled back; writing them one by one", snapshot.size(), e);
            drainOneByOne(snapshot);
        }
    }

    private void drainOneByOne(Map<Key, Optional<Home>> snapshot) {
        for (Map.Entry<Key, Optional<Home>> entry : snapshot.entrySet()) {
            try {
                Optional<Home> intent = entry.getValue();
                if (intent.isPresent()) {
                    repository.save(intent.get());
                } else {
                    repository.delete(entry.getKey().owner(), entry.getKey().name());
                }
                dirty.remove(entry.getKey(), intent);
            } catch (RuntimeException e) {
                // Stays in the dirty map and is retried next round; do not swallow it
                logger.error("Failed to persist home {} of {}; will retry", entry.getKey().name(),
                    entry.getKey().owner(), e);
            }
        }
    }

    /**
     * For onDisable: the scheduler is already shut down and cannot schedule tasks, so stop the writer thread first and wait for it to finish,
     * then synchronously drain the remainder on the calling thread. Only close the database after this call.
     */
    public void close(long timeoutSeconds) {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(timeoutSeconds, TimeUnit.SECONDS)) {
                logger.error("Writer did not finish within {}s; forcing shutdown.", timeoutSeconds);
                writer.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writer.shutdownNow();
        }
        drain();
        if (!dirty.isEmpty()) {
            logger.error("{} home change(s) could not be persisted.", dirty.size());
        }
    }
}
```

## `HomeService.java`

```java
package com.example.homes;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.plugin.java.JavaPlugin;

import com.example.homes.domain.Home;
import com.example.homes.domain.HomeRepository;
import com.example.homes.persistence.HomeFlusher;

/**
 * Reads: async query, then the result is scheduled back to the main thread for the callback.
 * Writes: handed to {@link HomeFlusher} (write-behind), so callers are never blocked by disk IO.
 */
public final class HomeService {

    private final JavaPlugin plugin;
    private final HomeRepository repository;
    private final HomeFlusher flusher;

    public HomeService(JavaPlugin plugin, HomeRepository repository, HomeFlusher flusher) {
        this.plugin = plugin;
        this.repository = repository;
        this.flusher = flusher;
    }

    /** The callback always runs on the main thread; if the query fails it is called with an empty list and the error is logged. */
    public void loadHomes(UUID owner, Consumer<List<Home>> callback) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Home> loaded;
            try {
                loaded = repository.findByOwner(owner);
            } catch (RuntimeException e) {
                plugin.getSLF4JLogger().error("Failed to load homes of {}", owner, e);
                loaded = List.of();
            }
            List<Home> result = loaded;
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(result));
        });
    }

    public void setHome(Home home) {
        flusher.markSaved(home);
    }

    public void removeHome(UUID owner, String name) {
        flusher.markDeleted(owner, name);
    }
}
```

## `HomesPlugin.java`

```java
package com.example.homes;

import java.nio.file.Path;

import org.bukkit.plugin.java.JavaPlugin;

import com.example.homes.persistence.HomeFlusher;
import com.example.homes.persistence.SqliteDatabase;
import com.example.homes.persistence.SqliteHomeRepository;

public final class HomesPlugin extends JavaPlugin {

    private static final long FLUSH_INTERVAL_TICKS = 20L * 5;
    private static final long CLOSE_TIMEOUT_SECONDS = 10L;

    private SqliteDatabase database;
    private HomeFlusher flusher;
    private HomeService homes;

    @Override
    public void onEnable() {
        Path dbFile = getDataFolder().toPath().resolve("homes.db");
        database = new SqliteDatabase(dbFile, getSLF4JLogger());
        SqliteHomeRepository repository = new SqliteHomeRepository(database, getSLF4JLogger());
        try {
            repository.initialize();
        } catch (RuntimeException e) {
            getSLF4JLogger().error("Could not initialise the database; disabling plugin.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        flusher = new HomeFlusher(repository, getSLF4JLogger());
        homes = new HomeService(this, repository, flusher);

        // Request a flush periodically: the scheduler only "wakes up" the writer; the actual writes happen on the single writer thread
        getServer().getScheduler().runTaskTimerAsynchronously(this, flusher::requestFlush,
            FLUSH_INTERVAL_TICKS, FLUSH_INTERVAL_TICKS);
    }

    @Override
    public void onDisable() {
        // The scheduler is already shut down: runTask/runTaskAsynchronously can no longer be used, so flush synchronously and only then close the database
        if (flusher != null) {
            flusher.close(CLOSE_TIMEOUT_SECONDS);
        }
        if (database != null) {
            database.close();
        }
    }

    public HomeService homes() {
        return homes;
    }
}
```
