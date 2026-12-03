---
id: paper-resource-pack
title: Paper Resource Pack
titleZh: Paper 伺服器資源包
description: Paper server resource packs - send them during the configuration phase and wait until they are loaded before the player joins, multiple packs with stable UUIDs and SHA-1, ResourcePackCallback status, disconnect on decline or failure, in-game reload and per-minigame packs.
descriptionZh: Paper 伺服器資源包：在設定階段送出並等載入完成才讓玩家進服，多個資源包、固定 UUID 與 SHA-1、以 ResourcePackCallback 追蹤狀態、拒絕或下載失敗時中斷連線、遊戲中重新載入與小遊戲專用資源包。
version: "1.0.0"
status: active
category: paper-network
categoryLabel: Paper 網路
categoryLabelEn: Paper Network
tags: [paper-api, resource-pack, configuration-phase, adventure]
triggerKeywords:
  - "資源包"
  - "resource pack"
  - "材質包"
  - "強制資源包"
  - "ResourcePackRequest"
  - "sendResourcePacks"
  - "PlayerResourcePackStatusEvent"
  - "AsyncPlayerConnectionConfigureEvent"
updatedAt: "2026-12-03"
githubPath: Skills/paper/paper-resource-pack/SKILL.md
featured: false
---

# Paper Resource Pack

## 目的

1.20.3 起伺服器可以在客戶端還在**設定階段**（玩家尚未進入世界）時送出資源包。在這裡送，玩家只看到一次載入畫面，進服時資源包已經套用：沒有遊戲中重新載入、沒有材質突然換掉、自訂物品不會先顯示錯誤的樣子。

伺服器的行為（讀 Paper 26.3 build 273 原始碼）：

| 行為 | 說明 |
|------|------|
| `AsyncPlayerConnectionConfigureEvent` | 每個連線在虛擬執行緒上觸發；所有 handler 回傳前設定階段不會結束，**在 handler 裡阻塞等待就會讓客戶端停在載入畫面** |
| 設定階段的回應 | 只呼叫請求的 Adventure `ResourcePackCallback`；**不會**觸發 `PlayerResourcePackStatusEvent`（還沒有 `Player`） |
| 遊戲中的回應 | 先呼叫 callback，再觸發 `PlayerResourcePackStatusEvent` |
| `required(true)` | 只改變客戶端提示；伺服器只對 `server.properties` 的資源包在拒絕時踢人，插件的資源包要自己處理 |
| 雜湊 | 最多 40 字元（SHA-1）；更長會丟 `IllegalArgumentException` |

---

## 平台需求

- Paper 1.21.11 / 26.3：`AsyncPlayerConnectionConfigureEvent`、`PlayerConfigurationConnection`、Adventure `ResourcePackRequest`／`ResourcePackCallback` 兩版簽名相同；兩版皆經編譯驗證
- 需要玩家連線，沒有實機自動測試
- **Spigot**：沒有設定階段事件也沒有 Adventure；進服後用 `Player#addResourcePack`

---

## 產生的代碼

### PackDelivery.java（設定階段送出並等待）

```java
@EventHandler
public void onConfigure(AsyncPlayerConnectionConfigureEvent event) {   // 虛擬執行緒，可以阻塞
    PlayerConfigurationConnection connection = event.getConnection();
    connection.getAudience().sendResourcePacks(request(current, (packId, status, audience) -> {
        if (!status.intermediate()) {
            results.get(packId).complete(status);                       // SUCCESSFULLY_LOADED、DECLINED…
        }
    }));
    awaitAll(results);                                                  // 最多 2 分鐘，客戶端停在載入畫面
    if (pack.required() && status != ResourcePackStatus.SUCCESSFULLY_LOADED) {
        connection.disconnect(refusal(status));                         // 進服前就中斷
    }
}
```

### PackSpec.java（固定 UUID）

```java
public static UUID idFor(String name) {    // 同名永遠同一個 UUID：重送時取代，不會疊兩份
    return UUID.nameUUIDFromBytes(("resource-pack:" + name).getBytes(StandardCharsets.UTF_8));
}
```

---

## 規則

- 在 `AsyncPlayerConnectionConfigureEvent` 送出並等待，不要在 `PlayerJoinEvent` 送；設定階段只能用 `getConnection()`（profile、audience、disconnect），不能碰世界
- 等待要有上限，客戶端不回應時才不會永遠卡住
- 狀態用請求的 callback 追蹤；`PlayerResourcePackStatusEvent` 只在遊戲階段觸發
- 「必須」的資源包要自己在拒絕或失敗時中斷連線
- UUID 由名稱產生；更新內容時保留名稱、換檔案與 SHA-1，`replace(true)` 會移除清單外的舊資源包
- SHA-1 必須是實際提供的檔案；網址要是直接下載連結（不是 Dropbox／Google Drive 頁面）
- 小遊戲資源包用 `ResourcePackRequest.addingRequest` 加掛、`removeResourcePacks(id)` 移除，不影響主資源包
- 雜湊或下載檔案是阻塞 I/O，不可在 tick 執行緒做
