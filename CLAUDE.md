# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

---

## What is This Repository

MJP Skills（Minecraft Java Plugin Skills）是一套 Paper 插件開發的 Agent Skills 集合（開放的 `SKILL.md` 格式；目標使用者是任何 AI 編碼工具：Claude Code、OpenAI Codex、Cursor、GitHub Copilot、Gemini CLI 等，不限 Claude），分兩個平台：

> 專案原名 MJP-Claude-Skills，2026-10-09 改為 MJP-Paper-Skills，2026-12-24 改為 MJP-Skills。給人看的名稱寫 **MJP Skills**（MJP = Minecraft Java Plugin）；`MJP-Skills` 用在 repo 名稱、網址與安裝指令。撰寫 README、網站文案時不要假設讀者使用 Claude Code；`.claude/skills/` 只是現成可複製的 Skills 資料夾。

- **NMS 技能**（`Skills/nms/`）：Paper NMS（net.minecraft.server）底層開發，需 Paperweight userdev
- **Paper API 技能**（`Skills/paper/`）：純 Paper API（`paper-api` compileOnly），涵蓋 Dialog、SQLite、跨插件 API、軟依賴、封包過濾等插件集常見模式

目標 MC 版本：**1.21.11** 與 **26.3**（兩版皆編譯驗證；範本預設 26.3，差異以 `// @1.21.11:` 標註）
目標命名：**Mojang 官方名稱**（Minecraft 26.1 起不再混淆；透過 Paperweight userdev）
執行時目錄：**`.claude/skills/`**（Claude Code 專用）
規範來源：**`Skills/`**（authoritative source，與 `.claude/skills/` 內容相同）

Web app（`web/`）保留供文件瀏覽；`web/data/skills/` 含全部 49 個技能頁面。

### Repository Layout

```
MJP-Skills/
├── CLAUDE.md                            ← 本檔（Claude Code 入口）
├── README.md                            ← 英文 README（翻譯來源）
├── README.{zh-TW,zh-CN,ja,ko,es,pt-BR,ru}.md ← 多語 README（修改 README.md 時同步更新）
├── CHANGELOG.md
├── .github/workflows/
│   ├── nextjs.yml                       ← main push：tsc + test + build + 部署 GitHub Pages
│   ├── ci.yml                           ← PR：tsc + test + build（不部署）
│   ├── skills-compile.yml               ← 範本對 26.3／1.21.11 編譯＋片段 import 檢查＋MockBukkit 測試（改到 Skills/、verify/、docs/paper-nms/ 時）
│   ├── skills-canary.yml                ← 每週一：有更新的 Paper dev bundle（新 build 或下一版 beta）時先編譯一次，不擋 PR
│   ├── skills-eval.yml                  ← 手動觸發：跑 eval/ 評測（使用 Claude 訂閱額度）
│   └── skills-runtime.yml               ← 在真的 Paper（部分情境另跑 Folia）伺服器上跑 verify/runtime/ 的情境（改到涵蓋的技能時、每週一），不擋 PR
├── .claude/
│   └── skills/                          ← Claude Code 執行時（49 個技能，與 Skills/ 同步）
│       ├── skills-registry.yml          ← 與 Skills/ 相同
│       ├── _shared/
│       ├── nms/
│       └── paper/
├── Skills/                              ← Canonical source
│   ├── skills-registry.yml              ← v7.13.0，49 個技能（paper-nms + paper-api）
│   ├── _shared/
│   │   ├── nms-threading.md
│   │   ├── nms-obfuscation.md
│   │   └── paper-threading.md           ← Paper API 執行緒規則
│   ├── paper-nms/
│   │   └── PLATFORM.md                  ← Paperweight + Mojang 建置設定（NMS 技能）
│   ├── paper-api/
│   │   └── PLATFORM.md                  ← paper-api compileOnly 建置設定（Paper API 技能）
│   ├── nms/                             ← NMS 技能（每個含 SKILL.md + examples.md + references/）
│   └── paper/                           ← Paper API 技能（每個含 SKILL.md + examples.md + references/；長範本另有 template.md）
├── scripts/
│   ├── sync-skill-references.mjs        ← 產生各技能 references/（PLATFORM.md、_shared 副本）
│   ├── extract-skill-java.mjs           ← 抽出完整 Java 範本（套用 @1.21.11／@only、依 mc_versions 跳過）供 verify/ 編譯，並列出片段 import
│   ├── sync-catalog.mjs                 ← 依 registry 改寫各處技能數量／版本；--check 檢查網站頁、README 目錄、Skills Index
│   ├── canary-bundle.mjs                ← 找出 Paper 最新 dev bundle（skills-canary.yml 用）
│   ├── runtime-check.mjs                ← 下載 Paper／Folia 伺服器、跑 verify/runtime/ 情境並判讀結果（需 --accept-eula）
│   ├── eval-generate.mjs                ← 評測第 1 步：讓 AI 在有／無技能下各寫一次 eval/tasks/ 的題目
│   ├── eval-score.mjs                   ← 評測第 2 步：編譯、靜態檢查、實機檢查並產生報告
│   └── lib/                             ← registry.mjs（不依賴 YAML 套件的 registry 讀取）、paper-server.mjs（下載與啟動伺服器）、probe-log.mjs（判讀探測結果）、eval.mjs（評測題目與評分）
├── verify/                              ← Gradle 專案：對指定版本 dev bundle 編譯抽出的範本
│   ├── eval/                            ← 評測插件與檢查插件的建置（eval.gradle）
│   ├── mockbukkit/                      ← MockBukkit 測試用的資源（<技能 ID>/plugin.yml）
│   └── runtime/                         ← 實機檢查：scenarios.json（情境）、probe/（Probe 基底類別）、support/（共用測試工具，client/ 為沒有網路的線上玩家 TestClient）、plugins/<名稱>/（探測插件與描述檔）
├── eval/                                ← 技能效果評測：README.md（方法）、RESULTS.md（結果）、tasks/（題目與檢查）、workspace/（給 AI 的空白專案）
├── docs/
│   └── paper-nms/                       ← NMS API 速查表（深度參考資料）
│       ├── packets.md                   ← Clientbound/Serverbound 封包目錄
│       ├── entities.md                  ← 實體類層次、Goal 系統、Attribute 常數
│       ├── network.md                   ← Netty pipeline 結構與執行緒模型
│       └── bukkit-nms-bridge.md         ← Bukkit ↔ NMS 橋接轉換表
└── web/                                 ← Next.js 文件站
    └── data/skills/                     ← 49 個技能 .md（已完整）
```

