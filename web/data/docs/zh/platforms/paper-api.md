# Paper API Platform / Paper API 平台

`Skills/paper/` 底下的技能只使用 **Paper API**（`paper-api` compileOnly），不需要 Paperweight，也不碰 `net.minecraft` / `org.bukkit.craftbukkit`。
需要 NMS 時改用 `Skills/nms/` 的技能與 [`Skills/paper-nms/PLATFORM.md`](../paper-nms/PLATFORM.md)。

- **MC 版本**：**1.21.11** 與 **26.3**（兩版皆經編譯驗證；範本預設 26.3，差異以 `// @1.21.11:` 行尾標註；只適用單一版本的區塊以 `// @only <版本>` 開頭）
- **Java**：1.21.11 → 21；26.3 → 25
- **建置工具**：建議 Gradle 9.7.1+（Groovy DSL 範例；Kotlin DSL 寫法相同；已驗證 9.8.1，與 paper-nms 平台同一基準）
- **Javadoc**：https://jd.papermc.io/paper/26.3/ ・ https://jd.papermc.io/paper/1.21.11/

---

## 1. `build.gradle` 範本

```groovy
plugins {
    id 'java'
    id 'com.gradleup.shadow' version '9.6.1' // 只有需要打包第三方函式庫時才需要
}

group = 'com.example'
version = '1.0.0'

repositories {
    mavenCentral()
    maven { url = 'https://repo.papermc.io/repository/maven-public/' }
    // 以下依實際使用的軟依賴加入
    maven { url = 'https://jitpack.io' }                                  // VaultAPI
    maven { url = 'https://repo.extendedclip.com/releases/' }             // PlaceholderAPI
    maven { url = 'https://repo.codemc.io/repository/maven-releases/' }   // PacketEvents
}

dependencies {
    compileOnly 'io.papermc.paper:paper-api:26.3.build.277-stable' // 1.21.11：'1.21.11-R0.1-SNAPSHOT'

    // 軟依賴（伺服器上由對應插件提供，不可打包進 jar）
    compileOnly 'com.github.MilkBowl:VaultAPI:1.7.1'
    compileOnly 'me.clip:placeholderapi:2.12.3'
    compileOnly 'com.github.retrooper:packetevents-spigot:2.15.1'
    compileOnly 'net.dmulloy2:ProtocolLib:5.4.0'

    // SQLite：含 JNI 原生函式庫，不要 shade；改在 plugin.yml 的 libraries: 由伺服器下載
    compileOnly 'org.xerial:sqlite-jdbc:3.55.0.0'

    // MySQL／MariaDB 連線池，同樣用 libraries:。MySQL 驅動程式由 Paper 內附
    compileOnly 'com.zaxxer:HikariCP:7.1.0'
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25) // 1.21.11：21
}

tasks.withType(JavaCompile).configureEach {
    options.encoding = 'UTF-8'
    options.release.set(25) // 1.21.11：21
}
```

| 項目 | 26.3（預設） | 1.21.11 |
|------|-------------|---------|
| `paper-api` 版本 | `26.3.build.277-stable` | `1.21.11-R0.1-SNAPSHOT` |
| Java toolchain / `options.release` | `25` | `21` |
| `plugin.yml` / `paper-plugin.yml` 的 `api-version` | `'26.3'` | `'1.21.11'` |

> 軟依賴版本是本庫在兩個目標版本上編譯驗證的版本；請對伺服器實際安裝的版本（或更舊的版本）編譯。ProtocolLib 自 5.4.0 起改以 `net.dmulloy2` 發佈在 Maven Central，舊的 `com.comphenix.protocol` 不再有新版，但 Java 套件名稱不變。

---

## 2. `plugin.yml` 範本（一般插件）

