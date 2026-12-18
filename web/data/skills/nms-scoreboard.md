---
id: nms-scoreboard
title: NMS Scoreboard
titleZh: NMS 計分板操作
description: Operate sidebar, tablist, and scoreboard via NMS Scoreboard/Objective/Team API on Paper 26.x with official Mojang names.
descriptionZh: 透過 NMS Scoreboard/Objective/Team API 操作 sidebar、tablist 顯示名稱與計分板。
version: "2.0.1"
status: active
category: nms-display
categoryLabel: NMS 顯示
categoryLabelEn: NMS Display
tags: [nms, scoreboard, objective, team, sidebar, tablist, mojang-mapped]
triggerKeywords:
  - "scoreboard"
  - "sidebar"
  - "tablist"
  - "Objective NMS"
  - "計分板"
  - "nms scoreboard"
  - "prefix suffix"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-scoreboard/SKILL.md
featured: true
---

# NMS Scoreboard

## 目的

透過 NMS `Scoreboard`、`Objective`、`Team` 直接操作 sidebar 計分板、tablist 顯示名稱、玩家 prefix/suffix，只用封包（不在伺服器留下計分板狀態）。Paper API 也提供每位玩家獨立的計分板（`Player#setScoreboard`），一般情況優先使用它。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Mojang 官方名稱（Minecraft 26.1 起不再混淆）
- Java 21（1.21.11）／25（26.3）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### ScoreboardManager.java（固定行 id）

```java
ScoreboardManager sidebars = new ScoreboardManager();
sidebars.setLine(player, "coins", "§f金幣: §6" + coins, 12);   // 同一個 id：取代舊文字，不會多出一行
sidebars.remove(player);                                       // PlayerQuitEvent 也要呼叫
```

### SidebarDisplay.java（整個側邊欄）

```java
new SidebarDisplay("§6§lMyServer", List.of(
    "§7─────────",
    "§f玩家: §e" + player.getName(),
    "§7─────────"                      // 相同文字也沒問題，每行有自己的 id
)).show(sidebars, player);
```

行 id 放在計分封包的 owner，文字放在 display 欄位；若直接用文字當 owner，每次更新都會多一行舊資料。

### TeamManager.java（prefix/suffix）

```java
teamManager.setTeam("vip", "§6[VIP] ", "");
teamManager.addPlayer(player, "vip");
```

---

## 執行緒安全

- 所有 Scoreboard/Team 操作**必須在主執行緒呼叫**