---

## How to Use This Skills Library

當使用者要求產生插件代碼時，一律遵循：

1. **檢查 `.claude/skills/skills-registry.yml`** — 找出 `trigger_keywords` 匹配請求的技能，並看其 `platform`（`paper-nms` 或 `paper-api`）
2. **讀取對應的 `SKILL.md`** — `.claude/skills/nms/<id>/SKILL.md` 或 `.claude/skills/paper/<id>/SKILL.md`；同目錄有 `template.md` 時，產生程式碼前必須一併讀取（完整範本在那裡）
3. **查看 `examples.md`** — 理解多種使用情境（同目錄）
4. **讀取平台設定** — NMS 技能讀 `Skills/paper-nms/PLATFORM.md`；Paper API 技能讀 `Skills/paper-api/PLATFORM.md`
5. **閱讀執行緒規則** — NMS：`Skills/_shared/nms-threading.md`、`nms-obfuscation.md`；Paper API：`Skills/_shared/paper-threading.md`
6. **專案規範優先** — 目標專案（例如 BlockoSMP、Bydsmp）有自己的 `CLAUDE.md`、`docs/`、`.claude/rules/` 時，範本與其衝突一律以專案規範為準
7. **深度 API 查詢**：若 SKILL.md 範本無法涵蓋需求，查閱 `docs/paper-nms/`：
   - `docs/paper-nms/packets.md` — 封包類名與建構子簽名
   - `docs/paper-nms/entities.md` — 實體 AI、Goal 系統、Attribute 常數
   - `docs/paper-nms/network.md` — Netty pipeline 與執行緒模型
   - `docs/paper-nms/bukkit-nms-bridge.md` — CraftXxx 橋接轉換

**絕對不要** 憑記憶產生 NMS 代碼 — 一律先讀取相關 `SKILL.md`、`PLATFORM.md` 與 `docs/paper-nms/`。

---

## Platform Reference

| 項目 | 內容 |
|------|------|
| MC 版本 | 1.21.11、26.3 |
| Paper Dev Bundle | `26.3.build.277-stable`（預設）、`1.21.11-R0.1-SNAPSHOT` |
| Paperweight | `io.papermc.paperweight.userdev` 2.0.0-beta.24+ |
| 命名 | Mojang 官方名稱（26.1 起原版不再混淆；Paper runtime 直接使用） |
| Java | 25（26.3）／21（1.21.11） |
| 建置工具 | Gradle 9.7.1+（Groovy DSL；paperweight userdev 2.0.0-beta.24 需求，9.8.1 已驗證） |
| Javadoc | https://jd.papermc.io/paper/26.3/ 、 https://jd.papermc.io/paper/1.21.11/ |
| 平台檔案 | `Skills/paper-nms/PLATFORM.md` |