```yaml
name: Example
version: '${version}'
main: com.example.ExamplePlugin
api-version: '26.3'
softdepend: [Vault, PlaceholderAPI, packetevents]
libraries:
  - org.xerial:sqlite-jdbc:3.55.0.0
commands:
  example:
    description: Example command
    permission: example.use
permissions:
  example.use:
    default: true
```

- 需要 Paper bootstrap（例如在 registry 階段註冊 Dialog）時改用 `paper-plugin.yml` + `PluginBootstrap`，見 `paper-dialog-ui`。
- 軟依賴一律宣告在 `softdepend`，程式中以 `getPlugin(name) != null` 判斷，見 `paper-softdepend-hook`。

---

## 3. 共通規範

| 規範 | 說明 |
|------|------|
| 執行緒 | Bukkit API 只在主執行緒；IO／JDBC／HTTP 一律非同步；回到主執行緒後重新驗證狀態。詳見 [`_shared/paper-threading.md`](../_shared/paper-threading.md) |
| 訊息 | Adventure / MiniMessage；不要用 `ChatColor` 或 `§` |
| 設定 | 啟動時解析成不可變物件；reload 時建立新物件再原子替換，見 `paper-config-lang` |
| 跨插件 | 只透過 ServicesManager 發布的介面互通，見 `paper-service-api` |
| 軟依賴 | Hook／Bridge 分離，避免 class 載入失敗，見 `paper-softdepend-hook` |
| 專案規範優先 | 產生程式碼前先讀目標專案的 `CLAUDE.md` / `docs/` 規範（命名、分層、測試方式），範本與專案規範衝突時以專案為準 |

---

## 3a. Spigot 相容性

範本以 Paper 為目標。Spigot-API 26.3 只有 `org.bukkit` 與 `org.spigotmc` 兩個套件（已對照 `hub.spigotmc.org/javadocs/spigot/`），其餘在 Spigot 上都不存在：

| 僅 Paper 的 API | 使用的技能 |
|------|------|
| Adventure / MiniMessage（`net.kyori.*`）— Spigot 沒有內建 Adventure | 幾乎所有技能（訊息） |
| `io.papermc.paper.*`（Dialog、Brigadier `Commands`、lifecycle、registry 事件、資料元件、`AsyncChatEvent`、`ChatRenderer`、世界邊界事件、`Tick`） | `paper-dialog-ui`、`paper-chat-renderer`、`paper-brigadier-command`、`paper-chest-gui`、`paper-client-side-effects`、`paper-discord-bridge`、`paper-registry-events`、`paper-data-components` |
| `Entity#teleportAsync`、`World#getChunkAtAsync`、`ItemStack#editMeta`、`Bukkit#getMinecraftVersion`、`PlayerKickEvent.Cause`、`org.bukkit.GameRules` | `paper-safe-teleport`、`paper-disposable-world`、`paper-combat-tag`、`paper-chest-gui`、`paper-packetevents-filter` |

每個 `SKILL.md` 的版本段落用三種等級標明 Spigot 狀態：

- **僅 Paper**：核心依賴 Paper API。
- **核心可移植**：替換 Adventure 訊息與列出的 Paper 呼叫後，邏輯可在 Spigot 運作。
- **Spigot 可用**：範本沒有使用 Paper API。

Paper 自 2024-12-13 硬分叉後不再引入新的 Spigot API，因此 Spigot 之後新增的 API（例如 `ImbueRecipe`、`DyeRecipe`）在 Paper 上可能不存在，反之亦然。

---

## 3b. Folia

範本以 Paper 的單一主執行緒為準。`paper-folia-scheduler` 與 `paper-display-entities` 另外在 Folia 伺服器上檢查過。其他技能只要會排程，或改動別的區域的世界與實體，就要先依 `paper-folia-scheduler` 修改；在那之前不要設定 `folia-supported: true`。

---

## 4. 技能清單

