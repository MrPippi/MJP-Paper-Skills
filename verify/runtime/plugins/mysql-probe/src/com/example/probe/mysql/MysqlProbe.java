package com.example.probe.mysql;

import com.example.coins.CoinRepository;
import com.example.coins.db.Database;
import com.example.coins.db.DatabaseConfig;
import com.example.coins.db.Migrations;
import com.example.coins.db.Uuids;
import com.example.coins.session.PlayerSessions;
import com.example.coins.stats.StatsBuffer;
import com.example.probe.Probe;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * paper-mysql-pool (template and example classes in this jar) against the database named by the PROBE_DB_* environment
 * variables: a throwaway MySQL or MariaDB, all tables are dropped first. Runs off the main thread, like the plugin would.
 */
public final class MysqlProbe extends Probe {

    private static final int POOL = 4;
    private static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("f0000000-0000-0000-0000-00000000000b");

    @Override
    protected void start() {
        Thread thread = new Thread(() -> guard(this::checks), "mysql-probe");
        thread.setDaemon(true);
        thread.start();
    }

    private void checks() throws Exception {
        DatabaseConfig config = config(System.getenv("PROBE_DB_PASSWORD"));
        log("config prints as " + config);
        check("the password is not in toString()", !config.toString().contains(config.password()));
        try (Database database = new Database(config, getSLF4JLogger())) {
            environment(database);
            migrations(database, config);
            coins(database);
            deadlock(database);
            sessions(database);
            statistics(database);
            check("rows are readable after the pool was used by all checks", new CoinRepository(database).balance(ALICE).join() >= 0);
            closing(config);
        }
        String error = "connected";
        long started = System.nanoTime();
        try {
            new Database(config("wrong"), getSLF4JLogger()).close();
        } catch (RuntimeException e) {
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        log("wrong password after " + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) + " ms -> " + error);
        check("a wrong password fails in the constructor", error.startsWith("PoolInitializationException"));
        finish();
    }

    private static DatabaseConfig config(String password) {
        return new DatabaseConfig(System.getenv("PROBE_DB_HOST"), Integer.parseInt(System.getenv("PROBE_DB_PORT")),
                System.getenv("PROBE_DB_NAME"), System.getenv("PROBE_DB_USER"), password, "PREFERRED", POOL);
    }