---

## Skills Index

所有技能以 `Skills/skills-registry.yml`（v7.13.0）為準（共 49 個：NMS 16 個、Paper API 33 個）。✅ = 已同步至 `.claude/skills/`。

**NMS 技能**（`platform: paper-nms`，`Skills/nms/`）

| Skill ID | Category | Purpose | 狀態 |
|----------|----------|---------|------|
| `nms-packet-sender` | nms-packet | 發送自定義 Clientbound 封包 | ✅ |
| `nms-packet-interceptor` | nms-packet | Netty pipeline 封包攔截與修改 | ✅ |
| `nms-custom-entity` | nms-entity | 自定義 NMS 實體 + PathfinderGoal AI | ✅ |
| `nms-reflection-bridge` | nms-bridge | 無 Paperweight 依賴的反射式 NMS 存取 | ✅ |
| `nms-version-adapter` | nms-bridge | 多版本 NMS 相容的 Adapter 模式 | ✅ |
| `nms-nbt-manipulation` | nms-data | CompoundTag 讀寫物品/實體/方塊實體 NBT | ✅ |
| `nms-custom-menu` | nms-ui | AbstractContainerMenu 自定義容器 GUI | ✅ |
| `nms-scoreboard` | nms-display | NMS Scoreboard/Objective/Team 計分板 | ✅ |
| `nms-player-profile` | nms-player | GameProfile skin 注入（NPC 外觀） | ✅ |
| `nms-particle-effect` | nms-world | ClientboundLevelParticlesPacket 粒子效果 | ✅ |
| `nms-attribute-modifier` | nms-entity | AttributeMap/AttributeModifier 動態屬性 | ✅ |
| `nms-block-entity` | nms-world | 以原版方塊實體子類別實作自定義 BlockEntity（PDC 資料、Tick、區塊載入後換回） | ✅ |
| `nms-data-component` | nms-data | DataComponentType 物品組件系統 | ✅ |
| `nms-chunk-access` | nms-world | LevelChunk 直接方塊/ChunkSection 存取 | ✅ |
| `nms-boss-event` | nms-display | ServerBossEvent Boss Bar 每人獨立控制 | ✅ |
| `nms-fake-player` | nms-player | 沒有客戶端的 NMS ServerPlayer 假玩家（機器人） | ✅ |

**Paper API 技能**（`platform: paper-api`，`Skills/paper/`）

