# Changelog

本檔記錄 MJP Skills（repo 曾名 MJP-Claude-Skills、MJP-Paper-Skills）的重要變更，格式參考 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.1.0/)。
技能庫版本以 `Skills/skills-registry.yml` 的 `version` 為準。

## [Unreleased]

## [7.13.0] - 2026-12-24

技能庫 registry 版本 `7.12.1` → `7.13.0`。共 49 個技能（NMS 16、Paper API 33）。

### Added — `paper-temporary-inventory`

- 暫時取走玩家背包並安全歸還（Kit 編輯器、競技場與小遊戲發裝）：真實物品存進玩家自己的 PDC，與背包一起存檔，斷線、死亡、關服、當機都不遺失或複製
- 題材來自實際插件專案中反覆出現的問題。以平常的說法提出需求時，Claude Opus 5.6 與 Sonnet 5.6 沒有技能 0/6、有技能 6/6（`eval/RESULTS.md`）
- 評測新增 `kit-editor` 題目；實機檢查新增 `temporary-inventory` 情境（18 項，26.3 與 1.21.11）；`TestClient.rejoin` 以玩家存檔重新登入

### Changed — 專案更名為 MJP-Skills

- repo 由 `MrPippi/MJP-Paper-Skills` 改為 `MrPippi/MJP-Skills`；舊的 GitHub 網址會自動轉址
- 文件網站改為 <https://mrpippi.github.io/MJP-Skills>，**舊網站網址不再可用**
- 安裝指令改為 `npx skills add MrPippi/MJP-Skills`

### Changed — 網站顯示名稱

- 網站的分頁標題、頁尾、文件標題與搜尋說明統一為 **MJP Skills — Minecraft Java Plugin Skills**，與 README 標題一致

## [7.12.1] - 2026-12-22

技能庫 registry 版本 `7.12.0` → `7.12.1`。共 48 個技能（NMS 16、Paper API 32），沒有新增技能，範本程式碼的行為不變。

### Added — 技能效果評測（`eval/`）

- 同一個插件需求讓 AI 在有技能與沒有技能時各寫一次，以編譯、靜態檢查與實機檢查評分：9 題，含強制結束伺服器、重啟、模擬玩家、Folia 與 1.21.11 NMS
- 結果（`eval/RESULTS.md`）：Claude Haiku 5.5 有技能 14/18、沒有技能 7/18；Claude Sonnet 5.6 有技能 14/15、沒有技能 15/15，沒有量到幫助
- `scripts/eval-generate.mjs`、`scripts/eval-score.mjs` 與手動觸發的 `skills-eval.yml`

### Changed — 專案定位

- 8 種語言 README 與網站常見問題依評測結果改寫：主要幫助較小的模型，較強的模型請當成經過檢查的參考程式碼

### Fixed — 文件與現況同步

- 7 個技能的觸發關鍵字在 registry 與網站頁不一致，依 registry 找技能時會漏掉（例如 `nms-chunk-access` 的 `ChunkSection`、`paper-discord-bridge` 的 `Discord bot`）；已補齊兩邊，`sync-catalog --check` 改為一併比對
- 8 種語言 README、網站常見問題與 `CLAUDE.md`：實機檢查已支援模擬的線上玩家與真的 MySQL／MariaDB，不再寫成只涵蓋「不需玩家在線」的行為
- `CLAUDE.md`：目錄樹補上 `.claude/skills/paper/`，更正圖片與像素字型子集的大小

### Fixed — 評測找到的 5 個技能缺口（registry 7.12.1）

- `paper-custom-recipes` 1.0.1：合成配方的分類沒有 `FOOD`，食物用 `MISC`
- `paper-data-components` 1.0.2：`ItemStack#getPersistentDataContainer()` 回傳唯讀的 `PersistentDataContainerView`
- `paper-registry-events` 1.0.1：只限劍用 `ItemTypeTagKeys.SWORDS`；不存在的標籤會讓附魔註冊失敗
- `paper-disposable-world` 1.2.1：26.x 主世界的 `getWorldPath()` 已在 `dimensions/minecraft/` 底下，不可再接一次
- `nms-custom-entity` 1.1.2：日照燃燒要覆寫 `isSunBurnTick()`；`setShouldBurnInDay(false)` 在 1.21.11 與 26.3 沒有作用（實機檢查對照）

### Security

- 網站的間接依賴 `semver` 7.8.5 → 7.8.6（GHSA-rfgr-cjwv-66j6，中度 ReDoS）

## [7.12.0] - 2026-12-19

技能庫 registry 版本 `7.6.0` → `7.12.0`（7.7.0 paper-chat-renderer、7.8.0 paper-resource-pack／paper-proxy-messaging／paper-custom-advancements、7.9.0 paper-mockbukkit-testing、7.10.0 13 個技能的行為修正、7.11.0 升級依賴與其餘修正、7.12.0 paper-scoreboard／paper-mob-goals／paper-item-storage／paper-mysql-pool）。共 48 個技能（NMS 16、Paper API 32）。

### Added — 四個新技能（registry 7.12.0，共 48 個技能）

- `paper-scoreboard`：每位玩家獨立的側邊欄、名牌前綴與 Tab 排序，純 Bukkit API。固定行＋`Score#customName`，內容沒變時不送任何封包；不碰主計分板，其他插件換掉玩家的計分板時停止更新而不是互搶
- `paper-mob-goals`：以 Mob Goal API 做守衛與護衛。行為目標在重啟與跨世界後會消失，改由 PDC 標記在 `EntityAddToWorldEvent` 補回；附兩版實測的「沒有行為目標的生物」清單
- `paper-item-storage`：`serializeItemsAsBytes` 的個人倉庫與背包。資料讀不出來時拒絕開啟而不是顯示空倉庫、同一倉庫只有一個介面、寫入失敗留在記憶體重試、停用時直接存檔；1.21.11 寫出的物品在 26.3 實測可讀
- `paper-mysql-pool`：HikariCP 連線池，含死結重試、以資料庫鎖保護的遷移、跨伺服器玩家資料鎖

實機檢查：

- 新增情境 `scoreboard`（27 項）、`mob-goals`（17 項）、`item-storage`（21 項）、`mysql-pool`（24 項），兩版都執行
- `skills-runtime.yml` 加入資料庫服務：26.3 配 MySQL 8.4、1.21.11 配 MariaDB 11.4。情境可用 `requiresEnv` 宣告需要的環境變數；本機沒設定時略過，CI 沒設定時失敗
- `TestClient.quit()` 現在會走完離線流程並觸發 `PlayerQuitEvent`

### Changed — 升級依賴與全部技能的中低程度修正（registry 7.11.0）

依賴（兩版皆重新編譯）：

- Paper 26.3 dev bundle／paper-api `build.273` → `build.277`、PacketEvents 2.13.0 → 2.15.1、PlaceholderAPI 2.11.6 → 2.12.3、sqlite-jdbc 3.49.1.0 → 3.55.0.0、JUnit → 6.1.3
- ProtocolLib 5.3.0 → 5.4.0：座標改為 Maven Central 的 `net.dmulloy2:ProtocolLib`，不再需要 `repo.dmulloy2.net`；Java 套件名稱不變

