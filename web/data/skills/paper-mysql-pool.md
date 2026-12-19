---
id: paper-mysql-pool
title: Paper MySQL Pool
titleZh: Paper MySQL 連線池
description: "MySQL and MariaDB connection pool with HikariCP: CompletableFuture queries, transactions retried after deadlocks, migrations that are safe when several servers start at once, and a cross-server player data lock. Run against MySQL 8.4 and MariaDB 11.4."
descriptionZh: "HikariCP 的 MySQL／MariaDB 連線池：CompletableFuture 查詢、死結自動重試的交易、多台伺服器同時啟動也安全的遷移，以及跨伺服器玩家資料鎖。已對 MySQL 8.4 與 MariaDB 11.4 實際執行。"
version: "1.0.0"
status: active
category: paper-data
categoryLabel: Paper 資料
categoryLabelEn: Paper Data
tags: [paper-api, mysql, mariadb, hikaricp, cross-server]
triggerKeywords:
  - "MySQL"
  - "MariaDB"
  - "HikariCP"
  - "連線池"
  - "connection pool"
  - "跨服資料"
  - "cross-server data"
  - "玩家資料同步"
  - "No suitable driver"
  - "Communications link failure"
updatedAt: "2026-12-19"
githubPath: Skills/paper/paper-mysql-pool/SKILL.md
featured: false
---

# Paper MySQL Pool

## 目的

讓多台 Minecraft 伺服器透過同一個 MySQL 或 MariaDB 共用資料。只有一台伺服器時用 `paper-sqlite-repository`，不必架設也更快。

| 問題 | 做法 |
|------|------|
| `No suitable driver` | 設定 `driverClassName`；`DriverManager` 看不到其他類別載入器的驅動程式 |
| 資料庫慢時伺服器卡住 | 查詢一律回傳 `CompletableFuture`，只有啟動時可以等待 |
| 兩台伺服器都讀到 100、都寫回 90 | 由資料庫計算：`balance = balance - ?` 並在 `WHERE` 檢查 |
| `Deadlock found when trying to get lock` | 依固定順序鎖定，`transaction` 遇到鎖衝突自動重跑 |
| 兩台伺服器同時建表 | 遷移在具名的資料庫鎖內執行 |
| 玩家換伺服器比存檔快 | 資料庫內的登入鎖（範例 1） |

---

## 平台需求

- Paper 1.21.11 / 26.3：同一份原始碼，兩版皆經編譯驗證；CI 以 26.3＋MySQL 8.4、1.21.11＋MariaDB 11.4 實際執行
- MySQL 8.0.1 以上或 MariaDB 10.6 以上
- `libraries:` 只需要 `com.zaxxer:HikariCP:7.1.0`；MySQL 驅動程式由 Paper 內附，另外指定的版本不會被使用

---

## 產生的代碼

| 檔案 | 職責 |
|------|------|
| `DatabaseConfig.java` | 驗證過的設定，不會印出密碼 |
| `Database.java` | 連線池、執行緒、交易、關閉 |
| `Migrations.java` | 在資料庫鎖內執行的遷移 |
| `Uuids.java` | UUID 與 `BINARY(16)` 互轉 |
| `CoinRepository.java` | 餘額、存提款、轉帳 |
| `CoinsPlugin.java` | 組裝與 `/coins` |

### 檢查並扣款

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

## 規則

- 絕不先讀出餘額、在 Java 計算再寫回
- `transaction` 的函式可能執行多次，裡面不可發訊息或給物品
- MySQL 的 DDL 會立刻提交，每個遷移步驟只放一個語句
- 兩台伺服器要比較的時間一律用資料庫時鐘 `NOW(3)`
- 密碼可由環境變數提供；資料庫帳號只給這個資料庫的權限

---

## 執行緒安全

- 查詢函式與 future 的回呼在資料庫執行緒執行，碰 Bukkit API 前先 `runTask`
- 主執行緒不可 `join()`，只有 `onEnable`、`onDisable` 例外
- 也不可在查詢函式內等待另一個查詢，執行緒會全部卡住
