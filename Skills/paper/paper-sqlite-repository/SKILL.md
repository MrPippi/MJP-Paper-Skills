---
name: paper-sqlite-repository
description: "Paper 插件的 SQLite 持久化：單一連線（WAL、busy_timeout、foreign_keys）、PRAGMA user_version 遷移、Repository 介面與 PreparedStatement 實作、單一寫入執行緒的 write-behind、onDisable 同步落盤 / SQLite persistence for Paper plugins with versioned migrations, a Bukkit-free repository, and a single-writer write-behind flusher"
---

# Paper SQLite Repository

## Skill Name

`paper-sqlite-repository`

## Purpose

A small, reliable SQLite persistence skeleton for Paper plugins:

- **One connection, one writer thread**: SQLite allows only one writer at a time, so instead of a connection pool, use a single connection with WAL and `busy_timeout`.
- **Versioned migrations**: `PRAGMA user_version` records the number of applied steps; steps may only be appended, and published steps must never be reordered or modified.
- **Bukkit-free Repository interface**: domain types use only JDK types and the implementation uses only `PreparedStatement`, so it can be unit-tested directly with `jdbc:sqlite::memory:` without MockBukkit.
- **write-behind**: the main thread only changes memory and marks entries dirty; a single thread writes them in batches. The scheduler is already shut down during `onDisable`, so the final flush must be synchronous.

The example domain of this skill is the player home. For data shared by several servers use `paper-mysql-pool`; for item stacks see `paper-item-storage`.

## Paper Version Requirements

- Paper 1.21.11 / 26.3(uses only the Bukkit scheduler and JDBC; identical on both versions)
- Pure Paper API; Paperweight is not needed
- The `org.xerial:sqlite-jdbc` driver contains a JNI native library: **do not shade/relocate it**; let the server download it through `libraries:` in `plugin.yml`
- **Spigot**: Core portable — JDBC and the Bukkit scheduler only; replace Adventure messages

## Triggers

- "SQLite", "資料庫", "持久化", "persistence", "repository"
- "schema 遷移", "migration", "user_version", "資料表升級"
- "write-behind", "非同步存檔", "寫入執行緒", "onDisable 存檔"
- "sqlite-jdbc", "WAL", "SQLITE_BUSY", "database is locked"

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `base_package` | `com.example.homes` | Plugin root package |
| `domain_type` | `Home` | Domain type (record, JDK types only) |
| `table` | `homes` | Table name |
| `db_file` | `homes.db` | File name under `getDataFolder()` |
| `write_mode` | `write-behind` / `write-through` | Write strategy; use write-behind for high-frequency updates |

## Outputs

- `DataAccessException.java` — unchecked exception for data access
- `SqliteDatabase.java` — open/close of the single connection, and pragmas
- `SchemaMigrations.java` — step-by-step migration driven by `user_version`, one transaction per step
- `HomeSchema.java` — this plugin's ordered migration steps
- `Home.java` / `HomeRepository.java` — domain type and interface (no Bukkit)
- `SqliteHomeRepository.java` — `PreparedStatement` implementation
- `HomeFlusher.java` — dirty map + single writer thread
- `HomeService.java` — async reads, results returned to the main thread
- `HomesPlugin.java` — lifecycle wiring and synchronous flush in `onDisable`

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). The driver is `compileOnly` only and is not bundled:

```groovy
dependencies {
    compileOnly 'io.papermc.paper:paper-api:26.3.build.277-stable'
    compileOnly 'org.xerial:sqlite-jdbc:3.55.0.0'
    testImplementation 'org.xerial:sqlite-jdbc:3.55.0.0'
    testImplementation platform('org.junit:junit-bom:6.1.3')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}
test { useJUnitPlatform() }
```

`plugin.yml` (`libraries:` is supported only in `plugin.yml`; with `paper-plugin.yml` use a `PluginLoader` instead):

```yaml
name: Homes
main: com.example.homes.HomesPlugin
api-version: '26.3'
libraries:
  - org.xerial:sqlite-jdbc:3.55.0.0
```

## Code Template