API 或預設行為有變的技能：

- `paper-proxy-messaging` 2.0.0：任何客戶端都能偽造插件訊息，因此 `Forward` 的資料一律以 HMAC 簽章（`forward-secret`，未設定時停用轉發）。傳輸格式改變，所有後端要一起更新；代理的回應無法驗證，只能用於顯示
- `paper-economy-ledger`：Vault 提供端預設優先權由 `Highest` 改為 `Normal`（`vault-priority` 可調）；餘額可從任何執行緒讀取，非主執行緒的寫入回傳 `FAILURE` 而不是丟例外；寫入資料庫失敗時留在佇列依序重試，不再丟棄
- `paper-sqlite-repository`：每次寫回合併為一個交易（`HomeRepository.applyChanges`），整批失敗才逐筆寫入；完整範本移到 `template.md`
- `paper-dialog-ui`：按鈕回呼本來就在主執行緒執行（兩版原始碼），移除多餘的 `runTask`；`afterAction = NONE` 的頁面回呼 2 分鐘後失效，避免累積
- `paper-disposable-world`：還原期間暫停記錄，避免把改到一半的方塊當成下一場的基準；新增記錄生長、融化、落葉、骨粉、TNT 與右鍵互動；遊戲規則改用 `GameRules` 常數；複製失敗會清掉暫存資料夾
- `paper-folia-scheduler`：`BlockRegen` 在 Paper 停用時把等待中的礦物放回去
- `paper-packetevents-filter`：lore 也套用到游標上與放回背包的物品
- `paper-embedded-http`：IPv6 以 /64 計算限流、HTML 回應加上 CSP、隱身玩家不列入清單；完整範本移到 `template.md`
- `paper-discord-bridge`：依速率限制標頭主動等待，User-Agent 使用插件的網址與版本
- `paper-softdepend-hook`：不在快照內的玩家不再顯示 `0.00`
- `nms-packet-sender` 移除沒有作用的 `sendAsync`；`nms-particle-effect` 的 `override` 現在真的生效；`nms-player-profile` 新增 `SkullBuilder.withName`；`nms-chunk-access` 新增分批的 `commit(flags, maxBlocks)`；`nms-custom-menu` 擋下拖曳放入；`nms-version-adapter` 支援 1.21.11
- `nms-reflection-bridge`：更正適用範圍，只支援執行時使用 Mojang 名稱的伺服器，不支援混淆的 Spigot（1.21.11 以前）

其他修正：

- `paper-combat-tag`：`/minecraft:msg` 被白名單誤擋（實機確認指令名稱保留命名空間）；`/tell`、`/w` 是獨立指令，需各自列入白名單
- `paper-safe-teleport`：`SafeSpotPool.close()` 只釋放自己的區塊 ticket；`paper-resource-pack`：設定錯誤時記錄並停用，不再讓 `onEnable` 失敗；`paper-service-api`：存款溢位回傳 `INVALID_AMOUNT`；`paper-data-components`：範例的莓果會被當成方塊放下，改用蘋果
- 各 NMS 技能補上「Paper API 已能做到」的替代方案說明

文件：

- `docs/paper-nms/`：更正 Netty pipeline 的 handler 與順序、`ClientboundTeleportEntityPacket` 的建立方式、實體事件 ID、玩家背包的格子編號、`SpawnReason` 對照、屬性範圍
- `_shared/` 與 `PLATFORM.md`：Dialog 回呼的執行緒、`IllegalPluginAccessException` 的繼承關係、Folia 適用範圍、`paper-plugin.yml` 不會提早載入順序；移除 2 個失效連結
- registry 觸發關鍵字：移除技能之間的重複，補上漏列的關鍵字

驗證：

- 實機情境新增 14 項檢查：遊戲規則、方塊變更記錄與還原、複製失敗的清理、礦物放回、區塊 ticket、原版指令名稱、`paper-plugin.yml` 權限、帳本重試

### Fixed — 13 個技能的行為錯誤（registry 7.10.0）

以下錯誤多半能編譯或只出現在未編譯的片段，因此 CI 沒有發現。主要錯誤在修正前先以實機檢查重現，標「※」的只依原始碼確認；修正後的行為在 Paper 26.3 與 1.21.11 實機通過（短夜範例與聊天禁言只做編譯驗證）。

- `paper-chest-gui`：插件停用或關服時，選單暫存的物品會消失。停用中的插件收不到 `InventoryCloseEvent`，`closeAll()` 改為直接呼叫 `onClose`
- `paper-display-entities`：`onDisable` 清除全息字時排程丟 `IllegalPluginAccessException`，實體留在世界；改為直接移除
- `paper-economy-ledger`：範本預設用記憶體持久層，重啟後所有餘額歸零。新增 `SqliteLedgerStore` 並設為預設，沒有任何交易的帳戶也會保存；範例 2 在賣家無法收款時把商品退回，修掉物品被白拿的漏洞
- `paper-safe-teleport`：冷卻記錄前連打 `/rtp` 會同時搜尋並多次傳送，改為每人同時一個請求；範例的回家傳送會把地下室的家傳到地表（新增 `evaluateAt`），且家的區塊未載入時一律被判為不安全（改在區塊載入的回呼內判定）
- `paper-world-clock`：`TimeLock` 會擋下插件自己的 `WorldTime.freeze`，競技場停在錯的時間（新增 `TimeLock.allow`）；`time.affects-all-worlds` 開啟時鎖定無效（※），改聽 `ClockTimeSkipEvent`；短夜範例的流速算錯（※）
- `nms-custom-entity`：自訂血量與攻擊力從未生效（`createAttributes()` 沒有人呼叫）、跟隨目標搶走近戰導致永遠不攻擊、重啟後變回一般殭屍（新增 `CustomEntityReloader`）。`docs/paper-nms/entities.md` 的同一個寫法一併修正
- `nms-packet-interceptor`（API 變更）：過濾函式看不到 `ClientboundBundlePacket` 內的實體封包、丟例外時封包遺失、取消的封包沒有完成 promise（※）；新增 `PacketFilter`，出錯時放行並停用。禁言範例改用 `AsyncChatEvent`，不再取消簽章聊天封包
- `nms-scoreboard`（API 變更）：更新一行會留下舊的一行、第一次 `setLine` 不會顯示、相同文字只剩一行、`SidebarDisplay` 無法移除；每行改用固定 id，文字放在 display 欄位
- `nms-block-entity`（重寫）：自訂 `BlockEntityType` 在插件中無法使用，原範本裝不到方塊上（※）。改為原版木桶方塊實體的子類別，資料存 PDC，區塊載入與重啟後換回並繼續 tick
- `nms-nbt-manipulation`：`mergeTag` 會改掉實體的 UUID 與位置，現在忽略這些 key 並拒絕玩家；範例 3 寫入的自訂 key 會立刻消失，改用 PDC
- `nms-attribute-modifier`：增益以永久 modifier 存進玩家檔案，移除前關服就永遠留著；`addModifier` 改為暫時性，另有 `addPermanentModifier`
- `nms-fake-player`：`<玩家>_Bot` 超過 16 字元時，看得到假玩家的人全部斷線；新增 `BotNames`
- `nms-boss-event`：範例 2 的倒數以 `BukkitScheduler#runTaskTimer` 啟動 `BukkitRunnable` 會丟例外、且沒有建立 Boss Bar；改為完整類別（※）