| Skill ID | Category | Purpose | 狀態 |
|----------|----------|---------|------|
| `paper-dialog-ui` | paper-ui | Paper Dialog API 介面（回呼重新取得玩家、確認鈕在右） | ✅ |
| `paper-chest-gui` | paper-ui | InventoryHolder 箱子 GUI（分頁、點擊防護、onDisable 關閉） | ✅ |
| `paper-menu-type-gui` | paper-ui | MenuType 可攜式原版工作台、鐵砧、交易介面（方塊實體類介面的暫存陷阱） | ✅ |
| `paper-sqlite-repository` | paper-data | SQLite Repository、user_version 遷移、單一寫入執行緒 | ✅ |
| `paper-mysql-pool` | paper-data | HikariCP 連線池（MySQL／MariaDB）：死結重試、多伺服器安全遷移、跨服玩家資料鎖；CI 以真的資料庫執行 | ✅ |
| `paper-config-lang` | paper-data | 不可變設定物件、config-version、MiniMessage 語言檔 | ✅ |
| `paper-datapack-bundling` | paper-data | 插件 jar 內附資料包（DATAPACK_DISCOVERY、自動啟用、pack.mcmeta 版本範圍） | ✅ |
| `paper-item-storage` | paper-data | 物品序列化與個人倉庫／背包：共用介面防複製、存檔失敗重試、資料損壞時拒絕開啟 | ✅ |
| `paper-temporary-inventory` | paper-data | 暫時取走玩家背包並安全歸還（Kit 編輯器、競技場發裝）：真實物品存玩家 PDC、斷線／死亡／當機不遺失不複製 | ✅ |
| `paper-service-api` | paper-integration | ServicesManager 跨插件 API（只加不改、容忍版本落差） | ✅ |
| `paper-softdepend-hook` | paper-integration | 軟依賴 Hook／Bridge、Vault、PlaceholderAPI expansion | ✅ |
| `paper-embedded-http` | paper-integration | 內嵌 JDK HttpServer JSON API（127.0.0.1、限流、快照） | ✅ |
| `paper-discord-bridge` | paper-integration | 只用 JDK 的 Discord 雙向聊天橋接（webhook 送出、Gateway 收訊、不用 JDA／DiscordSRV） | ✅ |
| `paper-packetevents-filter` | paper-network | PacketEvents／ProtocolLib 封包過濾（Netty 執行緒、fail-open） | ✅ |
| `paper-client-side-effects` | paper-network | 只對單一玩家顯示的邊界／時間／天氣／隱藏玩家 | ✅ |
| `paper-combat-tag` | paper-gameplay | PvP 戰鬥標記（傷害歸屬、指令白名單、離線處理） | ✅ |
| `paper-safe-teleport` | paper-gameplay | 安全落點搜尋、RTP、非同步傳送與冷卻 | ✅ |
| `paper-economy-ledger` | paper-gameplay | 多幣別帳本、託管、Vault 提供者 | ✅ |
| `paper-registry-events` | paper-gameplay | bootstrap 以 RegistryEvents 新增自訂附魔／傷害類型、修改原版項目與標籤 | ✅ |
| `paper-data-components` | paper-gameplay | Paper Data Component API 物品元件（食物、武器、滑翔、提示框、PDC 識別） | ✅ |
| `paper-custom-recipes` | paper-gameplay | 合成／Transmute／釀造配方、批次同步、reload 後重新註冊 | ✅ |
| `paper-brigadier-command` | paper-command | Brigadier 指令（LifecycleEvents.COMMANDS、k/m/b 金額） | ✅ |
| `paper-disposable-world` | paper-world | 拋棄式世界與競技場重置 | ✅ |
| `paper-world-clock` | paper-world | 26.3 世界時鐘：每個世界暫停、流速、時間鎖定（僅 26.3） | ✅ |
| `paper-folia-scheduler` | paper-threading | Paper／Folia 共用排程：區域、實體（retired）、全域、非同步排程器，folia-supported、teleportAsync | ✅ |
| `paper-display-entities` | paper-display | Display 實體全息字與插值動畫：非持久化＋區塊載入重建、PDC 清除重複、單一玩家可見 | ✅ |
| `paper-scoreboard` | paper-display | 每位玩家獨立的側邊欄、名牌前綴、Tab 排序：固定行＋customName、只送有變的行、不搶其他插件的計分板 | ✅ |
| `paper-chat-renderer` | paper-chat | AsyncChatEvent＋ChatRenderer 聊天格式：每位觀看者渲染、頻道／忽略名單、禁言、玩家顏色標籤限制 | ✅ |
| `paper-resource-pack` | paper-network | 伺服器資源包：設定階段送出並等載入完成、固定 UUID 與 SHA-1、強制資源包自行中斷連線 | ✅ |
| `paper-proxy-messaging` | paper-integration | BungeeCord／Velocity plugin messaging：傳送、人數、伺服器清單、Forward，需線上玩家、逾時配對 | ✅ |
| `paper-custom-advancements` | paper-gameplay | 內附資料包的自訂進度：不帶條件的觸發、Java 授予、進度條，兩版同一份 JSON | ✅ |
| `paper-mob-goals` | paper-gameplay | Mob Goal API 自訂生物 AI：PDC 標記在重啟／跨世界後補回、停用時移除、Brain 生物清單 | ✅ |
| `paper-mockbukkit-testing` | paper-testing | JUnit＋MockBukkit 測試插件：載入、指令、GUI 點擊、tick、權限，未實作 API 不再靜默跳過；範例測試在 CI 實際執行 | ✅ |

---

## Workflow Rules

### 環境與版本

- **MC 版本**：1.21.11、26.3
- **建置工具**：Gradle（Groovy DSL）— 不用 Maven
- **Java**：25（26.3）／21（1.21.11）
- **Paperweight**：預設所有 NMS skill 使用 Paperweight userdev
- **描述檔**：預設 `paper-plugin.yml`（非 `plugin.yml`）以確保 NMS 載入順序
- **註解**：所有存取 NMS 的類別加 `@SuppressWarnings("UnstableApiUsage")`

### 執行緒規則（NMS 特有）

| 情境 | 執行緒 |
|------|-------|
| 實體建立、世界寫入、`snapTo()`、`addFreshEntity()` | **Main thread** |
| `ServerPlayer.connection.send(packet)` | Any thread（Netty 自動排入 write queue） |
| 封包內容建構（依賴實體/世界狀態） | **Main thread** |
| Netty `channelRead` / `write` 內部 | **Netty IO thread**（禁呼叫 Bukkit API） |
| 阻塞 IO / DB / HTTP | Async（`Bukkit.getScheduler().runTaskAsynchronously`） |

Netty → Main 執行緒切換範例：

