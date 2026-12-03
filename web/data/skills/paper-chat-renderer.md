---
id: paper-chat-renderer
title: Paper Chat Renderer
titleZh: Paper 聊天格式
description: Paper chat formatting with AsyncChatEvent and a per-viewer ChatRenderer - mention highlights, permission-gated player color tags in AsyncChatDecorateEvent (never click / hover), viewers for channels and ignore lists, mutes, signed message deletion and the async chat thread rules.
descriptionZh: Paper 聊天格式：AsyncChatEvent 搭配每位觀看者各自渲染的 ChatRenderer（提及高亮）、AsyncChatDecorateEvent 依權限開放玩家顏色標籤（不開放 click／hover）、以 viewers 做頻道與忽略名單、禁言、刪除簽章訊息，以及非同步聊天執行緒規則。
version: "1.0.0"
status: active
category: paper-chat
categoryLabel: Paper 聊天
categoryLabelEn: Paper Chat
tags: [paper-api, chat, chat-renderer, minimessage, adventure]
triggerKeywords:
  - "聊天格式"
  - "chat format"
  - "AsyncChatEvent"
  - "ChatRenderer"
  - "聊天頻道"
  - "staff chat"
  - "忽略玩家"
  - "禁言"
  - "提及高亮"
updatedAt: "2026-12-03"
githubPath: Skills/paper/paper-chat-renderer/SKILL.md
featured: false
---

# Paper Chat Renderer

## 目的

Paper 的聊天經過三個階段，各有各的規則。混在一起寫，常見的結果是格式被覆蓋、玩家用 `<click>` 標籤讓別人執行指令，或在聊天執行緒讀世界：

| 階段 | 事件／API | 用途 | 不要 |
|------|------|------|------|
| 1. 裝飾輸入的文字 | `AsyncChatDecorateEvent#result(Component)` | 訊息內文的顏色、表情、連結 | 在這裡加玩家名稱或前綴 |
| 2. 決定誰收到 | `AsyncChatEvent#viewers()`（可修改的 `Set<Audience>`） | 頻道、忽略名單、區域聊天 | 自己送訊息再取消事件 |
| 3. 渲染整行 | `AsyncChatEvent#renderer(ChatRenderer)` | 名稱、前綴、頻道標籤、每位觀看者不同的高亮 | 碰世界或阻塞 |

伺服器怎麼處理結果（讀 Paper 26.3 build 273 的 `ChatProcessor` 原始碼）：

| 行為 | 說明 |
|------|------|
| 執行緒 | 玩家聊天在 `chatExecutor` 執行緒池（`isAsynchronous()` 為 true）；主執行緒呼叫 `Player#chat` 時同一個事件同步觸發 |
| 渲染次數 | 依觀看者渲染的 `ChatRenderer` 對**每位觀看者**各呼叫一次，主控台也算（它是 `Audience` 不是 `Player`）；`ChatRenderer.viewerUnaware` 只呼叫一次 |
| 聊天類型 | 預設渲染器用原版 `chat` 類型（客戶端畫 `<名稱> 訊息`）；換成其他渲染器就用 `paper:raw`，**你的輸出就是整行** |
| 簽章訊息 | 改了訊息或渲染器，你的文字會成為玩家簽章訊息的「未簽章內容」；客戶端在左側顯示灰色「已修改」標記，滑鼠移上去看得到原文。只改樣式、純文字相同時不會標記 |

---

## 平台需求

- Paper 1.21.11 / 26.3：`AsyncChatEvent`、`AsyncChatDecorateEvent`、`ChatRenderer` 兩版簽名相同；26.3 用 Adventure 5.2、1.21.11 用 4.26，範本用到的 API 兩版都有；兩版皆經編譯驗證
- 聊天流程不碰世界也不排程，範本也能在 Folia 上執行
- 需要玩家連線才會觸發，沒有實機自動測試
- **Spigot**：只有 `AsyncPlayerChatEvent`（字串格式），以上 API 都沒有

---

## 產生的代碼

### ChatInput.java（玩家可用的標籤）

```java
private static final MiniMessage COLOR = MiniMessage.builder()
        .tags(TagResolver.resolver(StandardTags.color(), StandardTags.decorations(), StandardTags.reset()))
        .build();                                   // 不含 click、hover、insert：<click:run_command> 會讓別人執行指令

@EventHandler(ignoreCancelled = true)
public void onDecorate(AsyncChatDecorateEvent event) {
    if (event.player() != null && event.player().hasPermission("chat.format.color")) {
        String typed = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        event.result(COLOR.deserialize(typed));    // 只改樣式，純文字不變 → 沒有「已修改」標記
    }
}
```

### ChatFormatter.java（頻道、忽略、渲染）

```java
@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
public void onChat(AsyncChatEvent event) {
    UUID senderId = event.getPlayer().getUniqueId();
    Channel channel = state.channel(senderId);
    event.viewers().removeIf(viewer -> viewer instanceof Player player       // 主控台留著，才有紀錄
            && !player.getUniqueId().equals(senderId)
            && (!channel.canUse(player) || state.ignores(player.getUniqueId(), senderId)));
    event.renderer(new Renderer(style.format(channel), style.mentionColor()));
}

// 每位觀看者各呼叫一次：純函式、不做 I/O
public Component render(Player source, Component sourceDisplayName, Component message, Audience viewer) {
    Component body = viewer instanceof Player player && !player.equals(source)
            ? highlightMention(message, player.getName(), mentionColor) : message;
    return MINI_MESSAGE.deserialize(format,                                   // 管理員寫的格式
            Placeholder.component("name", sourceDisplayName),
            Placeholder.component("message", body));                          // 玩家文字以 Component 放入，不再解析
}
```

---

## 規則

- 用 `AsyncChatEvent`，不要用已棄用的 `AsyncPlayerChatEvent`；有插件監聽舊事件時，它會先觸發，格式會轉成渲染器
- 聊天執行緒只能讀事件資料、玩家名稱／UUID／權限、並行安全的插件狀態；**不可**讀寫世界、實體、位置。需要位置（區域聊天）就在玩家自己的執行緒更新快照
- 換了渲染器（`paper:raw`）時名稱要自己放進格式，剛好一次
- 玩家輸入只能用限定標籤的 `MiniMessage` 解析；管理員格式用 `Placeholder.component` 插入玩家文字
- 過濾 viewers 時只移除 `Player`，保留發送者與主控台；禁言在 `LOWEST` 取消事件，讓後面的記錄與橋接（`ignoreCancelled = true`）跳過
- 不要靠改 `message()` 遮蔽髒話：原文在滑鼠提示裡看得到；要擋就取消
- 刪除訊息：`signedMessage().canDelete()` 為 true 時保存 `signature()`，之後 `Bukkit.getServer().deleteMessage(signature)` 從所有線上玩家的聊天移除；離線模式或 `enforce-secure-profile: false` 時無法刪除
- `/me`、`/say` 觸發的是 `AsyncChatCommandDecorateEvent`（獨立的 handler list），要一樣處理就另外監聽