### Added — 需要玩家的實機檢查

- `verify/runtime/support/client/TestClient`：經 `PlayerList#placeNewPlayer` 加入、使用真正 PLAY 管線的線上玩家，會編碼並記錄送出的封包；情境以 `support` 欄位加入
- 新情境 `plugin-disable`、`economy-ledger`、`safe-teleport`、`nms-templates`，並擴充 `world-clock`；一個探測插件可合併多個技能的範本

### Added — paper-mockbukkit-testing（registry 7.9.0，共 44 個技能）

- `paper-mockbukkit-testing`（新分類 `paper-testing`）：以每日禮包插件示範怎麼測試，規則用純 JUnit、插件用 MockBukkit（載入、Brigadier 指令、箱子 GUI 點擊、推進 tick、權限、PDC 與重新連線、注入 `Clock` 控制時間）。`FailOnUnimplemented` 把 MockBukkit 未實作的 API 從「跳過、建置成功」改為失敗。範例：非同步查詢回主執行緒（邊 tick 邊等待並設期限）、以 `createMockPlugin()` 測試監聽器並保留 `final` 主類別
- 實測確認的陷阱：`MockBukkit.load` 會產生主類別的子類別（主類別不可為 `final`，主類別內非 `public` 的 `@EventHandler` 不會註冊）；`teleportAsync`、`getChunkAtAsync`、`getAdvancement` 等未實作；1.21.11 沒有 `getHolder(false)`；`addItem` 在背包滿時會放進盔甲欄
- 版本：26.3 用 `mockbukkit-v26.3:4.134.1`、1.21.11 用 `mockbukkit-v1.21:4.116.3`，JUnit 6.1.3。範本與範例的 17 項測試在兩版都實際執行通過
- `verify/` 新增 `testSkills`：使用 MockBukkit 的技能改對 `paper-api` 編譯並執行 JUnit 測試，有測試被跳過也算失敗；`skills-compile.yml` 一併執行

### Added — paper-resource-pack、paper-proxy-messaging、paper-custom-advancements（registry 7.8.0，共 43 個技能）

- `paper-resource-pack`（`paper-network`）：在 `AsyncPlayerConnectionConfigureEvent`（設定階段、虛擬執行緒）送出資源包並阻塞等待結果，玩家進服時已套用；`ResourcePackCallback` 追蹤狀態（設定階段不會觸發 `PlayerResourcePackStatusEvent`）、「必須」的資源包被拒或失敗時自行中斷連線（伺服器只對 `server.properties` 的資源包這樣做）、由名稱產生固定 UUID、`replace(true)`、缺 SHA-1 時以 `computeHashAndBuild` 計算、`/packreload`。範例：以 JDK HttpServer 自行提供 zip、小遊戲專用資源包加掛與移除。行為依 Paper 26.3 build 273 原始碼確認（`PaperConfigurationTask`、`ServerCommonPacketListenerImpl`）；需要玩家連線，只做兩版編譯驗證
- `paper-proxy-messaging`（`paper-integration`）：BungeeCord 頻道的 Connect、PlayerCount、GetServers、GetServer、Forward；以任一線上玩家當載體、回應依子頻道與參數排隊配對並 5 秒逾時、`sync()` 回主執行緒、保留子頻道名稱檢查、轉發資料當不可信輸入。範例：即時人數的伺服器選單、HMAC 簽章的跨伺服器訊息。原始碼確認：`sendPluginMessage` 只在連線已註冊的頻道送出（沒走代理或 Velocity 未開 `bungee-plugin-message-channel` 時靜默丟棄）、`BungeeCord` ↔ `bungeecord:main` 對應；需要代理與玩家，只做兩版編譯驗證
- `paper-custom-advancements`（`paper-gameplay`）：插件內附資料包的進度分頁（`minecraft:tick` 根進度、`minecraft:impossible` 條件、五步進度條、隱藏挑戰、經驗獎勵），`Quests` 授予／步驟計數／重設，擊殺數存在玩家 PDC、`PlayerAdvancementDoneEvent` 改公告。逐檔比對兩版原版進度 JSON：`display`、`requirements`、`rewards.experience` 相同，觸發條件格式改變，因此不帶條件的進度兩版通用。實機檢查（新情境 `custom-advancements`，26.3 與 1.21.11 各 19 項）：資料包啟用、四個進度載入、父子關係、條件、requirements、框型、隱藏旗標、`/minecraft:reload` 後仍在

### Added — paper-chat-renderer（registry 7.7.0，共 40 個技能）

- `paper-chat-renderer`（新分類 `paper-chat`）：`AsyncChatDecorateEvent` 依權限開放玩家顏色標籤（只有顏色、裝飾、漸層，不開放 click／hover／insert）；`AsyncChatEvent` 在 `LOWEST` 取消禁言訊息、在 `HIGH` 依頻道與忽略名單過濾 `viewers()`（保留發送者與主控台），並設定每位觀看者渲染的 `ChatRenderer`（管理員 MiniMessage 格式、玩家文字以 `Placeholder.component` 插入、觀看者名稱高亮）；`/ignore`、`/staffchat` 以 Brigadier 註冊。範例：禁言並以 `SignedMessage.Signature` 從所有客戶端刪除最近的訊息、以玩家執行緒更新的位置快照做區域聊天
- 行為依 Paper 26.3 build 273 原始碼確認（`ChatProcessor`、`ImprovedChatDecorator`、`ServerGamePacketListenerImpl#handleChat`、`CraftPlayer#deleteMessage`）：非預設渲染器改用 `paper:raw` 聊天類型、修改後的文字以未簽章內容送出、未動過的 `viewers()` 走原版廣播；需要玩家連線，只做兩版編譯驗證（範本與範例皆編譯）

### Added — paper-menu-type-gui 1.1.0

- `StockedShop.java`：全服共用庫存的交易介面。`PlayerPurchaseEvent` 檢查並扣庫存（賣完就取消，伺服器會重送交易清單），下一 tick 以新的 `MerchantRecipe`（`uses` = 已售出）重建所有開著的介面並呼叫 `MerchantView#updateRecipes()`（Paper 26.3 build 270 起）；1.21.11 沒有這個方法，以 `// @1.21.11:` 改為重新開啟介面
- 行為依 Paper 26.3 build 273 原始碼確認（`MerchantResultSlot`、`CraftMerchantCustom`、`CraftMerchantView`）；需要玩家在線，只做兩版編譯驗證
- 範例 3：每日限量商店（每天午夜補貨）；Fallback 補上「改了交易但介面沒更新」「超賣」「每個玩家各自一份庫存」

