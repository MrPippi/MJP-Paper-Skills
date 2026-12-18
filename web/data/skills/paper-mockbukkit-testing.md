---
id: paper-mockbukkit-testing
title: Paper MockBukkit Testing
titleZh: Paper 插件測試（MockBukkit）
description: Test Paper plugins with JUnit and MockBukkit, no server needed - load the plugin, simulate joins, commands, chest GUI clicks, ticks, permissions and a controllable clock, with a guard against unimplemented APIs that silently skip tests. The tests run on 26.3 and 1.21.11.
descriptionZh: 用 JUnit 與 MockBukkit 測試 Paper 插件，不用開伺服器：載入插件、模擬玩家進服、指令、箱子 GUI 點擊、推進 tick、權限與自訂時鐘；碰到 MockBukkit 不支援的 API 時直接失敗，不會被跳過。測試在 26.3 與 1.21.11 都實際執行。
version: "1.0.1"
status: active
category: paper-testing
categoryLabel: Paper 測試
categoryLabelEn: Paper Testing
tags: [paper-api, testing, junit, mockbukkit]
triggerKeywords:
  - "插件測試"
  - "unit test plugin"
  - "MockBukkit"
  - "ServerMock"
  - "PlayerMock"
  - "模擬玩家"
  - "測試 GUI 點擊"
  - "performTicks"
  - "UnimplementedOperationException"
  - "JUnit 測試 Paper"
  - "測試指令"
  - "測試排程器"
  - "測試被跳過"
updatedAt: "2026-12-18"
githubPath: Skills/paper/paper-mockbukkit-testing/SKILL.md
featured: false
---

# Paper MockBukkit Testing

## 目的

MockBukkit 用記憶體裡的假伺服器取代 Bukkit，讓插件在 JUnit 測試中執行：啟用插件、加入玩家、下指令、點選單、推進 40 tick，再檢查結果。幾秒就跑完，不需要 EULA、連接埠或客戶端。

它是重新實作，不是真的伺服器。依要測的東西選最便宜的測試：

| 要測的程式 | 用什麼測 |
|------|------|
| 規則、計算、解析、冷卻（不碰 `org.bukkit`） | 純 JUnit，邏輯盡量放這裡 |
| 事件、指令、選單、排程、權限、PDC | MockBukkit（本技能） |
| NMS、封包、資料包、bootstrap 註冊的內容、世界生成、物理 | 真的 Paper 伺服器 |

最常踩到的四件事（兩版都重現過）：

| 行為 | 結果 |
|------|------|
| `MockBukkit.load` 會產生主類別的**子類別** | 主類別是 `final` 就直接失敗；只需拿掉主類別的 `final` |
| 掃描 `@EventHandler` 的對象是那個子類別 | **主類別裡**不是 `public` 的事件方法不會註冊，也沒有錯誤；獨立的監聽器類別不受影響 |
| 未實作的 API 丟出 `UnimplementedOperationException` | JUnit 當成**跳過，建置仍顯示成功**；用 `FailOnUnimplemented` 改為失敗 |
| 事件、指令、同步任務的例外會丟回測試 | 測試會失敗；真的伺服器只會記錄錯誤 |

---

## 平台需求

| Paper | 套件 | Java |
|------|------|------|
| 26.3（build 277） | `org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1` | 25 |
| 1.21.11 | `org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3`（沒有 `v1.21.11` 這個套件） | 21 |

- 範本與範例的測試在兩版都**實際執行**，不只編譯，兩版同一份原始碼
- MockBukkit 不會帶入 `paper-api`，要自己宣告，而且和插件編譯用的版本相同；升級時兩者一起升
- 使用 JUnit 6（`junit-bom:6.1.3`），不要搭配 JUnit 5 的引擎

---

## 產生的代碼

### build.gradle

```groovy
dependencies {
    testImplementation 'io.papermc.paper:paper-api:26.3.build.277-stable'      // 與 compileOnly 同版
    testImplementation 'org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1'    // 1.21.11：mockbukkit-v1.21:4.116.3
    testImplementation platform('org.junit:junit-bom:6.1.3')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}
```

### KitPluginTest.java

```java
@ExtendWith(FailOnUnimplemented.class)
class KitPluginTest {

    private final MutableClock clock = new MutableClock();
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(KitPlugin.class, clock);    // 額外參數交給 protected 建構子
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();                        // 也會丟出非同步任務的例外
    }

    @Test
    void secondClaimWaitsForTheCooldown() {
        PlayerMock player = server.addPlayer();
        clickClaim(player);
        player.getInventory().clear();

        clock.advance(Duration.ofHours(23));
        clickClaim(player);
        assertFalse(player.getInventory().contains(Material.BREAD));
    }
}
```

---

## 規則

- 主類別不可為 `final`；想保留 `final` 就不要載入它，改用 `MockBukkit.createMockPlugin()` 註冊監聽器與服務
- 每個 MockBukkit 測試類別都加 `@ExtendWith(FailOnUnimplemented.class)`
- `unmock()` 一律放在 `@AfterEach`
- 排程任務只在 `server.getScheduler().performTicks(n)` 裡執行；非同步工作要邊 tick 邊等待並設期限
- 時間用注入的 `Clock` 控制，tick 不會推進它
- 模擬玩家操作用 `PlayerSimulation`；`PlayerMock` 上的同名方法已標成即將移除
- 權限用 `addAttachment` 逐項給；`setOp(true)` 會掩蓋漏掉的權限檢查
- `teleportAsync`、`getChunkAtAsync`、`getAdvancement`、`setResourcePack` 未實作：包在小介面後面，測試周圍的判斷
- 背包滿時 MockBukkit 的 `addItem` 會放進盔甲欄（Paper 不會）；空位用 `getStorageContents()` 判斷
- 風險高的流程仍要在真的伺服器上測一次