```java
@Override
public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
    if (msg instanceof ServerboundChatPacket chat) {
        // Netty 執行緒
        Bukkit.getScheduler().runTask(plugin, () -> {
            // 主執行緒：可安全操作 Bukkit/NMS 世界
            player.sendMessage(Component.text("Received"));
        });
    }
    super.channelRead(ctx, msg);
}
```

詳見 `Skills/_shared/nms-threading.md`。

### 映射與混淆

- **一律使用 Mojang 官方名稱**（Paperweight dev bundle 提供）
- Minecraft 26.1 起原版不再混淆；Paper runtime 直接使用官方名稱，無需 remap
- Spigot 命名（混淆／reobf）的外掛在 26.x **無法執行**
- CraftBukkit 套件在 Paper 1.20.5+ 固定為 `org.bukkit.craftbukkit`（**不帶** `v1_21_R1` 版本號）；不想依賴 Paperweight 時用 `nms-reflection-bridge`（只適用執行期使用 Mojang 名稱的伺服器）
- 詳見 `Skills/_shared/nms-obfuscation.md`

### NMS 依賴宣告範本

```groovy
plugins {
    id 'java'
    id 'io.papermc.paperweight.userdev' version '2.0.0-beta.24'
}

dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}
```

---

## Skills Structure

### Registry

`Skills/skills-registry.yml` 與 `.claude/skills/skills-registry.yml` **兩個檔案內容必須相同**，包含：

- `skills` 陣列：所有技能條目（`id`, `version`, `status`, `platform`, `category`, `skill_file`, `examples_file`, `inputs`, `outputs`, `tags`, `trigger_keywords`）
- `platforms` 陣列：`paper-nms`、`paper-api` 平台定義。腳本與網站不寫死平台，改讀這裡的欄位（說明在該段開頭註解）：`label`、`skills_dir`、`category_prefix`、`targets`（第一個是預設版本）、`references`、`language`、`forbidden_imports`、`snippet_docs`、`skill_list`
- `shared` 陣列：指向 `_shared/` 下的共享參考文件

#### 新增平台

新平台（不限 Minecraft）只要：

1. 在 registry `platforms` 加一筆（兩份 registry 同步），建立 `Skills/<platform_file 所在資料夾>/PLATFORM.md` 與 `Skills/<skills_dir>/`
2. 在 `web/features/skills/lib/platform.ts` 的 `PLATFORMS` 加同一個平台（`tests/platform.test.ts` 檢查 id、label、skills_dir、category_prefix 與 registry 一致），補上圖示與文件頁
3. 依新增技能流程加技能；`sync-skill-references`、`sync-catalog`、技能數量會自動涵蓋新平台
4. 驗證：`language: java` 的平台由 `extract-skill-java.mjs` 與 `verify/`（Paper dev bundle classpath）編譯；其他語言或 classpath 需要新的抽取／編譯腳本，`scripts/lib/registry.mjs` 的 `readRegistry()` 提供平台與 `targets`
5. README 的平台小節標題用 `### <label>`、目錄樹用 `<skills_dir>/<skill-id>/`，數量才會自動改寫

### SKILL.md 結構

```markdown
---
name: nms-{skill-id}
description: "中英雙語描述（含 NMS Paperweight 要求）"
---

# Skill Title

## Skill Name
## Purpose
## NMS Version Requirements
## Triggers            ← 觸發關鍵字中英並列（唯一保留中文的內文）
## Inputs
## Outputs
## Build Setup
## Code Template
## Recommended Directory Structure
## Thread Safety
## Fallback
```

**長範本拆檔**：`SKILL.md` 目標 800 行以內。完整範本過長時，`## Code Template` 只留「先讀 `template.md`」的指示與檔案索引表（檔名、套件、職責），完整程式碼放同目錄的 `template.md`（不含 frontmatter，標題 `# <Skill Title> — Code Template`，每個檔案一個 `##` 段落）。`template.md` 與 `SKILL.md` 是同一個技能、同一組編譯；不可放進 `references/`（那是腳本產生的資料夾）。規則、陷阱說明等非檔案小節留在 `SKILL.md` 的索引表之後。已拆分：`paper-discord-bridge`、`paper-economy-ledger`、`paper-combat-tag`、`paper-disposable-world`、`paper-packetevents-filter`、`paper-softdepend-hook`、`paper-client-side-effects`、`paper-chest-gui`、`paper-safe-teleport`、`paper-embedded-http`、`paper-sqlite-repository`、`paper-item-storage`、`paper-mysql-pool`。

技能內文（SKILL.md、examples.md、`PLATFORM.md`、`_shared/`）一律英文，包含程式碼註解與字串；frontmatter `description` 與 registry 維持中英雙語。

