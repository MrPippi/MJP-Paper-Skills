---
id: paper-custom-advancements
title: Paper Custom Advancements
titleZh: Paper 自訂進度
description: Custom advancements in a plugin-bundled data pack - own tab, background, parents, hidden challenges and rewards - with condition-free minecraft:impossible / tick triggers so one JSON loads on 1.21.11 and 26.3, criteria awarded from Java, multi-criteria progress bars and custom announcements. Runtime-verified on 26.3 and 1.21.11.
descriptionZh: 以插件內附資料包新增自訂進度（自己的分頁、背景、父子關係、隱藏挑戰、獎勵），只用不帶條件的 minecraft:impossible／tick 觸發讓同一份 JSON 在 1.21.11 與 26.3 都能載入，由 Java 授予條件、多條件進度條、自訂公告。已在 26.3 與 1.21.11 實機驗證。
version: "1.0.0"
status: active
category: paper-gameplay
categoryLabel: Paper 玩法
categoryLabelEn: Paper Gameplay
tags: [paper-api, advancement, datapack, quest]
triggerKeywords:
  - "自訂進度"
  - "custom advancement"
  - "成就"
  - "任務進度"
  - "awardCriteria"
  - "AdvancementProgress"
  - "進度分頁"
  - "PlayerAdvancementDoneEvent"
updatedAt: "2026-12-03"
githubPath: Skills/paper/paper-custom-advancements/SKILL.md
featured: false
---

# Paper Custom Advancements

## 目的

自訂進度讓任務、成就、教學用原版介面呈現：自己的分頁與背景、通知、聊天公告、進度條，不需要 GUI 插件。最可靠的做法是放進插件內附的資料包（見 `paper-datapack-bundling`），進度只用**不帶條件的觸發**，何時達成由插件決定：

| 選擇 | 原因 |
|------|------|
| 資料包，不用 `Bukkit.getUnsafe().loadAdvancement` | unsafe 方法已棄用、繞過資料包系統、`/minecraft:reload` 後消失 |
| `minecraft:impossible` 條件＋Java `awardCriteria` | 遊戲邏輯留在插件；JSON 沒有條件，不會因版本改格式而壞 |
| 根進度用 `minecraft:tick` | 第一個 tick 就授予所有玩家，分頁立刻出現 |
| 每一步一個條件（`kill_1`..`kill_5`） | 每個條件都必要時，客戶端顯示「3/5」進度 |

版本比對（逐檔比較 1.21.11 與 26.3 原版進度 JSON）：`display`、`parent`、`requirements`、`rewards.experience` 寫法相同；**觸發條件**的格式改了（實體條件從帶 `"condition"` 的陣列變成 `"type": "minecraft:entity_properties"` 的物件）。不帶條件的進度因此兩版通用。

---

## 平台需求

- Paper 1.21.11 / 26.3：`Advancement`、`AdvancementProgress`、`AdvancementDisplay`、`PlayerAdvancementDoneEvent`、`DATAPACK_DISCOVERY` 兩版簽名相同；兩版皆經編譯驗證
- 實機驗證（26.3、1.21.11，無玩家）：四個進度從內附資料包載入，分頁、父子關係、條件、requirements、框型、隱藏旗標都正確，`/minecraft:reload` 後仍在；授予條件需要玩家，未自動測試

---

## 產生的代碼

### slayer.json（進度條）

```json
{
  "parent": "example:quests/first_steps",
  "criteria": {
    "kill_1": { "trigger": "minecraft:impossible" },
    "kill_5": { "trigger": "minecraft:impossible" }
  },
  "requirements": [["kill_1"], ["kill_2"], ["kill_3"], ["kill_4"], ["kill_5"]],
  "display": { "icon": { "id": "minecraft:iron_sword" }, "title": { "text": "Slayer" }, "frame": "goal" },
  "rewards": { "experience": 50 }
}
```

（範例省略 `kill_2`～`kill_4`，完整檔案見 SKILL.md）

### Quests.java（由 Java 授予）

```java
public static void progress(Player player, NamespacedKey key, String prefix, int count) {
    find(key).ifPresent(advancement -> {
        AdvancementProgress progress = player.getAdvancementProgress(advancement);
        for (int i = 1; i <= count; i++) {
            progress.awardCriteria(prefix + i);    // 已授予的回傳 false，不影響
        }
    });
}
```

---

## 規則

- 進度放在插件內附資料包，資料夾是 `data/<命名空間>/advancement/`（1.21 起單數）
- 只用 `minecraft:impossible`／`minecraft:tick`，條件由插件判斷；需要原版條件就照版本分資料夾
- 根進度用 `minecraft:tick`，分頁才會出現
- 進度條：每個條件一個 requirement 清單；同一個清單放多個條件是「任一即可」
- `awardCriteria` 在玩家所在執行緒呼叫（Paper 主執行緒）；計數存在玩家 PDC，重啟不會遺失
- 公告用 `PlayerAdvancementDoneEvent#message(...)` 改寫，`null` 隱藏
- 重設進度用 `revokeCriteria`；已給的獎勵不會收回
- `rewards.loot` 在 26.3 換了型別，`experience` 才是兩版通用
