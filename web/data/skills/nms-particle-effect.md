---
id: nms-particle-effect
title: NMS Particle Effect
titleZh: NMS 進階粒子效果
description: Advanced NMS particle effects via ClientboundLevelParticlesPacket with per-client and bulk support on Paper 26.x with official Mojang names.
descriptionZh: 透過 ClientboundLevelParticlesPacket 實現進階 NMS 粒子效果：客戶端專屬、大量粒子、自定義參數。
version: "1.1.0"
status: active
category: nms-world
categoryLabel: NMS 世界
categoryLabelEn: NMS World
tags: [nms, particle, effect, levelparticles, visual, mojang-mapped]
triggerKeywords:
  - "粒子效果"
  - "particle effect"
  - "LevelParticles"
  - "NMS 粒子"
  - "custom particle"
  - "客戶端粒子"
  - "per-player particle"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-particle-effect/SKILL.md
featured: false
---

# NMS Particle Effect

## 目的

透過 `ClientboundLevelParticlesPacket` 直接發送 NMS 粒子封包，發送客戶端專屬粒子，並直接控制封包欄位。Paper API（`Player#spawnParticle`、`ParticleBuilder`）已涵蓋大部分需求，只有需要原始封包時才使用本技能。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Mojang 官方名稱（Minecraft 26.1 起不再混淆）
- Java 21（1.21.11）／25（26.3）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### ParticleEffect.java

```java
// 發送客戶端專屬粒子
ParticleEffect.send(player, ParticleTypes.FLAME, loc, 10, 0.1, 0.3, 0.1, 0.05f, false);

// Builder 模式廣播
new ParticleBuilder()
    .particle(ParticleTypes.ENCHANT)
    .at(center).count(50).receivers(world.getPlayers())
    .spawn();
```

### ParticleShapes.java（預設形狀）

```java
ParticleShapes.circle(player, center, 2.0, 36, ParticleTypes.ENCHANT);
ParticleShapes.helix(player, base, 0.5, 3.0, 3, 16, ParticleTypes.SOUL);
```

---

## 執行緒安全

- `ParticleEffect.send()` 可在任意執行緒呼叫
- Location 若依賴世界狀態，封包建構須在主執行緒完成