### Changed — Paper 26.3 build 273

- 26.3 dev bundle／paper-api 由 `26.3.build.258-stable` 升到 `26.3.build.273-stable`（`verify/`、`PLATFORM.md`、各技能建置範例、README、網站文件頁）；實機檢查的 Paper 伺服器隨之改為 build 273
- 重新驗證：26.3 全部範本編譯與片段 import 檢查通過；實機檢查 14 個情境 207 項全過（Paper 26.3 build 273、Folia 26.3 build 30）。`paper-world-clock`、`paper-folia-scheduler` 的實機紀錄改為新 build

### Changed — 平台改由 registry 定義

- registry `platforms` 新增 `label`、`skills_dir`、`category_prefix`、`targets`、`references`、`language`、`forbidden_imports`、`snippet_docs`、`skill_list`（原平台層級的 `mc_versions` 改為 `targets`）；技能層級的 `mc_versions` 不變（也接受 `targets`）
- `sync-skill-references.mjs`、`sync-catalog.mjs`、`extract-skill-java.mjs` 不再寫死 `nms`／`paper` 兩個平台：參考檔、技能資料夾、計數、README／CLAUDE.md 數量句、版本標記（`// @<非預設版本>:`）、禁止的 import 與片段檢查目錄都從 registry 讀取；抽出的範本與重構前逐檔相同
- 網站 `PLATFORMS` 加上 `skillsDir`、`categoryPrefix`，平台判斷改查表；新測試檢查與 registry 一致。`sync-catalog --check` 另檢查技能分類是否以平台的 `category_prefix` 開頭、技能的 `platform` 是否存在
- CLAUDE.md 新增「新增平台」步驟

## [7.6.0] - 2026-11-28

技能庫 registry 版本 `7.4.0` → `7.6.0`（7.5.0 paper-folia-scheduler、7.6.0 paper-display-entities）。共 39 個技能（NMS 16、Paper API 23）。

### Changed — 文件跟上實機檢查與 template.md

- README（8 種語言）：特色新增「實機檢查」（不需玩家在線的技能在真的 Paper／Folia 伺服器上執行，情境在 `verify/runtime/`）；How it works 說明長技能的範本在 `template.md`；目錄結構補上 `template.md`、`verify/runtime/` 與新腳本；貢獻步驟改為加 README 目錄列並執行 `sync-catalog.mjs`（取代已不需手改的 `skills-api.data.test.ts`），新增 `SKILL.md` 約 800 行上限與選用的實機情境步驟
- 網站 FAQ（中英）：版本問答補上實機檢查；貢獻問答補上 `template.md` 與 `sync-catalog.mjs`
- CLAUDE.md：目錄結構註明 Paper API 技能的長範本另有 `template.md`

### Added — 自動化與檢查

- `scripts/sync-catalog.mjs`：依 `Skills/skills-registry.yml` 改寫 README（8 種語言）、CLAUDE.md、網站文案與文件頁中的技能數量與 registry 版本；`--check` 另外檢查技能資料夾、兩份 registry、網站頁（含 frontmatter 版本／分類／`mcVersions`）、README 目錄列、Skills Index 與 paper-api 技能清單，由 `web/tests/catalog.test.ts` 執行；網站測試的預期值改為直接讀 registry
- 片段 import 檢查：抽取腳本列出沒有 `package` 的程式片段（含 `docs/paper-nms/`）的 import，`verify` 的 `checkSnippetImports` 依各版本 classpath 確認類別存在，加入 `skills-compile.yml`
- `skills-canary.yml`：每週一（或手動）讀 Paper 最新 dev bundle，比固定版本新時（新 build 或下一版 beta）先編譯並檢查片段，不擋 PR；`verify` 支援 `-Pbundle=<版本>`
- registry `mc_versions` 正式化：抽取腳本依此跳過不支援的版本，網站技能頁顯示支援的 Minecraft 版本（frontmatter `mcVersions`）
- `scripts/lib/registry.mjs`：不依賴 YAML 套件的 registry 讀取，供上述腳本與網站測試共用
- 實機檢查（`verify/runtime/`、`scripts/runtime-check.mjs`、`skills-runtime.yml`）：從抽出的範本建出插件，在真的 Paper 伺服器上執行並檢查行為；情境可設 `"server": "folia"` 改在 Folia（Fill API 最新 build）上執行，`Probe` 改用 `GlobalRegionScheduler` 以便兩種伺服器共用。14 個情境：26.3 跑 14 個共 207 項檢查、1.21.11 跑 13 個共 199 項（`paper-world-clock` 只有 26.3），涵蓋 `paper-disposable-world`、`paper-data-components`、`paper-registry-events`、`paper-custom-recipes`、`paper-datapack-bundling`、`paper-world-clock`、`paper-service-api`（兩個插件跨 class loader、Wallet 未安裝時的退化）、`paper-sqlite-repository`（`libraries:` 下載驅動、遷移、WAL、寫入延遲、關服最後一次寫入、較新的 schema 拒絕啟動）、`paper-embedded-http`（真的 HTTP 請求：ETag／304、405、404、429 限流、BOM、停用後釋放連接埠）、`paper-brigadier-command`（註冊、別名、reload、錯誤訊息、k/m/b 補全）、`paper-folia-scheduler`（同一個 jar 在 Paper 與 Folia 上跑）、`paper-display-entities`（Paper 與 Folia，兩次啟動）；改到這些技能時與每週一執行，不擋 PR。執行時會接受 Minecraft EULA（`--accept-eula`）

### Fixed — paper-datapack-bundling 1.0.1

- 實機測試發現：`pack.mcmeta` 的版本範圍不含伺服器時，資料包**不會**被拒絕，仍會載入並自動啟用，log 也沒有任何訊息；`discoverPack` 只有在 `pack.mcmeta` 缺少或無效時才回傳 `null`。修正原本「版本不符會回傳 `null`」的說明與 Fallback 表
- 範本在 `getCompatibility()` 不是 `COMPATIBLE` 時記錄警告，伺服器升級超出 `max_format`（26.4 快照已是 125 以上）時提醒重新測試再調整範圍

### Added — paper-display-entities（registry 7.6.0，共 39 個技能）

- `paper-display-entities`（分類 `paper-display`）：`TextDisplay` 全息字、`ItemDisplay` 插值旋轉、只給單一玩家看的全息字；`Holograms` 以非持久化實體＋插件保存定義確保永遠只有一份：`ChunkLoadEvent` 重建、`EntitiesUnloadEvent` 移除、`EntitiesLoadEvent` 與生成前清掉 PDC 標記的殘留；範例含排行榜全息字與商店展示／任務標記
- 實機驗證（Paper 與 Folia 的 26.3、1.21.11）：區塊卸載後立刻重新載入時，Paper 丟棄了實體而 Folia 把同一個實體帶回來，因此範本在 `EntitiesUnloadEvent` 主動移除；重啟後持久化殘留被移除只剩一份；`setTeleportDuration` 超過 59 丟出 `IllegalArgumentException`

