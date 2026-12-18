---
id: nms-packet-interceptor
title: NMS Packet Interceptor
titleZh: NMS 封包攔截器
description: Inject a custom ChannelDuplexHandler into the Netty pipeline to intercept and modify Clientbound and Serverbound NMS packets.
descriptionZh: 透過 Netty ChannelDuplexHandler 注入玩家連線管線，攔截或修改 Clientbound 與 Serverbound 封包。
version: "1.2.0"
status: active
category: nms-packet
categoryLabel: NMS 封包
categoryLabelEn: NMS Packet
tags: [nms, packet, netty, interceptor, channel-handler, pipeline]
triggerKeywords:
  - "封包攔截"
  - "packet intercept"
  - "netty pipeline"
  - "channel handler"
  - "封包監聽"
  - "修改封包"
  - "packet listener"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-packet-interceptor/SKILL.md
featured: true
---

# NMS Packet Interceptor

## 目的

在玩家的 Netty 連線管線中注入自訂 `ChannelDuplexHandler`，於封包進入或離開伺服器時進行讀取、修改或取消。常用於反外掛、封包記錄、自訂通訊協議。

---

## 替代方案

不想碰 NMS／Netty 時，改用 PacketEvents 或 ProtocolLib 軟依賴：見 `paper-packetevents-filter`。不論哪條路都要 fail-open：出錯時讓封包照常通過、停用自己並只記錄一次。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Netty 4.x（Paper 內建）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### PacketInterceptor.java（ChannelDuplexHandler）

```java
// Clientbound（伺服器 → 客戶端）
@Override
public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
    Object result = switch (msg) {
        case ClientboundBundlePacket bundle -> filterBundle(bundle);   // 實體生成封包包在 bundle 裡，要拆開逐一過濾
        case Packet<?> packet -> apply(outboundFilter, packet);
        default -> msg;
    };
    if (result == null) {
        promise.trySuccess();   // 取消的封包也要完成 promise
        return;
    }
    super.write(ctx, result, promise);
}
```

### InterceptorManager.java

```java
new InterceptorManager(getLogger(), PacketFilter.PASS, (player, packet) -> packet);   // 過濾函式丟例外時：封包照常通過、停用過濾、只記錄一次

// 注入（PlayerJoinEvent LOWEST）
channel.pipeline().addBefore("packet_handler", HANDLER_ID, interceptor);

// 移除（PlayerQuitEvent、onDisable）
manager.uninject(player);
manager.uninjectAll(getServer().getOnlinePlayers());
```

---

## 規則

- 過濾函式不會看到單獨的 `ClientboundAddEntityPacket`：實體生成是一個 `ClientboundBundlePacket`，範本會拆開再組回
- 不要取消 `ServerboundChatPacket`：簽章聊天是一條鏈，少一則之後會驗證失敗而斷線；禁言請取消 `AsyncChatEvent`
- 終止封包（`isTerminal()`，切換協定用）一律放行
- `PlayerJoinEvent` 之前的封包（登入、設定階段）看不到，需要時改用 PacketEvents
- 在 Paper 26.3 與 1.21.11 實機驗證：看得到 bundle 內的封包、過濾函式出錯時玩家不斷線、取消的封包會完成 promise

---

## 執行緒安全

- `channelRead` / `write` 皆在 Netty IO thread 執行
- 需存取 Entity/World → 用 `Bukkit.getScheduler().runTask()` 切回主執行緒
- 新增與移除 handler 在 Netty 是執行緒安全的；連線可能同時關閉，移除時要容忍 handler 已不存在
