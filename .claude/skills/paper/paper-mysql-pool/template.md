# Paper MySQL Pool — Code Template

Full, compile-verified source for [`SKILL.md`](SKILL.md). The base package is `com.example.coins`; rename it to your `base_package`. Rules, thread safety and the fallback table are in `SKILL.md`.

## `DatabaseConfig.java`

```java
package com.example.coins.db;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Connection settings, read once at startup.
 *
 * @param sslMode  Connector/J {@code sslMode}: PREFERRED encrypts if the server can, REQUIRED insists on it
 * @param poolSize connections per Minecraft server, not per player
 */
public record DatabaseConfig(String host, int port, String database, String user, String password, String sslMode, int poolSize) {

    private static final int MAX_POOL_SIZE = 16;

    public DatabaseConfig {
        if (host.isBlank() || database.isBlank() || user.isBlank()) {
            throw new IllegalArgumentException("database.host, database.name and database.user must be set");
        }
        if (!database.matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException("database.name contains characters that are not allowed: " + database);
        }
        if (poolSize < 1 || poolSize > MAX_POOL_SIZE) {
            throw new IllegalArgumentException("database.pool-size must be between 1 and " + MAX_POOL_SIZE);
        }
    }

    /** @param passwordOverride for example from an environment variable; null or blank to use the config value */
    public static DatabaseConfig from(ConfigurationSection section, String passwordOverride) {
        boolean override = passwordOverride != null && !passwordOverride.isBlank();
        return new DatabaseConfig(
                section.getString("host", "localhost"),
                section.getInt("port", 3306),
                section.getString("name", ""),
                section.getString("user", ""),
                override ? passwordOverride : section.getString("password", ""),
                section.getString("ssl-mode", "PREFERRED"),
                section.getInt("pool-size", 4));
    }

    String jdbcUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + database;
    }

    /** Records print every component; this one must not print the password. */
    @Override
    public String toString() {
        return user + "@" + host + ":" + port + "/" + database;
    }
}
```

## `DatabaseException.java`

```java
package com.example.coins.db;

/** A database call failed. Delivered through the returned future, never swallowed. */
public final class DatabaseException extends RuntimeException {

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

## `Database.java`

```java
package com.example.coins.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Connection pool plus the threads that use it: as many threads as connections, so nobody waits for a connection and the
 * queue is in one place. All methods return at once; the futures complete on a database thread.
 */
public final class Database implements AutoCloseable {

