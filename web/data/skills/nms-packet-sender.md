---
id: nms-packet-sender
title: NMS Packet Sender
titleZh: NMS 封包發送器
description: Generate a packet sender utility to push Clientbound NMS packets via ServerPlayer.connection on Paper 26.x with official Mojang names.
descriptionZh: 產生封包發送工具類，透過 ServerPlayer.connection 將 Clientbound 封包推送至客戶端。
version: "1.1.0"
status: active
category: nms-packet
categoryLabel: NMS 封包
categoryLabelEn: NMS Packet
tags: [nms, packet, netty, paperweight, clientbound, mojang-mapped]
triggerKeywords:
  - "封包發送"
  - "packet sender"
  - "自定義封包"
  - "custom packet"
  - "Clientbound"
  - "推送封包"
  - "send packet"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-packet-sender/SKILL.md
featured: true
---

# NMS Packet Sender

## 目的

產生標準的 NMS 封包發送工具類，涵蓋單人、多人、廣播、延遲發送等情境。所有發送點透過 `ServerPlayer.connection.send(Packet<?>)` 進入 Netty write queue。

---

## 替代方案

先確認 Paper API 能否做到：單一玩家的世界邊界／時間／天氣／隱藏玩家見 `paper-client-side-effects`；action bar、title、boss bar 用 Adventure；改寫伺服器原本會送的封包見 `paper-packetevents-filter`。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Mojang 官方名稱（Minecraft 26.1 起不再混淆）
- Java 21（1.21.11）／25（26.3）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### PacketSender.java

```java
@SuppressWarnings("UnstableApiUsage")
public final class PacketSender {

    public static void send(Player player, Packet<?> packet) {
        ServerPlayer nms = ((CraftPlayer) player).getHandle();
        if (nms.connection == null) return;
        nms.connection.send(packet);
    }

    public static void broadcast(Packet<?> packet) {
        Bukkit.getOnlinePlayers().forEach(p -> send(p, packet));
    }

    public static void sendLater(Plugin plugin, Player player, Packet<?> packet, long delayTicks) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> send(player, packet), delayTicks);
    }
}
```

### PacketBuilder.java（Action Bar / Title / CustomPayload）

```java
// Action Bar
ClientboundSetActionBarTextPacket actionBar(Component message)

// Title（先送 titleTimes，再 subtitle，最後 title）
ClientboundSetTitleTextPacket title(Component title)
ClientboundSetSubtitleTextPacket subtitle(Component subtitle)
ClientboundSetTitlesAnimationPacket titleTimes(int fadeInTicks, int stayTicks, int fadeOutTicks)

// Plugin Message
ClientboundCustomPayloadPacket customPayload(Identifier channel, byte[] data)
```

---

## 執行緒安全

- `send()` 可在任意執行緒呼叫（Netty 排入 write queue）
- 封包內容建構若依賴世界狀態，必須在主執行緒完成
- `connection` 欄位在玩家離線時為 null，需先檢查