Paper API 技能（`Skills/paper/`）使用相同結構，差異：`name: paper-{skill-id}`、版本段落為「Paper 版本需求 / Paper Version Requirements」、建置段落為「建置設定 / Build Setup」並引用 `Skills/paper-api/PLATFORM.md`。範本只能 import Paper API 與 `PLATFORM.md` 列出的軟依賴，不可出現 `net.minecraft` / `org.bukkit.craftbukkit`。

### 新增技能流程（9 步）

1. 在 `Skills/nms/<slug>/`（NMS）或 `Skills/paper/<slug>/`（Paper API）建立目錄
2. 撰寫 `SKILL.md`（含 YAML frontmatter：`name`, `description`）
3. 撰寫 `examples.md`（**至少 2 個範例**，涵蓋不同使用情境）
4. 同步至 `.claude/skills/nms/<slug>/` 或 `.claude/skills/paper/<slug>/`，再執行 `node scripts/sync-skill-references.mjs` 產生 `references/`（技能內引用共用文件一律寫 `references/<檔名>`，不可用 `../../` 指到技能資料夾外）
5. 將新條目加入 `Skills/skills-registry.yml` 與 `.claude/skills/skills-registry.yml`
6. 若涉及新平台，建立 `Skills/<platform>/PLATFORM.md`
7. 驗證觸發關鍵字無與既有技能衝突
8. 在 `web/data/skills/<slug>.md` 新增網站頁面（frontmatter 的 `version`、`category`、`triggerKeywords` 與 registry 一致；只支援部分版本時加 `mcVersions`）、在 `web/data/skills/en/<slug>.md` 新增英文內文（只含內文、不含 frontmatter、不得有中文），在 8 份 README 目錄、本檔 Skills Index、`Skills/paper-api/PLATFORM.md` 技能清單各加一列，然後執行 `node scripts/sync-catalog.mjs` 更新各處技能數量與 registry 版本。網站測試的預期值直接讀 registry，不必手改；`web/tests/catalog.test.ts` 以 `--check` 檢查以上是否一致
9. 範本對 1.21.11 與 26.3 實際編譯驗證：`node scripts/extract-skill-java.mjs <版本>` 後在 `verify/` 執行 `./gradlew compileSkills -Pmc=<版本>`（26.3 用 JDK 25、1.21.11 用 JDK 21；CI `skills-compile.yml` 也會跑）。只編譯含 `package` 的完整檔案；片段（以及 `docs/paper-nms/`）的 import 由 `./gradlew checkSnippetImports -Pmc=<版本>` 對同一 classpath 檢查類別是否存在（`com.example.*` 與 JDK 除外）；`SKILL.md` 與 `template.md` 合為一組，examples.md 的同名類別會覆蓋該組版本另成一組編譯。Paper API 技能不得 import NMS（抽取時檢查）。
   範本含 `import org.mockbukkit.` 的技能改對 `paper-api`＋MockBukkit 編譯（不用 dev bundle），其中的 JUnit 測試由 `./gradlew testSkills -Pmc=<版本>` 實際執行，有測試被跳過也算失敗；MockBukkit 版本寫在 `verify/build.gradle` 的 `targets`，升級 dev bundle 時一併確認
   不需真的遊戲客戶端就能在伺服器上驗證的行為（世界、配方、物品元件、registry、GUI、計分板、生物 AI、資料庫等；需要線上玩家時用 `support/client/` 的 `TestClient`），可在 `verify/runtime/` 加實機情境：`scenarios.json` 加一筆（插件取自哪個抽出的範本組、哪些套件進 jar、是否加入 `support/` 的共用工具、伺服器啟動幾次、預期通過幾項檢查；`"server": "folia"` 改在 Folia 上執行；`requiresEnv` 列出需要的環境變數，本機沒設定就略過、CI 沒設定算失敗，例如 `mysql-pool` 的資料庫），在 `verify/runtime/plugins/<名稱>/` 放描述檔（`api-version: '${apiVersion}'`）與繼承 `com.example.probe.Probe` 的探測類別，並把技能路徑加進 `skills-runtime.yml` 的 `paths`（`sync-catalog --check` 會檢查）。本機執行：`./gradlew buildRuntimePlugins -Pmc=26.3` 後 `node scripts/runtime-check.mjs 26.3 --accept-eula`（會接受 Minecraft EULA）

---

## Web App (`web/`)

Next.js 16 靜態匯出至 `web/out/`。`web/data/skills/` 含全部 49 個技能（每個一個 `.md`）。

```bash
cd web
npm run dev           # dev server（http://localhost:3000）
npx tsc --noEmit      # TypeScript 型別檢查
npm test              # characterization tests（node:test + tsx，web/tests/）
npm run build         # 靜態匯出至 web/out/（robots.txt / sitemap.xml 由 app/robots.ts、app/sitemap.ts 產生）
```