### Added — paper-folia-scheduler（registry 7.5.0，共 38 個技能）

- `paper-folia-scheduler`（新分類 `paper-threading`）：以 `RegionScheduler`、`EntityScheduler`（retired 回呼）、`GlobalRegionScheduler`、`AsyncScheduler` 取代 `BukkitScheduler`，同一份程式在 Paper 與 Folia 執行；`Tasks` 外觀類別把延遲限制在至少 1 tick、停用時取消重複任務；範例含移植對照表與 Folia 上的競技場倒數
- 實機驗證（Paper 與 Folia 的 26.3、1.21.11，同一個 jar）：Folia 上 `BukkitScheduler.runTask` 丟出 `UnsupportedOperationException`、`Entity#teleport` 即使移動 1 格也丟出「Must use teleportAsync while in region threading」；兩者延遲 0 都丟出 `IllegalArgumentException`；實體被移除時待執行任務改跑 `retired`；`teleportAsync` 後實體排程器在新位置的執行緒執行

### Fixed — paper-brigadier-command 1.0.1

- 實機測試發現：其他插件以 `Bukkit.dispatchCommand`／`Player#performCommand` 執行指令時，自訂參數型別 `convert` 丟出的 `CommandSyntaxException` 不會傳給執行者，而是包成 `CommandException` 丟給呼叫端（26.3、1.21.11 皆同）；Fallback 表新增此列。`requirePlayer` 說明補上 26.x 由 `getPlayerOrThrow()` 回覆原版訊息「A player is required to run this command here」

### Changed — 長範本拆到 template.md

- `paper-discord-bridge`：`SKILL.md` 由 2136 行縮為 176 行，完整範本（11 個類別、2 個 JUnit 測試、`config.yml`／`plugin.yml`）移到同目錄 `template.md`；`SKILL.md` 的 Code Template 改為「先讀 `template.md`」指示與檔案索引表。技能 ID、registry、網站頁面不變
- `scripts/extract-skill-java.mjs`：`SKILL.md` 與 `template.md` 合為同一組編譯；`scripts/sync-skill-references.mjs` 與 `skill-references` 測試也會掃描 `template.md` 的 `references/` 連結
- 其餘 7 個超過 800 行的技能同樣拆分（`SKILL.md` 行數 → 現在）：`paper-economy-ledger` 1458 → 176、`paper-combat-tag` 1295 → 155、`paper-disposable-world` 1293 → 162、`paper-packetevents-filter` 1058 → 159、`paper-softdepend-hook` 960 → 173、`paper-client-side-effects` 844 → 135、`paper-chest-gui` 814 → 163。規則類小節（Core Rules、The Listener Trap 等）留在 `SKILL.md`；examples.md 中「類別在 SKILL.md」的說明改指 `template.md`
- CLAUDE.md：新增長範本拆檔規則

### Changed — 說明技能更新方式

- README（8 種語言）與網站「開始使用」：補上 `npx skills check`、從 Release tag 安裝（`@v7.6.0`），並說明技能不會自動更新，`check` 比對的是 Git commit 而非版本號

## [7.4.0] - 2026-11-23

技能庫 registry 版本 `7.0.0` → `7.4.0`（7.1.0 paper-discord-bridge、7.2.0 目標版本改為 Paper 26.3 + 1.21.11、7.3.0 與 7.4.0 新增 26.x 技能）。共 37 個技能（NMS 16、Paper API 21）。

### Fixed — 文件與網站跟上 26.3 更新

- `nms-version-adapter` 範例：`adapter-v26_2` 模組誤用 26.3 dev bundle（26.3 更新時的批次替換造成），改回 `26.2.build.135-stable`；`adapter-v26_3` 由 beta 改為 `26.3.build.258-stable`
- `docs/paper-nms`：`bukkit-nms-bridge` 版本表改為 1.21.11／26.3；`entities` 補上 26.2 起的史萊姆系階層（`cubemob`、`AbstractCubeMob`）與 26.2 新增 Attribute、`KNOCKBACK_RESISTANCE` 新範圍；`packets` 新增「26.3 新增」封包表，並註明 26.3 的 `ClientboundAnimatePacket` 已沒有揮手動作（`PLATFORM.md` 同步）
- README（8 種語言）：Gradle 需求改為 9.7.1+；相容性表新增 Spigot 列與 `paper-world-clock` 僅 26.3 的例外
- 網站：頁尾版本改為 1.21.11 · 26.3；FAQ 新增「可以用在 Spigot 嗎？」並註明 world-clock 例外；`web/README.md` 依賴表改為實際套件（Next.js 16.4.6、unified／rehype／Shiki 管線），`npm audit` 0 個漏洞；新增技能步驟補上英文內文、平台數與像素字型；移除已無作用的 `postcss-selector-parser` override

### Added — paper-custom-recipes、paper-menu-type-gui、paper-datapack-bundling、paper-world-clock（registry 7.4.0，共 37 個技能）

- `paper-custom-recipes`（paper-gameplay）：有形狀／無形狀合成、`RecipeChoice.itemType`、`TransmuteRecipe` 升級保留附魔、26.3 `BrewingRecipe`（1.21.11 `PotionMix`）；26.3 改用 `addRecipes`／`removeRecipes` 與 `RecipeChoice.exactChoice`（舊寫法在 26.3 淘汰）。實機發現 `/minecraft:reload` 會清掉插件配方，範本在 `ServerResourcesReloadedEvent` 重新註冊
- `paper-menu-type-gui`（paper-ui）：MenuType 可攜式工作台、鐵砧（花費上限）、切石機等與自訂交易；依 Paper 原始碼說明方塊實體類介面沒有 `location` 時是不運作、不存檔的暫存方塊實體（需要玩家客戶端，未實機）
- `paper-datapack-bundling`（paper-data）：bootstrap 以 `DATAPACK_DISCOVERY` 從 jar 載入資料包並自動啟用（預設不啟用）、`pack.mcmeta` 範圍 1.21.11 = 94.1、26.3 = 121.0、依版本分資料夾
- `paper-world-clock`（paper-world，**僅 26.3**）：每個世界暫停、流速、固定時間與 `TimeSkipEvent` 時間鎖；實機確認時鐘狀態每個世界獨立且重啟後保留、地獄沒有時鐘
- 三個可實機的技能在 Paper 26.3 build 258 驗證 27 項（含真實釀造台、重啟、reload）；四個技能皆通過 1.21.11／26.3 編譯（`paper-world-clock` 只編譯 26.3）
- registry、`.claude/skills/`、網站頁（繁中＋英文）、README 目錄（8 種語言）、`PLATFORM.md` 技能清單、CLAUDE.md、測試、像素字型子集同步更新

### Added — paper-registry-events、paper-data-components（registry 7.3.0，共 33 個技能）

