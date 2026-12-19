---
id: paper-scoreboard
title: Paper Scoreboard
titleZh: Paper 計分板
description: "Per-player sidebars, name tag prefixes and tab list order with the plain Bukkit API. Fixed lines with customName never flicker and only changed lines are sent; nothing is written to the main scoreboard. Runtime-verified on 26.3 and 1.21.11."
descriptionZh: "用純 Bukkit API 做每位玩家獨立的側邊欄、名牌前綴與 Tab 排序。固定行＋customName 不閃爍、只送有變的行，不寫進主計分板。已在 26.3 與 1.21.11 實機驗證。"
version: "1.0.0"
status: active
category: paper-display
categoryLabel: Paper 顯示
categoryLabelEn: Paper Display
tags: [paper-api, scoreboard, sidebar, tablist]
triggerKeywords:
  - "側邊欄"
  - "Bukkit 計分板"
  - "個人計分板"
  - "per-player scoreboard"
  - "計分板閃爍"
  - "名牌前綴"
  - "nametag"
  - "tab 排序"
  - "NumberFormat"
  - "Score customName"
updatedAt: "2026-12-19"
githubPath: Skills/paper/paper-scoreboard/SKILL.md
featured: false
---

# Paper Scoreboard

## 目的

從 1.20.3 起，每個分數都有自己的顯示名稱與數字格式，Paper 兩者都開放，所以不必再用隱形字元、每行一個隊伍或 NMS 封包。

| 問題 | 做法 |
|------|------|
| 每次更新側邊欄都閃爍 | 目標（objective）不重新註冊；15 個固定項目，文字是 `customName` |
| 兩行文字相同會合併 | 項目 `line_0`… 才是識別，文字只是顯示名稱 |
| 右側的紅色數字 | `objective.numberFormat(NumberFormat.blank())` |
| 玩家有側邊欄後看不到前綴 | 名牌取決於**觀看者**的計分板，所以每張計分板都建立身分組隊伍 |
| 其他插件也設定計分板 | 停止更新該玩家，不互相搶 |

實測（兩個模擬客戶端、計算封包）：內容沒變時 0 個封包；改一行只送 1 個，而且只送給該玩家。

---

## 平台需求

- Paper 1.21.11 / 26.3：兩版簽名相同，皆經編譯與實機驗證
- **Folia**：不支援，沒有實作 `getNewScoreboard` 與 `setScoreboard`
- **Spigot**：核心可移植，但沒有 `Score#customName(Component)` 與 `NumberFormat`

---

## 產生的代碼

| 檔案 | 職責 |
|------|------|
| `PlayerBoard.java` | 單一玩家的計分板：逐行比對、身分組隊伍 |
| `Boards.java` | 進服建立、離線清除、定時更新 |
| `Rank.java` | 排序、前綴與顏色 |
| `ScoreboardPlugin.java` | 組裝 |

### 一行的寫法

```java
Score score = objective.getScore("line_" + index);   // fixed entry, never shown
score.setScore(MAX_LINES - index);
score.customName(line);                              // the visible text
```

---

## 規則

- 標題、數字格式與內容有變才設定：設定相同的值也會送封包
- 最多 15 行，客戶端不會畫更多
- 原版 `/team` 的友軍傷害看**攻擊者**的計分板；玩家有自己的計分板後就不再生效，要改由插件處理

---

## 執行緒安全

- 計分板只能在主執行緒建立與修改；非同步呼叫 `getNewScoreboard()` 會丟出 `IllegalStateException`
- 資料庫查詢先在非同步完成，結果快取後由主執行緒的更新工作讀取