### 技術堆疊

| Layer | Technology |
|-------|-----------|
| Runtime | Node.js 24（CI） |
| Framework | Next.js 16.4.6（App Router） |
| UI | React 19.3.0, TypeScript 6.0（strict） |
| Styling | Tailwind CSS v4（`app/globals.css` 的 `@theme static` token；淺色 Claude 象牙白 + 陶土橘、深色暖炭；`data-theme` 手動切換） |
| Fonts | 標題 Inter + **昭源甜圓**（Chiron GoRound TC 700，Google Fonts unicode-range 分片）、內文 Inter + 系統中文字、程式碼 JetBrains Mono、像素點綴 **俐方體 11 號**（Cubic 11，自訂子集 `shared/fonts/`） |
| Markdown | unified：remark-parse → remark-gfm → remark-rehype → rehype-sanitize → rehype-slug → Shiki（建置時雙主題高亮） |
| Search | Fuse.js v7.5.0（Skills）+ 文件頁標題比對 |
| Test | `node:test` + tsx |
| Deployment | GitHub Pages（`output: 'export'`） |

### 路由（文件中心）

| Route | 來源 |
|-------|------|
| `/` | 落地頁（hero 像素地景 + 終端機、雙平台、精選、速查表入口） |
| `/docs`、`/docs/getting-started` | 總覽、開始使用（文字在 `shared/i18n/locales/`） |
| `/docs/platforms/*`、`/docs/concepts/*`、`/docs/reference/*` | 直接讀 repo 內 `Skills/*/PLATFORM.md`、`Skills/_shared/*.md`、`docs/paper-nms/*.md`（註冊表 `web/features/docs/registry.ts`） |
| `/docs/skills`、`/docs/skills/[slug]` | `web/data/skills/`（`?platform=` / `?category=` 篩選） |
| `/skills/*`、`/categories/*`、`/guide` | 舊網址轉址頁（noindex，不進 sitemap） |

新增文件頁：在 `features/docs/registry.ts` 的 `DOC_SOURCES` 加一筆（sidebar、sitemap、搜尋自動更新），並在 `web/data/docs/en/<section>/<slug>.md` 放英文翻譯。站內 raw URL（meta refresh、`<img>`、Markdown 內連結）一律經 `withBasePath()`（`config/routes.ts`）。

### Minecraft 圖片素材

- `web/public/mc/`：完整原版資源包（使用者提供，gitignored，不提交、不部署）
- `web/public/art/`：網站實際使用的 13 個物品圖示與 5 張方塊貼圖（已提交，約 8 KB），由 `python web/scripts/mc-art.py` 從資源包擷取（需 Pillow；箱子正面、Creeper／Steve 臉從實體貼圖集裁切，橡樹葉以平原葉色上色）
- `web/config/mc-assets.ts`：`ITEM_ARTWORK`（圖示鍵 → PNG，缺的退回 `shared/ui/pixel-icons.ts` SVG）、`BLOCK_TEXTURES`（首頁地景）、`HERO_ARTWORK`（選用的場景截圖）；`tests/mc-assets.test.ts` 檢查檔案存在
- PNG 圖示只用整數倍尺寸（16／32／48／96px，`h-4`／`h-8`／`h-12`／`h-24`），否則像素粗細不均；外框用 `.mc-slot`（物品欄格子凹陷效果）

### 像素字型（俐方體 11 號）

- 用於 `font-pixel`、`.eyebrow`、徽章、數字、程式碼語言標籤；內文與程式碼不用
- 字型格線為每 em 12 格：只用 **12／24／36／48px**（`text-[12px]`、`text-[24px]`…），其他尺寸會模糊
- `shared/fonts/cubic-11-subset.woff2` 只含介面用字（約 760 字、33 KB），由 `python web/scripts/pixel-font.py <Cubic_11.ttf> <OFL.txt>` 產生（需 fonttools、brotli；原字型自 https://github.com/ACh-K/Cubic-11 下載）
- 修改 `shared/i18n/locales/`、技能 frontmatter 或文件標題後，若 `tests/pixel-font.test.ts` 失敗就重跑腳本；子集是衍生作品，`Cubic-11-OFL.txt` 必須一併保留

### 動態效果

