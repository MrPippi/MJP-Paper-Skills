---
id: paper-mob-goals
title: Paper Mob Goals
titleZh: Paper 生物行為目標
description: "Custom mob AI with the Mob Goal API, no NMS: guards and escorts with pathfinding and target selection, re-applied from a PDC tag after restarts and world changes and removed on disable. Runtime-verified on 26.3 and 1.21.11."
descriptionZh: "以 Mob Goal API 自訂生物 AI，不用 NMS：會尋路、會選擇目標的守衛與護衛，重啟或跨世界後以 PDC 標記補回，插件停用時移除。已在 26.3 與 1.21.11 實機驗證。"
version: "1.0.0"
status: active
category: paper-gameplay
categoryLabel: Paper 玩法
categoryLabelEn: Paper Gameplay
tags: [paper-api, entity, ai, pathfinding]
triggerKeywords:
  - "生物 AI"
  - "Mob Goal API"
  - "MobGoals"
  - "GoalKey"
  - "VanillaGoal"
  - "尋路"
  - "守衛"
  - "跟隨玩家"
  - "mob AI without NMS"
updatedAt: "2026-12-19"
githubPath: Skills/paper/paper-mob-goals/SKILL.md
featured: false
---

# Paper Mob Goals

## 目的

`Bukkit.getMobGoals()` 可以存取原版 AI 使用的行為目標，不需要 NMS 實體類別。範本是一名守衛：攻擊崗位附近的怪物、不理玩家、打完走回崗位。

| 問題 | 做法 |
|------|------|
| 重啟或區塊重載後守衛變回普通生物 | 崗位寫進實體的 PDC，`EntityAddToWorldEvent` 重新安裝 |
| 重複安裝後行為加倍 | 先 `removeGoal(mob, key)` |
| 插件停用後行為還在跑 | `onDisable` 從所有已載入的守衛移除 |
| 新行為從未啟動 | 宣告正確的 `GoalType` 並選擇優先權，數字小的優先 |

---

## 平台需求

- Paper 1.21.11 / 26.3：兩版簽名相同，皆經編譯與實機驗證；`findPath(Location, int)` 只有 26.3
- **Folia**：行為在生物自己的區域執行，未在 Folia 測試
- **Spigot**：沒有這套 API，改用 `nms-custom-entity`

---

## 產生的代碼

| 檔案 | 職責 |
|------|------|
| `ReturnToPostGoal.java` | `MOVE` 目標：重試尋路、逾時傳送回崗位 |
| `AttackMonstersGoal.java` | `TARGET` 目標：間隔搜尋敵人 |
| `GuardGoals.java` | 安裝與移除 |
| `Guards.java` | 生成守衛、補回行為 |
| `GuardPlugin.java` | 組裝 |

### 安裝行為

```java
MobGoals goals = Bukkit.getMobGoals();
goals.removeGoal(mob, VanillaGoal.NEAREST_ATTACKABLE);
goals.removeGoal(mob, key);                          // never install twice
goals.addGoal(mob, 3, new ReturnToPostGoal(key, mob, post));
```

---

## 規則

- `tick()` **每 2 tick** 才執行一次，計數器要以此換算
- 跨世界傳送會建立新實體，行為會消失，也由 `EntityAddToWorldEvent` 補回
- 下列生物完全沒有行為目標（兩版實測相同），多半由 Brain 控制，請換一種生物：allay、armadillo、axolotl、bat、breeze、camel、camel husk、copper golem、creaking、ender dragon、frog、giant、goat、hoglin、nautilus、piglin、piglin brute、sniffer、villager、warden、zoglin、zombie nautilus

---

## 執行緒安全

- 行為的所有方法都在主執行緒執行；裡面不可查資料庫或等待
- 安裝與移除也只能在主執行緒
