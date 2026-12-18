---
id: paper-proxy-messaging
title: Paper Proxy Messaging
titleZh: Paper 代理伺服器訊息
description: Plugin messaging with BungeeCord and Velocity proxies on the BungeeCord channel - Connect, PlayerCount, GetServers, GetServer and Forward for cross-server data, a connected player as carrier, responses matched to CompletableFutures with timeouts, and forwarded data treated as untrusted.
descriptionZh: 以 BungeeCord 頻道與 BungeeCord／Velocity 代理溝通：Connect 傳送、PlayerCount、GetServers、GetServer、Forward 跨伺服器自訂資料；需要線上玩家當載體、回應以 CompletableFuture 配對並逾時、轉發資料視為不可信。
version: "2.0.0"
status: active
category: paper-integration
categoryLabel: Paper 整合
categoryLabelEn: Paper Integration
tags: [paper-api, bungeecord, velocity, plugin-messaging, cross-server]
triggerKeywords:
  - "BungeeCord 頻道"
  - "plugin messaging"
  - "跨伺服器"
  - "cross-server"
  - "傳送到其他伺服器"
  - "PlayerCount"
  - "Velocity 訊息"
  - "全網廣播"
updatedAt: "2026-12-18"
githubPath: Skills/paper/paper-proxy-messaging/SKILL.md
featured: false
---

# Paper Proxy Messaging

## 目的

BungeeCord 或 Velocity 後面的子伺服器透過 `BungeeCord` 頻道的 plugin message 和代理溝通：把玩家傳到其他伺服器、問某台有幾人、列出伺服器、把自訂資料轉給其他子伺服器。這套協定很舊，很多失敗都沒有錯誤訊息：

| 陷阱 | 說明 |
|------|------|
| 需要玩家 | plugin message 走玩家的連線；沒人在線就無法送也無法收 |
| 靜默丟棄 | Paper 只在連線已註冊的頻道上送出（`CraftPlayer#sendPluginMessage` 檢查 `channels()`）；代理會替玩家註冊 `bungeecord:main`。沒走代理、或 Velocity 的 `bungee-plugin-message-channel = false`，訊息全被丟掉且沒有錯誤 |
| 沒有請求編號 | 回應只有子頻道與參數，要自己配對（`PlayerCount` 依伺服器名稱）並設逾時 |
| `ALL` 不含自己 | `Forward` 到 `ALL` 只送到其他伺服器；目標伺服器沒有玩家就收不到 |

**客戶端可以偽造 plugin message。** Paper 會把序列化的自訂封包交給所有註冊該頻道的插件，不會檢查是否來自代理。改過的客戶端能送出假的轉發訊息與假的回應（偽造的 `PlayerCount` 會用任意值完成等待中的 future）。因此範本替轉發資料簽章（HMAC＋時間戳，密鑰放 `config.yml`），密鑰缺少、太短或仍是預設值時就關閉轉發；回應無法簽章，只能用於顯示。

Paper 的 `StandardMessenger` 會把 `BungeeCord` 與 `bungeecord:main` 互相轉換，插件照用 `BungeeCord`；收到的訊息在處理封包的執行緒（Paper 上是主執行緒）分派。

---

## 平台需求

- Paper 1.21.11 / 26.3：`Messenger`、`PluginMessageListener` 兩版簽名相同；兩版皆經編譯驗證
- Velocity 要在 `velocity.toml` 開 `bungee-plugin-message-channel = true`
- 不走代理時，`Player#transfer(host, port)`（1.20.5+）可以直接把玩家轉到另一台（目標要開 `accepts-transfers=true`）
- 需要代理與玩家，沒有實機自動測試

---

## 產生的代碼

### ProxyMessenger.java（請求與回應配對）

```java
public CompletableFuture<Integer> playerCount(String server) {
    return request("PlayerCount:" + server, encode("PlayerCount", server))   // 依伺服器名稱配對
            .thenApply(r -> Integer.parseInt(r[1]));
}

private CompletableFuture<String[]> request(String key, byte[] data) {
    Optional<? extends Player> carrier = carrier();                         // 任一位線上玩家
    if (carrier.isEmpty()) {
        return CompletableFuture.failedFuture(new NoCarrierException());
    }
    // 依 key 排隊，最舊的先完成；5 秒逾時
    ...
}
```

### 回到主執行緒

```java
messenger.playerCount("survival").whenCompleteAsync((count, error) -> {
    // 逾時、沒人在線或名稱錯誤時 error 不為 null
}, messenger.sync());   // 主執行緒（Folia：全域區域）
```

---

## 規則

- 頻道名稱用 `BungeeCord`；Velocity 要開 `bungee-plugin-message-channel`
- 沒人在線時請求會失敗：準備快取值或改用資料庫
- 回應依子頻道與參數配對，一律設逾時；逾時的 future 在 JDK 計時器執行緒完成，碰世界前用 `whenCompleteAsync(..., sync())` 回主執行緒
- 自訂資料用 `Forward`，子頻道加命名空間（`example:announce`），長度上限 32767 位元組
- `ALL` 不含發送的伺服器，本地要自己套用；需要可靠送達的資料（購買、封禁）存資料庫
- 轉發資料以 HMAC-SHA256 簽章（涵蓋子頻道、時間戳與內容；固定時間比對、30 秒視窗，視窗內仍可重放，需要時加隨機 id），處理器只收到驗證通過的訊息；仍要檢查每個欄位與長度，不要從轉發文字執行指令
- 回應（`PlayerCount`、`GetServers`、`GetServer`）任何客戶端都能偽造，不要用它做安全判斷
- `onPluginMessageReceived` 的 `player` 是載體連線，不是訊息所指的玩家