    /** Work on one connection. Return plain values: the connection goes back to the pool afterwards. */
    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection connection) throws SQLException;
    }

    private static final int MAX_ATTEMPTS = 4;
    private static final int RETRY_DELAY_MS = 30;
    private static final int ER_LOCK_WAIT_TIMEOUT = 1205;
    private static final int ER_LOCK_DEADLOCK = 1213;
    private static final long CLOSE_TIMEOUT_SECONDS = 15;

    private final Logger logger;
    private final HikariDataSource pool;
    private final ExecutorService workers;

    /** Connects and blocks until the first connection works; throws if that takes longer than 10 seconds. Call it in onEnable. */
    public Database(DatabaseConfig config, Logger logger) {
        this.logger = logger;
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("Coins-db");
        hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");      // DriverManager does not see drivers of other class loaders
        hikari.setJdbcUrl(config.jdbcUrl());
        hikari.setUsername(config.user());
        hikari.setPassword(config.password());
        hikari.setMaximumPoolSize(config.poolSize());
        hikari.setConnectionTimeout(5_000);                         // the default of 30 s hides an outage for too long
        hikari.setInitializationFailTimeout(10_000);
        hikari.setMaxLifetime(TimeUnit.MINUTES.toMillis(10));       // must be shorter than the server's wait_timeout
        hikari.setKeepaliveTime(TimeUnit.MINUTES.toMillis(2));
        hikari.setTransactionIsolation("TRANSACTION_READ_COMMITTED");   // fewer gap locks than the default, so fewer deadlocks
        hikari.addDataSourceProperty("sslMode", config.sslMode());
        hikari.addDataSourceProperty("connectTimeout", "5000");
        hikari.addDataSourceProperty("socketTimeout", "30000");     // without it a dead connection blocks a thread forever
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("rewriteBatchedStatements", "true");
        this.pool = new HikariDataSource(hikari);
        AtomicInteger number = new AtomicInteger();
        this.workers = Executors.newFixedThreadPool(config.poolSize(), task -> {
            Thread thread = new Thread(task, "Coins-db-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Runs on the calling thread. Only for startup, for example migrations in onEnable. */
    public <T> T runBlocking(SqlFunction<T> work) {
        try (Connection connection = pool.getConnection()) {
            return work.apply(connection);
        } catch (SQLException e) {
            throw new DatabaseException("Database call failed", e);
        }
    }

    /** One statement, or several that do not depend on each other. Every statement commits by itself. */
    public <T> CompletableFuture<T> run(SqlFunction<T> work) {
        return submit(() -> runBlocking(work));
    }

    /**
     * All or nothing. After a deadlock or lock timeout the whole function runs again, so it must have no effects outside the
     * database. A lost connection is not retried: the commit may have arrived.
     */
    public <T> CompletableFuture<T> transaction(SqlFunction<T> work) {
        return submit(() -> {
            for (int attempt = 1; ; attempt++) {
                try {
                    return inTransaction(work);
                } catch (SQLException e) {
                    if (attempt >= MAX_ATTEMPTS || !isLockConflict(e)) {
                        throw new DatabaseException("Transaction failed after " + attempt + " attempt(s)", e);
                    }
                    logger.debug("Lock conflict, attempt {}", attempt, e);
                    pause(attempt);
                }
            }
        });
    }

    private <T> T inTransaction(SqlFunction<T> work) throws SQLException {
        try (Connection connection = pool.getConnection()) {
            connection.setAutoCommit(false);                        // Hikari restores it when the connection is returned
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        }
    }

    private <T> CompletableFuture<T> submit(Supplier<T> work) {
        try {
            return CompletableFuture.supplyAsync(work, workers);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(new DatabaseException("Database is closed", e));
        }
    }

    private static boolean isLockConflict(SQLException e) {
        return e.getErrorCode() == ER_LOCK_DEADLOCK || e.getErrorCode() == ER_LOCK_WAIT_TIMEOUT;
    }

    private static void pause(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(RETRY_DELAY_MS) + (long) attempt * RETRY_DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DatabaseException("Interrupted while waiting to retry", e);
        }
    }

    /** Finishes queued work, then closes the pool. Call it last in onDisable. */
    @Override
    public void close() {
        workers.shutdown();
        try {
            if (!workers.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.error("{} database call(s) dropped on shutdown", workers.shutdownNow().size());
            }
        } catch (InterruptedException e) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
        pool.close();
    }
}
```

## `Migrations.java`

```java
package com.example.coins.db;

import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Ordered schema changes. Several servers may start at the same time, so the work is done under a named database lock.
 * One statement per step: MySQL commits every DDL statement on its own, a step with two statements could stop halfway.
 */
public final class Migrations {

    private static final int LOCK_TIMEOUT_SECONDS = 60;
    private static final int MAX_LOCK_NAME = 64;

    private final String versionTable;
    private final List<String> steps;

    /**
     * @param versionTable table that stores the schema version, with your plugin's prefix; a constant, never user input
     * @param steps        append only; never change or reorder a released step
     */
    public Migrations(String versionTable, List<String> steps) {
        if (!versionTable.matches("[a-z0-9_]+")) {
            throw new IllegalArgumentException("Invalid table name: " + versionTable);
        }
        this.versionTable = versionTable;
        this.steps = List.copyOf(steps);
    }

    public void run(Connection connection, Logger logger) throws SQLException {
        // Lock names are global on the database server, so the name contains the database
        String name = connection.getCatalog() + "." + versionTable;
        String lock = name.substring(Math.max(0, name.length() - MAX_LOCK_NAME));
        if (!getLock(connection, lock)) {
            throw new SQLException("Another server has been migrating the database for " + LOCK_TIMEOUT_SECONDS + " s");
        }
        try {
            migrate(connection, logger);
        } finally {
            releaseLock(connection, lock);
        }
    }

    private void migrate(Connection connection, Logger logger) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS " + versionTable + " (id TINYINT PRIMARY KEY, version INT NOT NULL) ENGINE=InnoDB");
            statement.execute("INSERT IGNORE INTO " + versionTable + " (id, version) VALUES (1, 0)");
            int current;
            try (ResultSet row = statement.executeQuery("SELECT version FROM " + versionTable + " WHERE id = 1")) {
                row.next();
                current = row.getInt(1);
            }
            if (current > steps.size()) {
                throw new SQLException("Database schema " + current + " is newer than this plugin (" + steps.size() + "). Update the plugin.");
            }
            for (int version = current; version < steps.size(); version++) {
                statement.execute(steps.get(version));
                statement.execute("UPDATE " + versionTable + " SET version = " + (version + 1) + " WHERE id = 1");
                logger.info("Database schema is now version {}", version + 1);
            }
        }
    }

    private static boolean getLock(Connection connection, String lock) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT GET_LOCK(?, ?)")) {
            statement.setString(1, lock);
            statement.setInt(2, LOCK_TIMEOUT_SECONDS);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() && row.getInt(1) == 1;
            }
        }
    }

    private static void releaseLock(Connection connection, String lock) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            statement.setString(1, lock);
            statement.executeQuery().close();
        }
    }
}
```

## `Uuids.java`

```java
package com.example.coins.db;

