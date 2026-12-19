---
name: paper-mysql-pool
description: "Paper 插件的 MySQL／MariaDB 連線池：HikariCP、與連線數相同的執行緒、CompletableFuture、死結自動重試的交易、多台伺服器同時啟動也安全的資料表遷移、不會互相覆蓋的餘額更新，以及跨伺服器玩家資料鎖；已在 MySQL 8.4 與 MariaDB 11.4 實際執行 / MySQL and MariaDB connection pool for Paper plugins: HikariCP, as many threads as connections, CompletableFuture, transactions retried after deadlocks, migrations that are safe when several servers start at once, balance updates that do not overwrite each other, and a cross-server player data lock; run against MySQL 8.4 and MariaDB 11.4"
---

# Paper MySQL Pool

## Skill Name

`paper-mysql-pool`

## Purpose

Share data between several Minecraft servers through one MySQL or MariaDB database. For a single server use `paper-sqlite-repository`: no setup, no network, faster.

| Problem | Approach in this template |
|------|------|
| `No suitable driver` although the driver is there | `driverClassName` is set; `DriverManager` does not see drivers of other class loaders |
| The server freezes when the database is slow | Only `runBlocking` blocks, and it is used in `onEnable` only. Everything else returns a `CompletableFuture` |
| `Connection is not available, request timed out` | As many worker threads as connections: tasks wait in one queue, not for a connection |
| `Communications link failure` after a quiet night | `maxLifetime` and keepalive below the server's `wait_timeout` |
| Two servers read 100, both write 90 | The database calculates: `UPDATE … SET balance = balance - ? WHERE balance >= ?` |
| `Deadlock found when trying to get lock` | Locks are taken in a fixed order, and `transaction` runs again after a lock conflict |
| Two servers start at once and both create the tables | `Migrations` runs under a named database lock |
| A player switches servers faster than their data is saved | A session lock in the database (example 1) |

Checked at runtime with the probe in this repository (`verify/runtime/plugins/mysql-probe`): Paper 26.3 with MySQL 8.4 and Paper 1.21.11 with MariaDB 11.4.

| Behavior | Result |
|------|------|
| Driver class | comes from the server's own `libraries/` (Connector/J 9.2.0 on both versions), also against MariaDB |
| Two pools run the same migrations at once | every step runs once |
| 50 parallel withdrawals of 30 from 1000 | 33 succeed, 10 are left |
| 200 crossing transfers between two players | the total is unchanged, no transfer fails |
| Forced deadlock | one transaction runs a second time, both succeed |
| `close()` with 100 queued writes | all are written; later calls fail through their future |
| Wrong password | `PoolInitializationException` in the constructor |

## Paper Version Requirements

- Paper 1.21.11 / 26.3: same source on both, compile-verified
- MySQL 8.0.1+ or MariaDB 10.6+. Other databases need different SQL (`ON DUPLICATE KEY`, `GET_LOCK`)
- **Folia**: the database code has no Bukkit calls and works unchanged. Return to the player with the entity scheduler instead of `runTask` (see `paper-folia-scheduler`)

## Triggers

- 「MySQL」「MariaDB」「HikariCP」「連線池」「connection pool」「跨服資料」「跨服同步」「多伺服器共用資料庫」
- 「cross-server data」「player data sync」「玩家資料同步」「No suitable driver」「Communications link failure」「deadlock」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `base_package` | `com.example.coins` | Root package |
| `tables` | `coins` | Tables, as append-only migration steps |
| `pool_size` | `4` | Connections per Minecraft server |
| `password_variable` | `COINS_DB_PASSWORD` | Environment variable that overrides the config value |

## Outputs

- `DatabaseConfig.java` — validated settings
- `Database.java`, `DatabaseException.java` — pool, worker threads, transactions, shutdown
- `Migrations.java` — schema steps under a database lock
- `Uuids.java` — UUID to `BINARY(16)` and back
- `CoinRepository.java` — example repository
- `CoinsPlugin.java`, `config.yml`, `plugin.yml` — wiring

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md).

```groovy
dependencies {
    compileOnly 'com.zaxxer:HikariCP:7.1.0'
}
```

`libraries:` in `plugin.yml` contains only HikariCP. Paper already ships MySQL Connector/J, and its class loader is asked first, so a driver version listed there is downloaded but not used. The MariaDB driver (`org.mariadb.jdbc:mariadb-java-client`) is not shipped; add it only if you need it, with `jdbc:mariadb://` and `org.mariadb.jdbc.Driver`.

## Code Template