- 全部樣式在 `web/app/motion.css`，只在 `html.motion-ok` 下生效；`motion-ok` 由 `<head>` 腳本（`layout/theme-script.ts`）在**未**偏好減少動態效果時加入 → 減少動態效果、停用 JS、爬蟲都看到靜態完整內容
- `shared/motion/MotionLayer.tsx`（掛在 AppShell）：捲動進場（`data-reveal` + `revealDelay(i)` 錯開）與主要按鈕的經驗值球粒子（`.btn-primary` 或 `[data-burst]`）；粒子數學在 `shared/motion/particles.ts`（有單元測試）
- 只用於靜態清單：篩選中的清單（技能瀏覽器）不要加 `data-reveal`，否則每次篩選都會重新隱藏
- 主題切換用 View Transitions API 從按鈕圓形擴散；不支援時直接切換
- 只動畫 `transform` / `opacity` / `clip-path`

### 關鍵路徑

| Path | Purpose |
|------|---------|
| `web/data/skills/` | 每個技能一個 `.md`；YAML frontmatter 驅動所有元資料 |
| `web/data/skills/en/`、`web/data/docs/<en\|zh>/` | 網站雙語內文：技能頁英文內文；文件頁「非來源語言」的版本（`registry.ts` 的 `sourceLang`：`PLATFORM.md`／`_shared` 來源為英文、繁中放 `docs/zh/`；`docs/paper-nms` 來源為中文、英文放 `docs/en/`）。`tests/english-content.test.ts` 檢查。修改來源時同步更新 |
| `web/config/site.ts`、`web/config/routes.ts` | 站台常數；路由常數、轉址表、`withBasePath` |
| `web/shared/markdown/render.ts` | Markdown → HTML + headings（技能頁與文件頁共用） |
| `web/features/skills/api/skills.ts` | 技能資料存取（模組級快取；slug 僅接受 kebab-case） |
| `web/features/skills/lib/platform.ts` | 平台判定、分類 → 像素圖示對照 |
| `web/features/docs/` | 文件註冊表、載入、導覽（`lib/nav.ts`）、DocsShell / DocArticle |
| `web/tests/` | characterization tests 與 fixtures |

---

## Git Workflow

- 預設分支：`main`（開發與 CI/CD deploy）
- 功能分支：`claude/*` 或描述性名稱
- Commit message：使用 imperative mood，引用技能 ID 或元件名
- 絕不跳過 CI 直接推 `main`

---

## Key Invariants

1. **雙路徑同步**：`Skills/nms/`、`Skills/paper/`、`Skills/_shared/` 與 `.claude/skills/` 下對應目錄內容必須相同（`diff -rq Skills .claude/skills` 只應顯示 `Only in Skills: paper-api` 與 `Only in Skills: paper-nms`）。`skills-registry.yml` 兩份同理。

2. **技能自給自足**：使用者可用 `npx skills add MrPippi/MJP-Skills --skill <id>` 單獨安裝技能，只會複製該技能資料夾。各技能需要的 `PLATFORM.md` 與 `_shared/*.md` 由 `scripts/sync-skill-references.mjs` 複製到 `<skill>/references/`（產生檔，不可手改）。修改 `Skills/paper-*/PLATFORM.md` 或 `Skills/_shared/` 後必須重跑腳本；`web/tests/skill-references.test.ts` 會以 `--check` 檢查。

3. **MC 版本**：所有技能範本必須同時對 Paper **1.21.11** 與 **26.3** 編譯驗證（CI `skills-compile.yml` 自動檢查）。預設寫 26.3 API；1.21.11 寫法不同的行在行尾加 `// @1.21.11: <替代程式碼>`，只適用單一版本的區塊第一行加 `// @only <版本>`（見 `Skills/paper-nms/PLATFORM.md`）。唯一例外是 `paper-world-clock`（API 只有 26.3）：registry 寫 `mc_versions: ["26.3"]`（抽取腳本會跳過其他版本）、網站 frontmatter 寫 `mcVersions: ["26.3"]`（技能頁顯示支援版本），區塊仍標 `// @only 26.3` 方便閱讀。

4. **Mojang 官方名稱強制**：不產生 Spigot/混淆映射的代碼。

5. **執行緒安全**：所有產生的 Java 代碼必須遵守平台執行緒規則（見 Workflow Rules）。

6. **語言**：技能標題、frontmatter 描述、觸發關鍵字中英並陳；技能內文與共用文件（`PLATFORM.md`、`_shared/`）為英文。網站繁中頁面另由 `web/data/` 提供。

7. **無資料庫**：Web app 直讀檔案系統，不引入 DB。

8. **Paperweight 依賴預設**：全部 NMS 技能皆預設使用 Paperweight；若需避免，使用 `nms-reflection-bridge`。Paper API 技能不使用 Paperweight，也不得 import NMS。

9. **NMS 隔離**：NMS 程式碼只放在單一 `nms/` 套件、公開簽名只用 Bukkit 型別、版本不符時只停用該功能（見 `Skills/paper-nms/PLATFORM.md` 第 8 節）。