- 新技能 `paper-registry-events`（paper-gameplay）：在 `PluginBootstrap` 以 `RegistryEvents` 新增自訂附魔（吸血）與傷害類型（流血）、用 `entryAdd` + `filter` 修改原版項目（鋒利上限 6）、用 `LifecycleEvents.TAGS.postFlatten` 加入附魔台／交易／`bypasses_armor` 標籤，執行期以 `RegistryAccess` 取回；附 1.21.11／26.3 可用註冊表對照表。已在 Paper 26.3 實機驗證 18 項（含 `/minecraft:reload` 後標籤仍在、流血對全套鑽石裝造成完整傷害）
- 新技能 `paper-data-components`（paper-gameplay）：Paper Data Component API 自訂物品（食物＋可食用效果、武器屬性、滑翔、提示框、冷卻），`setData`／`unsetData`／`resetData` 與原型值、PDC id 識別、`matchesWithoutData` 忽略耐久比對；附 1.21.11 → 26.3 元件增刪表。已在 Paper 26.3 實機驗證 27 項
- `nms-data-component`、`nms-custom-menu`、`nms-reflection-bridge` 調整觸發關鍵字，一般需求改由 Paper API 技能（`paper-data-components`、`paper-chest-gui`）命中；`nms-reflection-bridge` 說明改為以 Spigot／26.1 以前伺服器相容為主要用途
- registry、`.claude/skills/`、網站頁（繁中＋英文）、README 目錄（8 種語言）、`PLATFORM.md` 技能清單與技能數量同步更新；像素字型子集重新產生

### Security — 升級 Next.js 至 16.4.6

- Web 依賴 Next.js 16.4.0 → 16.4.6（`npm audit`：16.0.0–16.4.4 受影響，含 GHSA-2464-fhr4-w9xw 圖片最佳化 RCE、GHSA-p3m5-59mp-jv5r、GHSA-673q-mjm6-r5xr 等）；升級前 `next build` 會因 SecurityFatalError 中止，升級後 tsc、測試、靜態匯出皆通過

### Changed — 目標版本改為 Paper 26.3 + 1.21.11（registry 7.2.0）

- 驗證目標由 26.2／1.21.11 改為 **26.3／1.21.11**：dev bundle／paper-api `26.3.build.258-stable`、`api-version: '26.3'`、Javadoc 連結、CI matrix、`verify/`、抽取腳本預設版本同步更新；26.2 不再驗證（`PLATFORM.md` 列出 26.2 → 26.3 的差異）
- 建置基準改為 Gradle 9.7.1+（paperweight userdev 2.0.0-beta.24 的最低需求；原寫 8.11.2+ 有誤）
- `verify/` 編譯改開 `-Xlint:deprecation,removal`；26.3 與 1.21.11 皆零錯誤、零淘汰警告
- 每個 `SKILL.md` 與網站頁新增 **Spigot** 相容性（僅 Paper／核心可移植／Spigot 可用），`PLATFORM.md` 新增 Spigot 相容段落（對照 Spigot-API 26.3 Javadoc）

### Fixed — 26.3 不相容與淘汰 API

- `nms-fake-player`：26.3 移除 `LivingEntity#swing(InteractionHand)`，改用 `swing(hand, SwingAnimation.DEFAULT, false)`（26.3 原本編譯失敗）
- `nms-packet-interceptor`：26.3 以 `ServerboundPunchPacket` 取代 `ServerboundSwingPacket`
- `paper-combat-tag`：`PotionEffectTypeCategory`（26.3 標記 for removal）改用 `PotionEffectType#getEffectCategory()`
- `paper-chest-gui`：移除 `InventoryAction.HOTBAR_MOVE_AND_READD`；`ItemFlag.HIDE_ADDITIONAL_TOOLTIP` 改用 `TOOLTIP_DISPLAY` 資料元件
- `paper-disposable-world`：移除無作用的 `keepSpawnLoaded`、`shouldGenerateBedrock`；`Block#getBlockKey` 改為自行打包座標
- `paper-disposable-world`：修正 26.x 存檔路徑。26.x 把 `WorldCreator` 建立的世界存在 `<主世界>/dimensions/minecraft/<名稱>/`，沒有 `level.dat`，世界 UUID 改存在 `data/paper/metadata.dat`；原範本照舊版結構去世界容器找資料，導致崩潰殘留永遠清不掉、從 26.x 世界做的範本一律被拒。改為 `WorldFolders.dataRoot` 依版本決定路徑，範本以 `region/` 判斷，複製時略過 UUID 檔，並改用 `.copying` / `.deleting` 原子改名取代「`level.dat` 最後寫／最後刪」。已在 Paper 26.3（build 258）實機驗證 18 項檢查
- `paper-client-side-effects`：`WorldBorder#setSize(double, long)` 改用 `changeSize(double, long)`
- `docs/paper-nms/packets.md`：`ClientboundExplodePacket` 補上 26.3 新增的 `playSound` 參數；揮手封包改寫為 26.3／1.21.11 兩版

### Added — 26.3 新內容

- `paper-client-side-effects` 範例 4：26.3 `Player#postEffects()` 畫面後製效果（會存進玩家資料，需自行移除）
- `nms-data-component`：26.2 → 26.3 元件增刪表（由兩版 dev bundle 比對），並說明優先使用 Paper Data Component API

### Added — paper-discord-bridge（registry 7.1.0，共 31 個技能）

- 新技能 `paper-discord-bridge`（paper-integration）：只用 JDK `HttpClient`／`WebSocket` 的 Discord 雙向聊天橋接，不需 JDA 或 DiscordSRV。遊戲 → Discord 以 webhook 佇列送出（daemon 執行緒、429 照 `Retry-After` 重送一次、`allowed_mentions` 為空、Markdown／提及跳脫）；Discord → 遊戲以純邏輯 Gateway 狀態機（HELLO、抖動心跳、IDENTIFY／RESUME、op 7／9、致命關閉碼、退避）在單一執行緒運作，入站回主執行緒、經 `AccountLinks` 檢查後送進聊天；token 與 webhook 網址不進 log
- 兩種用法：只送出（webhook，無 bot）與雙向（bot token + Message Content Intent）；examples 含死亡／成就公告、僅限已連結帳號發言、管理員頻道
- 改寫自 Bydsmp 的 DiscordBridge 插件，Bydsmp 專屬依賴改為可替換介面
- registry、`.claude/skills/`、網站頁（繁中＋英文）、README 目錄（8 種語言）與技能數量同步更新；像素字型子集重新產生

### Changed — 技能內文改為英文

- 30 個技能的 `SKILL.md`、`examples.md` 內文、程式碼註解與字串改為英文；frontmatter `description` 與觸發關鍵字（Triggers 段落）維持中英並陳，中文提問仍可觸發。逐檔比對確認程式碼未變動（只改註解與字串），並通過 26.2／1.21.11 編譯
- `Skills/paper-*/PLATFORM.md` 與 `Skills/_shared/*.md` 改為英文（`references/` 隨之更新）；原中文版移至 `web/data/docs/zh/`，網站繁中頁面不變
- 網站文件載入改為依 `registry.ts` 的 `sourceLang` 選擇來源或翻譯（`docs/paper-nms/` 仍以中文為來源）