| 技能 | 類別 | 用途 |
|------|------|------|
| `paper-dialog-ui` | paper-ui | Paper Dialog API 介面 |
| `paper-chest-gui` | paper-ui | InventoryHolder 箱子 GUI |
| `paper-menu-type-gui` | paper-ui | 以 MenuType 開啟可攜式原版介面 |
| `paper-sqlite-repository` | paper-data | SQLite Repository + schema 遷移 + 單一寫入執行緒 |
| `paper-mysql-pool` | paper-data | MySQL／MariaDB 的 HikariCP 連線池、交易、遷移、跨服鎖 |
| `paper-config-lang` | paper-data | 不可變設定物件 + MiniMessage 語言檔 |
| `paper-datapack-bundling` | paper-data | 插件 jar 內附資料包 |
| `paper-item-storage` | paper-data | 物品位元組存資料庫、個人倉庫、背包，不遺失不複製 |
| `paper-temporary-inventory` | paper-data | Kit 編輯器、競技場發裝：暫時換掉背包，斷線、死亡、當機後歸還真實物品 |
| `paper-service-api` | paper-integration | ServicesManager 跨插件 API |
| `paper-softdepend-hook` | paper-integration | 軟依賴 Hook／Bridge + PlaceholderAPI expansion |
| `paper-embedded-http` | paper-integration | 內嵌 HTTP API（JDK HttpServer） |
| `paper-discord-bridge` | paper-integration | 只用 JDK 的 Discord 雙向聊天橋接 |
| `paper-packetevents-filter` | paper-network | PacketEvents／ProtocolLib 封包過濾 |
| `paper-client-side-effects` | paper-network | 只對單一玩家顯示的效果（虛擬世界邊界、時間、天氣、隱藏玩家） |
| `paper-combat-tag` | paper-gameplay | PvP 戰鬥標記 |
| `paper-safe-teleport` | paper-gameplay | 安全落點搜尋與非同步傳送（RTP） |
| `paper-economy-ledger` | paper-gameplay | 多幣別帳本 + Vault 提供者 |
| `paper-registry-events` | paper-gameplay | bootstrap 新增自訂附魔／傷害類型、修改原版項目與標籤 |
| `paper-data-components` | paper-gameplay | Data Component API：食物、武器、滑翔、提示框、PDC 識別 |
| `paper-custom-recipes` | paper-gameplay | 合成、轉換與釀造配方 |
| `paper-brigadier-command` | paper-command | Brigadier 指令（LifecycleEvents.COMMANDS） |
| `paper-disposable-world` | paper-world | 拋棄式世界／競技場重置 |
| `paper-world-clock` | paper-world | 每個世界的時鐘控制（僅 26.3） |
| `paper-folia-scheduler` | paper-threading | Paper 與 Folia 共用排程：區域、實體、全域、非同步排程器 |
| `paper-display-entities` | paper-display | TextDisplay／ItemDisplay 全息字與動畫，保證只有一份 |
| `paper-scoreboard` | paper-display | 每位玩家獨立的側邊欄、名牌前綴、Tab 排序，只送有變的行 |
| `paper-chat-renderer` | paper-chat | AsyncChatEvent 與 ChatRenderer 聊天格式：頻道、忽略名單、禁言、玩家顏色標籤限制 |
| `paper-resource-pack` | paper-network | 設定階段送出並在進入世界前載入的資源包、固定 UUID、強制資源包 |
| `paper-proxy-messaging` | paper-integration | BungeeCord／Velocity plugin messaging：傳送、人數、伺服器清單、轉發與逾時 |
| `paper-custom-advancements` | paper-gameplay | 內附資料包的自訂進度，由 Java 授予，兩版同一份 JSON |
| `paper-mob-goals` | paper-gameplay | Mob Goal API：重啟後補回、停用時移除的自訂 AI |
| `paper-mockbukkit-testing` | paper-testing | JUnit＋MockBukkit 測試：載入插件、指令、GUI 點擊、tick，防止測試被跳過 |