import java.nio.ByteBuffer;
import java.util.UUID;

/** UUIDs as BINARY(16): less than half the size of text in every index. Read them in a console with {@code HEX(player)}. */
public final class Uuids {

    private Uuids() {
    }

    public static byte[] toBytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    public static UUID fromBytes(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
```

## `CoinRepository.java`

```java
package com.example.coins;

import com.example.coins.db.Database;
import com.example.coins.db.Migrations;
import com.example.coins.db.Uuids;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Balances shared by all servers of the network. The database does the arithmetic ({@code balance = balance - ?}); reading a
 * balance, changing it in Java and writing it back would undo what another server did in between.
 */
public final class CoinRepository {

    public static final Migrations SCHEMA = new Migrations("coins_schema", List.of(
            """
            CREATE TABLE coins (
                player  BINARY(16) NOT NULL PRIMARY KEY,
                balance BIGINT     NOT NULL
            ) ENGINE=InnoDB
            """,
            "CREATE INDEX coins_by_balance ON coins (balance)"));

    private final Database database;

    public CoinRepository(Database database) {
        this.database = database;
    }

    /** 0 for a player without a row. */
    public CompletableFuture<Long> balance(UUID player) {
        return database.run(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT balance FROM coins WHERE player = ?")) {
                statement.setBytes(1, Uuids.toBytes(player));
                try (ResultSet row = statement.executeQuery()) {
                    return row.next() ? row.getLong(1) : 0L;
                }
            }
        });
    }

    public CompletableFuture<Void> deposit(UUID player, long amount) {
        requirePositive(amount);
        return database.run(connection -> {
            add(connection, player, amount);
            return null;
        });
    }

    /** False when the balance is too small; nothing changes then. */
    public CompletableFuture<Boolean> withdraw(UUID player, long amount) {
        requirePositive(amount);
        return database.run(connection -> subtract(connection, player, amount));
    }

    /** Moves coins in one transaction. False when the sender has too few. */
    public CompletableFuture<Boolean> transfer(UUID from, UUID to, long amount) {
        requirePositive(amount);
        if (from.equals(to)) {
            throw new IllegalArgumentException("Cannot transfer to the same player");
        }
        return database.transaction(connection -> {
            lockInOrder(connection, from, to);
            if (!subtract(connection, from, amount)) {
                return false;
            }
            add(connection, to, amount);
            return true;
        });
    }