The full source lives in [`template.md`](template.md) (about 700 lines, compiled against Paper 1.21.11 and 26.3 in CI). **Read `template.md` before writing any code for this skill**, and copy from it instead of rebuilding the classes from the table below.

| File | Role |
|------|------|
| `DataAccessException.java` | Unchecked wrapper for `SQLException` |
| `SqliteDatabase.java` | Lifecycle of the single connection: open, hand out, close |
| `SchemaMigrations.java` | Ordered migrations tracked with `PRAGMA user_version` |
| `HomeSchema.java` | The migration list of this plugin |
| `Home.java` | Immutable domain record |
| `HomeRepository.java` | Repository interface, including the one-transaction `applyChanges` |
| `SqliteHomeRepository.java` | SQL implementation |
| `HomeFlusher.java` | Write-behind: dirty map, one writer thread, one transaction per flush |
| `HomeService.java` | Async reads that return to the main thread; writes go to `HomeFlusher` |
| `HomesPlugin.java` | Wiring; flushes, then closes the database in `onDisable` |

## Recommended Directory Structure

```
src/main/java/com/example/homes/
├── HomesPlugin.java
├── HomeService.java
├── domain/                      <- no Bukkit, directly unit-testable
│   ├── Home.java
│   └── HomeRepository.java
└── persistence/
    ├── DataAccessException.java
    ├── SqliteDatabase.java
    ├── SchemaMigrations.java
    ├── HomeSchema.java
    ├── SqliteHomeRepository.java
    └── HomeFlusher.java
src/test/java/com/example/homes/persistence/
└── SqliteHomeRepositoryTest.java   <- jdbc:sqlite::memory:, see examples.md
```

## Thread Safety

- **The main thread never touches JDBC**: reads use `runTaskAsynchronously`, and results are scheduled back with `runTask` before touching Bukkit objects
- **Single writer thread**: all writes go through `HomeFlusher`'s single-thread executor; Repository methods are `synchronized` to protect the one shared connection
- **The dirty map stores the latest intent**: repeated changes to the same key write only the last one; draining uses `remove(key, value)`, so it never overwrites a newer value that arrived during the write
- **One transaction per drain**: `HomeFlusher.drain` hands the whole snapshot to `HomeRepository.applyChanges`, so a flush costs one commit instead of one per row; if the batch fails it is rolled back and written row by row
- **`onDisable` cannot schedule tasks**: the scheduler is already shut down; `close()` stops the executor, waits, then drains synchronously, and only then calls `database.close()`
- The Repository and Flusher hold no Bukkit objects (`Player`, `Location`, `World`); they pass only plain data such as UUIDs and world names
- See [`references/paper-threading.md`](references/paper-threading.md)

## Fallback

| Error | Cause | Solution |
|------|------|------|
| `No suitable driver` / `ClassNotFoundException: org.sqlite.JDBC` | `libraries:` not declared, or `paper-plugin.yml` is used | Add `libraries:` to `plugin.yml`; with `paper-plugin.yml` use a `PluginLoader` |
| `UnsatisfiedLinkError` / native library not found | sqlite-jdbc was shaded/relocated into the jar | Do not bundle it; use `compileOnly` + `libraries:` |
| `SQLITE_BUSY: database is locked` | Multiple connections write at once, or busy_timeout is too short | Use only one connection and a single writer thread; keep `busy_timeout` |
| Foreign key constraints are not enforced | `foreign_keys` is off by default and set per connection | `open()` runs `PRAGMA foreign_keys=ON` every time |
| Migration fails halfway and the database state is unclear | Steps are not wrapped in a transaction | One transaction per step; update `user_version` inside the same transaction |
| Old player data has the wrong format after an upgrade | A published migration step was modified | Always add new steps; never edit old ones |
| Data from the last few seconds is lost after shutdown | Tasks were scheduled in `onDisable`, when the scheduler is already shut down | `close()` drains synchronously, then close the database |
| `Database is closed` appears after shutdown | A delayed async task ran after `close()` | Always obtain the connection via `database.connection()`; catch and log `DataAccessException` inside tasks |
| Unit tests need a server | The Repository depends on Bukkit types | Use only JDK types in domain types and test with `jdbc:sqlite::memory:` |