    private void environment(Database database) {
        String product = database.runBlocking(connection -> connection.getMetaData().getDatabaseProductName() + " "
                + connection.getMetaData().getDatabaseProductVersion() + ", driver " + connection.getMetaData().getDriverVersion());
        log("database " + product);
        log("driver from " + driverLocation());
        log("HikariCP from " + HikariDataSource.class.getProtectionDomain().getCodeSource().getLocation());
        check("the driver comes from the server's libraries, not from the plugin", driverLocation().contains("libraries/com/mysql"));
        database.runBlocking(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String table : List.of("coins", "coins_schema", "player_sessions", "player_sessions_schema", "stats", "race", "race_schema")) {
                    statement.execute("DROP TABLE IF EXISTS " + table);
                }
            }
            return null;
        });
    }

    private static String driverLocation() {
        try {
            return Class.forName("com.mysql.cj.jdbc.Driver").getProtectionDomain().getCodeSource().getLocation().toString();
        } catch (ClassNotFoundException e) {
            return e.toString();
        }
    }

    private void migrations(Database database, DatabaseConfig config) throws Exception {
        migrate(database, CoinRepository.SCHEMA);
        migrate(database, CoinRepository.SCHEMA);
        check("migrations run once", number(database, "SELECT version FROM coins_schema") == 2);

        // Two "servers" start at the same moment; CREATE TABLE without IF NOT EXISTS would fail for the second one
        Migrations race = new Migrations("race_schema", List.of("CREATE TABLE race (id INT PRIMARY KEY)", "INSERT INTO race VALUES (1)"));
        try (Database other = new Database(config, getSLF4JLogger())) {
            CompletableFuture<Void> first = CompletableFuture.runAsync(() -> migrate(database, race));
            CompletableFuture<Void> second = CompletableFuture.runAsync(() -> migrate(other, race));
            CompletableFuture.allOf(first, second).get(90, TimeUnit.SECONDS);
        }
        check("two servers migrating at once do it once", number(database, "SELECT COUNT(*) FROM race") == 1);
        boolean refused = false;
        try {
            migrate(database, new Migrations("race_schema", List.of("SELECT 1")));
        } catch (RuntimeException e) {
            refused = String.valueOf(e.getCause().getMessage()).contains("newer than this plugin");
        }
        check("a newer schema is refused", refused);
        migrate(database, PlayerSessions.SCHEMA);
    }

    private void migrate(Database database, Migrations migrations) {
        database.runBlocking(connection -> {
            migrations.run(connection, getSLF4JLogger());
            return null;
        });
    }

    private void coins(Database database) throws Exception {
        CoinRepository coins = new CoinRepository(database);
        check("a player without a row has 0", coins.balance(ALICE).join() == 0);
        check("nothing to withdraw without a row", !coins.withdraw(ALICE, 1).join());
        coins.deposit(ALICE, 600).join();
        coins.deposit(ALICE, 400).join();
        check("deposits create the row and add up", coins.balance(ALICE).join() == 1000);
        check("uuid round trip", ALICE.equals(database.run(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT player FROM coins"); ResultSet row = statement.executeQuery()) {
                row.next();
                return Uuids.fromBytes(row.getBytes(1));
            }
        }).join()));

        List<CompletableFuture<Boolean>> withdrawals = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            withdrawals.add(coins.withdraw(ALICE, 30));
        }
        long succeeded = withdrawals.stream().filter(CompletableFuture::join).count();
        check("50 parallel withdrawals of 30 from 1000: 33 succeed, 10 are left", succeeded == 33 && coins.balance(ALICE).join() == 10);

        coins.deposit(ALICE, 990).join();
        coins.deposit(BOB, 1000).join();
        List<CompletableFuture<Boolean>> transfers = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            transfers.add(i % 2 == 0 ? coins.transfer(ALICE, BOB, 7) : coins.transfer(BOB, ALICE, 5));
        }
        CompletableFuture.allOf(transfers.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);
        long alice = coins.balance(ALICE).join();
        long bob = coins.balance(BOB).join();
        log("after 200 crossing transfers: " + alice + " + " + bob);
        check("200 crossing transfers keep the total", alice == 800 && bob == 1200);
        check("a transfer without enough coins changes nothing", !coins.transfer(ALICE, BOB, 5000).join() && coins.balance(BOB).join() == bob);
    }

    /** Two transactions take the same two rows in opposite order; the database kills one, which must run again. */
    private void deadlock(Database database) throws Exception {
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch bothHoldOne = new CountDownLatch(2);
        CompletableFuture<Void> one = database.transaction(connection -> lockBoth(connection, ALICE, BOB, runs, bothHoldOne));
        CompletableFuture<Void> two = database.transaction(connection -> lockBoth(connection, BOB, ALICE, runs, bothHoldOne));
        CompletableFuture.allOf(one, two).get(60, TimeUnit.SECONDS);
        log("deadlock: two transactions needed " + runs.get() + " runs");
        check("a deadlocked transaction is run again and succeeds", runs.get() >= 3);

        long before = new CoinRepository(database).balance(ALICE).join();
        boolean failed = false;
        try {
            database.transaction(connection -> {
                update(connection, ALICE);
                throw new IllegalStateException("bug in plugin code");
            }).join();
        } catch (CompletionException e) {
            failed = e.getCause() instanceof IllegalStateException;
        }
        check("an exception rolls the transaction back and reaches the caller", failed && new CoinRepository(database).balance(ALICE).join() == before);
    }

    private static Void lockBoth(Connection connection, UUID first, UUID second, AtomicInteger runs, CountDownLatch latch) throws SQLException {
        runs.incrementAndGet();
        update(connection, first);
        latch.countDown();
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        update(connection, second);
        return null;
    }

    private static void update(Connection connection, UUID player) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("UPDATE coins SET balance = balance + 1 WHERE player = ?")) {
            statement.setBytes(1, Uuids.toBytes(player));
            statement.executeUpdate();
        }
    }

    private void sessions(Database database) throws Exception {
        PlayerSessions sessions = new PlayerSessions(database, 2);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        check("a session can be taken once", sessions.acquire(ALICE, first).join() && !sessions.acquire(ALICE, second).join());
        sessions.release(ALICE, second).join();
        check("a foreign token cannot release it", !sessions.acquire(ALICE, second).join());
        sessions.release(ALICE, first).join();
        check("after the release the next login gets it", sessions.acquire(ALICE, second).join());
        for (int i = 0; i < 3; i++) {
            Thread.sleep(1000);
            sessions.renew(Map.of(ALICE, second)).join();
        }
        check("a renewed session does not expire", !sessions.acquire(ALICE, first).join());
        Thread.sleep(2500);
        check("the session of a crashed server expires", sessions.acquire(ALICE, first).join());
    }

    private void statistics(Database database) {
        database.runBlocking(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE stats (player BINARY(16) PRIMARY KEY, kills BIGINT NOT NULL, seconds BIGINT NOT NULL) ENGINE=InnoDB");
            }
            return null;
        });
        StatsBuffer lobby = new StatsBuffer(database, getSLF4JLogger());
        StatsBuffer survival = new StatsBuffer(database, getSLF4JLogger());
        lobby.add(ALICE, 1, 10);
        lobby.add(BOB, 2, 20);
        survival.add(ALICE, 5, 50);
        CompletableFuture.allOf(lobby.flush(), survival.flush()).join();
        lobby.add(ALICE, 1, 0);
        lobby.flush().join();
        check("statistics of two servers add up", number(database, "SELECT SUM(kills) FROM stats") == 9
                && number(database, "SELECT SUM(seconds) FROM stats") == 80 && number(database, "SELECT COUNT(*) FROM stats") == 2);
    }

    private void closing(DatabaseConfig config) {
        Database database = new Database(config, getSLF4JLogger());
        CoinRepository coins = new CoinRepository(database);
        UUID carol = UUID.randomUUID();
        List<CompletableFuture<Void>> queued = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            queued.add(coins.deposit(carol, 1));
        }
        database.close();
        check("close() finishes queued work", queued.stream().allMatch(f -> f.isDone() && !f.isCompletedExceptionally()));
        check("calls after close() fail through the future", coins.balance(carol).isCompletedExceptionally());
    }

    private static long number(Database database, String sql) {
        return database.runBlocking(connection -> {
            try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery(sql)) {
                row.next();
                return row.getLong(1);
            }
        });
    }
}
