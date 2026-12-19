# Paper MySQL Pool

## Purpose

Share data between several Minecraft servers through one MySQL or MariaDB database. With a single server use `paper-sqlite-repository`: nothing to set up, and faster.

| Problem | Approach |
|------|------|
| `No suitable driver` | `driverClassName` is set; `DriverManager` does not see drivers of other class loaders |
| The server freezes when the database is slow | Queries return a `CompletableFuture`; waiting is allowed at startup only |
| Two servers read 100, both write 90 | The database calculates: `balance = balance - ?`, checked in the `WHERE` |
| `Deadlock found when trying to get lock` | Locks in a fixed order; `transaction` runs again after a lock conflict |
| Two servers create the tables at once | Migrations run under a named database lock |
| Players switch servers faster than their data is saved | A login lock in the database (example 1) |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: one source, compile-verified on both; CI runs 26.3 with MySQL 8.4 and 1.21.11 with MariaDB 11.4
- MySQL 8.0.1+ or MariaDB 10.6+
- `libraries:` needs only `com.zaxxer:HikariCP:7.1.0`. The MySQL driver ships with Paper, and another version listed there is not used

---

## Generated Code

| File | Role |
|------|------|
| `DatabaseConfig.java` | Validated settings; never prints the password |
| `Database.java` | Pool, threads, transactions, shutdown |
| `Migrations.java` | Schema steps under a database lock |
| `Uuids.java` | UUID to `BINARY(16)` and back |
| `CoinRepository.java` | Balance, deposit, withdraw, transfer |
| `CoinsPlugin.java` | Wiring and `/coins` |

### Check and withdraw

```java
try (PreparedStatement statement = connection.prepareStatement(
        "UPDATE coins SET balance = balance - ? WHERE player = ? AND balance >= ?")) {
    statement.setLong(1, amount);
    statement.setBytes(2, Uuids.toBytes(player));
    statement.setLong(3, amount);
    return statement.executeUpdate() == 1;
}
```

---

## Rules

- Never read a balance, calculate in Java and write it back
- The function passed to `transaction` may run more than once: no messages or items inside it
- MySQL commits DDL at once, so each migration step is a single statement
- Use the database clock `NOW(3)` for times that two servers compare
- The password can come from an environment variable; give the database user rights on this database only

---

## Thread Safety

- Query functions and future callbacks run on a database thread; switch with `runTask` before using the Bukkit API
- Never `join()` on the main thread, except in `onEnable` and `onDisable`
- Never wait for another query inside a query function: all threads could end up waiting