### Added — 範本編譯 CI

- `scripts/extract-skill-java.mjs`：從 SKILL.md／examples.md 抽出完整 Java 檔（含 `package`），依目標版本套用 `// @1.21.11:` 與 `// @only`；Paper API 技能若 import NMS 直接失敗
- `verify/`：Gradle 9.8.1 + Paperweight 專案，每個技能（與其 examples）各自一個 source set，對 26.2（JDK 25）與 1.21.11（JDK 21）dev bundle 加上軟依賴、JUnit API 編譯
- `.github/workflows/skills-compile.yml`：改到 `Skills/`、`verify/` 時於 PR 與 main 執行雙版本編譯；README 加上狀態徽章
- 提交 `web/AGENTS.md`（`next dev` 產生的 Next.js 16 代理提示）

### Removed — 歷史殘留

- 刪除不再維護的 `.cursor/`（舊版 Cursor 規則與 8 個早期技能）
- 刪除 `docs/` 下舊的四平台文件（`paper/`、`purpur/`、`velocity/`、`waterfall/`、`CONVENTIONS.md`、`README.md`）；內容過時（如已棄用的 `com.github.johnrengelman.shadow`），且未被網站或技能引用。NMS 速查表 `docs/paper-nms/` 保留

### Added — `npx skills add` 安裝

