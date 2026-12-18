---
id: nms-attribute-modifier
title: NMS Attribute Modifier
titleZh: NMS 屬性修改器
description: Dynamically modify entity attributes via NMS AttributeMap/AttributeModifier for RPG buff/debuff systems on Paper 26.x with official Mojang names.
descriptionZh: 透過 NMS AttributeMap/AttributeModifier 動態修改實體屬性，實現 RPG 裝備加成與 Buff/Debuff 系統。
version: "1.1.1"
status: active
category: nms-entity
categoryLabel: NMS 實體
categoryLabelEn: NMS Entity
tags: [nms, attribute, modifier, rpg, buff, debuff, mojang-mapped]
triggerKeywords:
  - "attribute modifier"
  - "屬性修改"
  - "AttributeMap"
  - "動態屬性"
  - "entity attribute"
  - "MAX_HEALTH"
  - "ATTACK_DAMAGE"
  - "MOVEMENT_SPEED"
  - "屬性加成"
  - "Buff Debuff"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-attribute-modifier/SKILL.md
featured: false
---

# NMS Attribute Modifier

## 目的

透過 NMS `AttributeMap`、`AttributeInstance`、`AttributeModifier` 精確控制實體屬性，支援加法、倍乘、基底值修改，實現 RPG 裝備加成、Buff/Debuff 系統。Paper API 的 `AttributeInstance` 已涵蓋相同操作，只有已在處理 NMS 實體時才需要本技能。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Mojang 官方名稱（Minecraft 26.1 起不再混淆）
- Java 21（1.21.11）／25（26.3）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### AttributeUtil.java

```java
// 取得屬性最終值（含所有 modifier 計算後）
double hp = AttributeUtil.getValue(player, Attributes.MAX_HEALTH);

// 新增加法 modifier（+10 攻擊力）；暫時性、不存檔，重新登入或重生後要再加一次
// 需要隨實體存檔（例如 Boss）時用 addPermanentModifier
AttributeUtil.addModifier(player, Attributes.ATTACK_DAMAGE,
    ModifierBuilder.addition("myplugin", "sword_bonus", 10.0));

// 移除指定 modifier（1.21 起 id 為 Identifier，舊稱 ResourceLocation）
AttributeUtil.removeModifier(player, Attributes.ATTACK_DAMAGE,
    Identifier.fromNamespaceAndPath("myplugin", "sword_bonus"));
```

### ModifierBuilder.java（建立器）

```java
// 加法（baseValue + amount）
AttributeModifier mod = ModifierBuilder.addition("myplugin", "buff_id", 5.0);

// 倍乘基底：base 為基礎值加上所有加法，多個相加
AttributeModifier mod = ModifierBuilder.multiplyBase("myplugin", "speed_boost", 0.2);

// 倍乘全部：最後乘上 (1 + amount)，多個相乘
AttributeModifier mod = ModifierBuilder.multiplyTotal("myplugin", "debuff", -0.1);
```

---

## 執行緒安全

- `AttributeUtil` 存取實體狀態，**必須在主執行緒呼叫**