Read [`template.md`](template.md) before writing code. It contains the full source, one section per file:

| File | Package | Role |
|------|------|------|
| `DatabaseConfig.java` | `com.example.coins.db` | Settings; never prints the password |
| `DatabaseException.java` | `com.example.coins.db` | Unchecked wrapper, arrives through the future |
| `Database.java` | `com.example.coins.db` | `run`, `transaction`, `runBlocking`, `close` |
| `Migrations.java` | `com.example.coins.db` | Schema version and steps |
| `Uuids.java` | `com.example.coins.db` | `BINARY(16)` |
| `CoinRepository.java` | `com.example.coins` | Balance, deposit, withdraw, transfer |
| `CoinsPlugin.java` | `com.example.coins` | Wiring and `/coins` |
| `config.yml`, `plugin.yml` | resources | Settings, libraries |

### Rules for SQL that several servers run

- Change values with the old value inside the statement (`balance = balance + ?`). Never read, calculate in Java and write back
- Put the condition into the `UPDATE` and look at the number of changed rows
- Several statements that belong together go into `transaction`. The function may run more than once: no messages, no items, no counters inside it
- Lock rows in the same order everywhere (primary key order)
- A cache on one server does not see changes of the others. Read again before every decision, or accept old values for display only
- Use the database clock (`NOW(3)`) for anything two servers compare

### MySQL and MariaDB differences

| Topic | Note |
|------|------|
| Upsert | `ON DUPLICATE KEY UPDATE x = VALUES(x)` works on both; MySQL logs a deprecation warning. `AS new … new.x` exists only in MySQL |
| Changed rows | An upsert reports 1 for an insert, 2 for an update |
| DDL | `CREATE`/`ALTER` commit at once and cannot be rolled back. One statement per migration step |
| Text | `utf8mb4` is the default of both; the old `utf8` cannot store emoji |
| Player names | The default collation ignores case: `Steve` and `steve` are the same key. Use UUIDs as keys |

### Pool size

Four connections are enough for most plugins: a query takes about a millisecond, so one connection handles hundreds per second. The sum over all Minecraft servers and plugins must stay below the database's `max_connections` (default 151).

## Recommended Directory Structure

```
src/main/java/com/example/coins/
├── CoinsPlugin.java
├── CoinRepository.java
└── db/
    ├── Database.java
    ├── DatabaseConfig.java
    ├── DatabaseException.java
    ├── Migrations.java
    └── Uuids.java
src/main/resources/
├── config.yml
└── plugin.yml
```

## Thread Safety

- `run` and `transaction` may be called from any thread. Their functions and the callbacks of the future run on a database thread: no Bukkit API there, switch with `runTask` first
- Never call `join()` or `get()` on the main thread. The exceptions are `onEnable` and `onDisable`
- `AsyncPlayerPreLoginEvent` runs on its own thread; loading player data and waiting there is fine
- Never call `join()` on another database future inside `run` or `transaction`: with all threads waiting, nobody is left to do the work
- See [`references/paper-threading.md`](references/paper-threading.md)

## Security

- Create a database user with rights on this one database, not `root`
- Values go through `?` parameters. Table names cannot be parameters: use constants
- Across hosts use a private network and `ssl-mode: REQUIRED` or `VERIFY_IDENTITY`; do not open port 3306 to the internet
- Never log the JDBC properties or the config section

## Fallback

| Error | Cause | Fix |
|------|------|------|
| `No suitable driver found for jdbc:mysql://…` | `DriverManager.getConnection`, or no `driverClassName` | Use the pool with `driverClassName` |
| `NoClassDefFoundError: com/zaxxer/hikari/…` | `libraries:` missing, or `paper-plugin.yml` (which ignores it) | Add it to `plugin.yml`; with `paper-plugin.yml` use a `PluginLoader` |
| `Public Key Retrieval is not allowed` | `ssl-mode: DISABLED` with a MySQL 8 user | Use `PREFERRED` |
| `Connection is not available, request timed out` | A connection is never returned, or work outside `Database` uses the pool | try-with-resources; only use `run` and `transaction` |
| `Too many connections` | Sum of all pools above `max_connections` | Smaller pools |
| `Data truncation: Data too long for column 'player'` | UUID text written to `BINARY(16)` | `Uuids.toBytes` |
| `IllegalPluginAccessException` on shutdown | `runTask` from a callback after disable | Check `isEnabled()` first (see `showBalance`) |
| Plugin disabled: "Database schema … is newer than this plugin" | Another server already runs a newer version | Update the plugin on this server |
