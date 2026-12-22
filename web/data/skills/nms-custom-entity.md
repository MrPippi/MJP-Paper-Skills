---
id: nms-custom-entity
title: NMS Custom Entity
titleZh: NMS 自定義實體
description: Extend NMS Mob classes and override registerGoals() to add custom PathfinderGoal AI behavior for bosses, NPCs, or guards.
descriptionZh: 繼承 NMS Mob 類別並覆寫 registerGoals()，加入自訂 PathfinderGoal 實現 Boss、NPC 或守衛的 AI 行為。
version: "1.1.2"
status: active
category: nms-entity
categoryLabel: NMS 實體
categoryLabelEn: NMS Entity
tags: [nms, entity, ai, pathfinder, mob, boss, paperweight]
triggerKeywords:
  - "自定義實體"
  - "custom entity"
  - "NMS AI"
  - "PathfinderGoal"
  - "自訂 mob"
  - "custom mob"
  - "entity goal"
updatedAt: "2026-12-22"
githubPath: Skills/nms/nms-custom-entity/SKILL.md
featured: true
---

# NMS Custom Entity

## 目的

透過繼承 NMS Mob 類別並覆寫 `registerGoals()` 加入自訂 `PathfinderGoal`，實現自定義 AI 行為。適用於客製化 Boss、NPC、守衛等場景。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- 一般使用 `paper-plugin.yml` 描述檔；NMS 存取本身不依賴它
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### CustomZombie.java

```java
import net.minecraft.world.entity.monster.zombie.Zombie; // 26.x 起位於 monster.zombie 子套件

@SuppressWarnings("UnstableApiUsage")
public class CustomZombie extends Zombie {

    public CustomZombie(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        setBase(Attributes.MAX_HEALTH, 40.0D);      // 屬性屬於 EntityType，子類別在建構子改自己的基礎值
        setBase(Attributes.ATTACK_DAMAGE, 8.0D);
        this.setHealth(this.getMaxHealth());
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0D, false));   // 數字小的優先：攻擊要排在跟隨前面
        this.goalSelector.addGoal(3, new FollowClosestPlayerGoal(this, 1.2D, 32.0D));
        this.targetSelector.addGoal(1,
            new NearestAttackableTargetGoal<>(this, Player.class, true));
    }
}
```

### FollowClosestPlayerGoal.java（自訂 PathfinderGoal）

```java
public class FollowClosestPlayerGoal extends Goal {
    @Override public boolean canUse() { /* 找最近玩家 */ }
    @Override public void start() { mob.getNavigation().moveTo(target, speed); }
    @Override public void tick() { /* 每 10 tick 重新規劃路徑 */ }
}
```

### CustomEntityReloader.java（重啟後換回自定義類別）

```java
@EventHandler
public void onEntitiesLoad(EntitiesLoadEvent event) {   // 存檔時是一般殭屍，載入後 AI 會消失
    event.getEntities().forEach(CustomEntityReloader::restore);   // 有 PDC 標記的換回 CustomZombie，資料照搬
}
```

---

## 常見錯誤

- 不想在日照下燃燒：在子類別覆寫 `isSunBurnTick()` 回傳 `false`；`setShouldBurnInDay(false)` 在 1.21.11 與 26.3 沒有作用
- 子類別的靜態 `createAttributes()` 沒有人會呼叫，屬性不會生效：在建構子用 `getAttribute(...).setBaseValue(...)`，再 `setHealth(getMaxHealth())`
- 跟隨目標的優先序高於近戰時，兩者都需要 `MOVE`，實體只會跟著走、不會攻擊
- 自定義類別不會存檔：以 PDC 標記，在 `EntitiesLoadEvent` 換回，並在 `onEnable` 處理已載入的區塊

以上都在 Paper 26.3 與 1.21.11 實機驗證（血量、攻擊力、實際攻擊玩家、重啟後仍是自定義類別）。

---

## 執行緒安全

- 實體建立、`addFreshEntity()` 必須在主執行緒
- `PathfinderGoal.tick()` 由 NMS tick 迴圈在主執行緒呼叫