- 支援 [skills CLI](https://github.com/vercel-labs/skills)：`npx skills add MrPippi/MJP-Paper-Skills`（可用 `--skill <id>` 只裝單一技能）
- 每個技能新增 `references/`，內附該技能需要的 `PLATFORM.md` 與執行緒／命名規則副本，單獨安裝也完整可用；由 `scripts/sync-skill-references.mjs` 產生，`web/tests/skill-references.test.ts` 檢查是否同步
- `SKILL.md`／`examples.md` 中指向技能資料夾外的連結（`../../_shared/…`、`Skills/paper-*/PLATFORM.md`）改為 `references/<檔名>`
- README（8 種語言）與網站「開始使用」、首頁終端機改以 `npx skills add` 為主要安裝方式，手動複製收合為備選

### Changed — 專案改名與定位

- 專案更名 **MJP-Claude-Skills → MJP-Paper-Skills**；目標使用者擴大到任何支援 Agent Skills（`SKILL.md`）的 AI 編碼工具（Claude Code、OpenAI Codex、Cursor、GitHub Copilot、Gemini CLI…），不再限定 Claude Code
- README（8 種語言）：快速開始改為各工具的 Skills 目錄對照，並提供不支援 Agent Skills 時的 `AGENTS.md` 寫法；30 列 Skills 表格改為摘要加網站目錄連結
- 網站文案、標題、站名同步更新
- 移除不再使用的 `web/vercel.json`（改由 GitHub Pages 部署）


### Web（網站重新設計）

#### Changed
- 改為文件中心架構：`/docs`（總覽、開始使用、平台、核心概念、Skills、NMS 速查表），三欄版面（側欄導覽／內文／本頁目錄）
- 視覺改為 Claude 風格：淺色象牙白 + 陶土橘、深色暖炭，跟隨系統並可手動切換；Source Serif 標題、Silkscreen 像素字點綴
- Minecraft 點綴：SVG 像素圖示（分類、平台）、首頁像素地景、像素按鈕陰影與分隔線；可在 `web/config/mc-assets.ts` 換成遊戲截圖與物品圖
- 程式碼區塊改為建置時 Shiki 雙主題高亮（零執行時高亮 JS），附語言標籤與複製鈕
- 搜尋同時涵蓋 Skills 與文件頁；技能列表支援 `?platform=`、`?category=` 篩選

#### Fixed
- 切換語言後首頁「三步驟」永遠透明：步驟用標題當 React key，換語言時元素被替換而沒被捲動進場監看；改用穩定 key，並以 MutationObserver 監看之後新增的進場元素
- 捲動進場提早 20% 觸發、已捲過的元素直接顯示，快速捲動與整頁截圖不再拍到空白；列印時強制顯示全部內容
- 首頁終端機最後一行被打字動畫的 `clip-path` 裁掉（`generatec`）：改為可換行，動畫結束不再裁切

#### Added
- 動態效果：首頁終端機逐行打字、雲朵飄移、太陽／月亮浮動、樹葉搖曳、花粉／螢火蟲；捲動進場；卡片 hover 物品彈跳與格子高亮；複製成功彈跳；主要按鈕經驗值球粒子；主題切換圓形日夜過場。全部遵守 `prefers-reduced-motion`
- 像素字型改為俐方體 11 號（Cubic 11，OFL）子集（約 630 字、28 KB），中英文點綴文字一致像素化；取代只有拉丁字母的 Silkscreen；產生腳本 `web/scripts/pixel-font.py`
- 原版材質（26.3 資源包）：13 個物品圖示、首頁方塊地景改用真實貼圖，圖示外框改為物品欄格子；擷取腳本 `web/scripts/mc-art.py`
- `Skills/*/PLATFORM.md`、`Skills/_shared/*.md`、`docs/paper-nms/*.md` 直接渲染為網站頁面（單一來源，不複製）

#### Deprecated
- 舊網址 `/skills/*`、`/categories/*`、`/guide` 改為轉址頁（noindex），導向新路由

## [7.0.0] - 2026-10-09

技能庫 registry 版本 `6.0.0` → `7.0.0`（major：目標平台改為 Paper 1.21.11／26.2、範本 API 不相容變更、新增 `paper-api` 平台）。共 30 個技能。

### Paper API 技能（PR #16）

依 BlockoSMP 與 Bydsmp 插件集的實際模式新增技能；全部範本、examples 中的完整類別與 JUnit 測試，都對 Paper **1.21.11** 與 **26.2** 實際編譯，測試實際執行。

#### Added

- **Paper API 技能平台**：`Skills/paper/`、`Skills/paper-api/PLATFORM.md`（paper-api compileOnly、軟依賴座標）、`Skills/_shared/paper-threading.md`、registry `paper-api` 平台
- 14 個 Paper API 技能：`paper-dialog-ui`、`paper-chest-gui`、`paper-sqlite-repository`、`paper-config-lang`、`paper-service-api`、`paper-softdepend-hook`、`paper-embedded-http`、`paper-packetevents-filter`、`paper-client-side-effects`、`paper-combat-tag`、`paper-safe-teleport`、`paper-economy-ledger`、`paper-brigadier-command`、`paper-disposable-world`
- NMS 技能 `nms-fake-player`：沒有客戶端的 `ServerPlayer` 假玩家（機器人），NMS 限定單一套件、版本不符時只停用該功能
- 網站新增 15 個技能頁、NMS／Paper 分類圖示

#### Changed

- `nms-packet-interceptor`、`nms-packet-sender`、`nms-custom-menu`、`nms-player-profile`、`nms-custom-entity` 新增「替代方案／相關技能」段落（優先使用 Paper API、PacketEvents、Dialog）
- `Skills/paper-nms/PLATFORM.md` 新增「NMS 隔離與版本守門」規範
- CLAUDE.md、README（8 種語言）、網站文案改為「NMS + Paper API」兩大類，共 30 個技能
- Web 測試改為依資料動態計算數量；搜尋測試只鎖定必含結果

### 依賴升級、範本修正與 1.21.11／26.2 雙版本（PR #14、#15、#17）

涵蓋 PR [#14](https://github.com/MrPippi/MJP-Claude-Skills/pull/14)（依賴升級、安全修補、範本修正）與
PR [#15](https://github.com/MrPippi/MJP-Claude-Skills/pull/15)（移植至 Paper 26.2）。

#### ⚠️ Breaking

- **目標平台由 Minecraft 1.21 – 1.21.3 改為 Paper 1.21.11 與 26.2 雙版本**（#15）
  - 所有範本同時對 `1.21.11-R0.1-SNAPSHOT`（Java 21）與 `26.2.build.132-stable`（Java 25）編譯驗證；預設寫 26.2 API，1.21.11 不同處以行尾 `// @1.21.11:` 或區塊 `// @only <版本>` 標註
  - 26.x dev bundle 版本格式為 `<mc>.build.<n>-<channel>`
  - Minecraft 26.1 起原版不再混淆；文件改稱「Mojang 官方名稱」，Spigot 命名的外掛在 26.x 無法執行
  - 1.21.x 版範本不再維護，保留於 git 歷史
- **範本 API 跟隨 26.x 變更**（#15），既有依 1.21 範本產生的程式碼需比對調整：
  - `ResourceLocation` → `Identifier`；`EntityType.XXX` → `EntityTypes.XXX`；`Entity.moveTo()` → `snapTo()`；`Level.isClientSide` → `isClientSide()`
  - BlockEntity／Entity 序列化改用 `ValueOutput` / `ValueInput`；`CompoundTag.getXxx()` 回傳 `Optional`
  - `Component.Serializer` 移除，改用 `PaperAdventure.asVanilla()` / `asAdventure()`
  - authlib `GameProfile` 改為 record（`id()` / `name()` / `properties()`）；profile 查詢改用 `MinecraftServer.services()`
  - `ServerBossEvent` 建構子需 UUID；粒子封包新增 `alwaysShow`；`DiscardedPayload(Identifier, byte[])`
  - `DataComponents.UNBREAKABLE` 為 `Unit`（提示顯示改由 `TOOLTIP_DISPLAY` 控制）；`CustomModelData` 改為清單，`ItemComponentUtil.getCustomModelData()` 回傳 `Optional<Float>`
  - `nms-version-adapter` 範例改為 `V26_2` / `V26_3` adapter，版本偵測改比對 `major.minor`
- `AttributeUtil.removeModifier(..., UUID)` 已移除，modifier id 一律為 `Identifier`（#14）
- `ScoreboardManager.apply()` / `setLine()` / `removeLine()` / `remove()` 現在會實際送出計分板封包（原本 `apply()` 不會讓 sidebar 顯示）（#14）

#### Added

- `CustomMenuHolder` 範本：作為 container owner，讓 `InventoryClickEvent` 能辨識自訂 GUI；`CustomMenu` 新增 `(syncId, inventory, CustomMenuHolder)` 建構子（#14）
- Web：以 `node:test` + `tsx` 撰寫的 characterization tests（`npm test`），CI 於 push 與 PR 執行（新增 `.github/workflows/ci.yml`）（#14）
- `CHANGELOG.md`；README 新增依賴說明
- 多語 README：简体中文、日本語、한국어、Español、Português (BR)、Русский，各 README 頂端提供語言切換列

#### Changed

- 所有 SKILL.md 範本 class 經 dev bundle 實際編譯驗證（26.2：42 個 class 0 錯誤）；docs／examples 片段經自動包裝編譯檢查（#14、#15）
- `Skills/paper-nms/PLATFORM.md`：版本對照表、`api-version: '26.2'`、Javadoc 26.2、1.21 → 26.x 遷移重點（#15）
- Paperweight userdev 1.7.2 → `2.0.0-beta.24`（需 Gradle 8.11.2+）（#14）
- 10 個先前僅存在 `Skills/` 的技能同步至 `.claude/skills/`；CLAUDE.md 移除不存在的 `AGENTS.md` / `.agents/` 描述（#14）
- Web 依賴：Next.js 16.1.6 → 16.4.0、React 19.2.3 → 19.3.0、TypeScript 5.9.3 → 6.0.3、Tailwind 4.2 → 4.3.3、fuse.js 7.1 → 7.5、`@types/node` ^20 → ^24（#14）
- CI：Node 20 → 24；GitHub Actions 升至 checkout@v7、setup-node@v7、configure-pages@v6、cache@v6、upload-pages-artifact@v5、deploy-pages@v5（#14）
- robots.txt / sitemap.xml 統一由 `app/robots.ts`、`app/sitemap.ts` 產生，sitemap 新增 `/guide`（#14）
- Web 技能頁的範例程式碼對齊範本實際 API（#14、#15）

#### Fixed

- 範本 import 不存在的 `org.bukkit.craftbukkit.v1_21_R1`（Paper 1.20.5+ 已無版本號 relocation）（#14）
- 物品 NBT 改用 `DataComponents.CUSTOM_DATA`；玩家頭顱改用 `DataComponents.PROFILE`（#14）
- `nms-reflection-bridge`：`MethodHandleCache` 會往父類查找方法／欄位（原本 `send()` 在執行期找不到）（#14）
- PLATFORM.md 範本無條件 `dependsOn 'shadowJar'` 導致未套用 shadow 時 `assemble` 失敗（#14）
- `vercel.json` 的 `outputDirectory` 改為 `out`（#14）
- 文件中錯誤的類名與 API：`ClientboundExplodePacket`、`ClientboundDisconnectPacket` 套件、`CraftItemStack.unwrap()`、`ServerboundInteractPacket` 等（#14、#15）

#### Security

- 修補 Next.js critical（request smuggling 等）與 sharp、postcss、js-yaml、nanoid、source-map-js 等 high／moderate 漏洞；`npm audit` 由 12 個（1 critical）降至 4 個 moderate（`sprintf-js`，上游無修補）（#14）
- 技能 Markdown 改用 remark-html 預設 sanitize；`getSkillBySlug` 只接受 kebab-case slug，防止路徑穿越（#14）

#### Removed

- 未使用的依賴：`rehype-autolink-headings`、`rehype-highlight`、`rehype-slug`、`reading-time`（#14）
- `web/scripts/generate-static-metadata.ts` 與提交在 repo 中的 `public/robots.txt`、`public/sitemap.xml`（#14）

## [6.0.0] - 2026-05-01

### Added

- 新增 10 個 NMS 技能（nbt-manipulation、custom-menu、scoreboard、player-profile、particle-effect、attribute-modifier、block-entity、data-component、chunk-access、boss-event），共 15 個（PR #12）
- Web：zh-TW / EN 語言切換、英文標題翻譯與樣式更新（PR #13，2026-05-23，未變更 registry 版號）