    /** Takes both row locks in primary key order, so two opposite transfers wait for each other instead of deadlocking. */
    private static void lockInOrder(Connection connection, UUID a, UUID b) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT player FROM coins WHERE player IN (?, ?) ORDER BY player FOR UPDATE")) {
            statement.setBytes(1, Uuids.toBytes(a));
            statement.setBytes(2, Uuids.toBytes(b));
            statement.executeQuery().close();
        }
    }

    private static void add(Connection connection, UUID player, long amount) throws SQLException {
        // The amount is bound twice: VALUES(balance) is deprecated in MySQL 8, and its replacement does not exist in MariaDB
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO coins (player, balance) VALUES (?, ?) ON DUPLICATE KEY UPDATE balance = balance + ?")) {
            statement.setBytes(1, Uuids.toBytes(player));
            statement.setLong(2, amount);
            statement.setLong(3, amount);
            statement.executeUpdate();
        }
    }

    private static boolean subtract(Connection connection, UUID player, long amount) throws SQLException {
        // Check and change in one statement: there is no moment in between for another server
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE coins SET balance = balance - ? WHERE player = ? AND balance >= ?")) {
            statement.setLong(1, amount);
            statement.setBytes(2, Uuids.toBytes(player));
            statement.setLong(3, amount);
            return statement.executeUpdate() == 1;
        }
    }

    private static void requirePositive(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive: " + amount);
        }
    }
}
```

## `CoinsPlugin.java`

```java
package com.example.coins;

import com.example.coins.db.Database;
import com.example.coins.db.DatabaseConfig;
import com.example.coins.db.DatabaseException;
import com.zaxxer.hikari.pool.HikariPool;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class CoinsPlugin extends JavaPlugin {

    private static final String PASSWORD_VARIABLE = "COINS_DB_PASSWORD";

    private Database database;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        CoinRepository coins;
        try {
            ConfigurationSection section = getConfig().getConfigurationSection("database");
            if (section == null) {
                throw new IllegalArgumentException("config.yml has no database section");
            }
            DatabaseConfig config = DatabaseConfig.from(section, System.getenv(PASSWORD_VARIABLE));
            getSLF4JLogger().info("Connecting to {}", config);
            database = new Database(config, getSLF4JLogger());
            database.runBlocking(connection -> {
                CoinRepository.SCHEMA.run(connection, getSLF4JLogger());
                return null;
            });
            coins = new CoinRepository(database);
        } catch (IllegalArgumentException | DatabaseException | HikariPool.PoolInitializationException e) {
            getSLF4JLogger().error("No database, disabling the plugin", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                Commands.literal("coins")
                        .requires(source -> source.getSender() instanceof Player)
                        .executes(context -> {
                            showBalance(coins, (Player) context.getSource().getSender());
                            return 1;
                        })
                        .build()));
    }

    private void showBalance(CoinRepository coins, Player player) {
        UUID id = player.getUniqueId();
        coins.balance(id).whenComplete((balance, error) -> {
            if (!isEnabled()) {
                return;                                             // the server is stopping: scheduling would throw
            }
            getServer().getScheduler().runTask(this, () -> {
                Player online = getServer().getPlayer(id);          // they may have left while the query ran
                if (online == null) {
                    return;
                }
                if (error != null) {
                    getSLF4JLogger().error("Failed to load the balance of {}", id, error);
                    online.sendMessage(Component.text("The database does not answer. Try again later.", NamedTextColor.RED));
                } else {
                    online.sendMessage(Component.text("You have " + balance + " coins."));
                }
            });
        });
    }

    @Override
    public void onDisable() {
        if (database != null) {
            database.close();
        }
    }
}
```

## `config.yml`

```yaml
database:
  host: localhost
  port: 3306
  name: minecraft
  user: minecraft
  # Leave empty and set the environment variable COINS_DB_PASSWORD instead, if your host allows it
  password: ''
  # PREFERRED, REQUIRED, VERIFY_IDENTITY or DISABLED
  ssl-mode: PREFERRED
  # Connections per Minecraft server
  pool-size: 4
```

## `plugin.yml`

```yaml
name: Coins
version: '1.0.0'
main: com.example.coins.CoinsPlugin
api-version: '26.3'
libraries:
  - com.zaxxer:HikariCP:7.1.0
```
