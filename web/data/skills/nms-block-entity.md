---
id: nms-block-entity
title: NMS Block Entity
titleZh: NMS 自定義方塊實體
description: "Custom block entities as subclasses of a vanilla one (a barrel in the template): data in the PersistentDataContainer, logic every second, put back after chunk loads and restarts."
descriptionZh: 以原版方塊實體的子類別實作自定義方塊實體：資料存 PersistentDataContainer、定時執行邏輯、區塊載入或重啟後自動換回。
version: "2.0.0"
status: active
category: nms-world
categoryLabel: NMS 世界
categoryLabelEn: NMS World
tags: [nms, block-entity, tile-entity, nbt, ticker, mojang-mapped]
triggerKeywords:
  - "BlockEntity"
  - "TileEntity"
  - "自定義方塊實體"
  - "block entity"
  - "tile entity"
  - "方塊 tick"
  - "BlockEntityTicker"
  - "方塊 NBT"
  - "custom block nms"
updatedAt: "2026-12-18"
githubPath: Skills/nms/nms-block-entity/SKILL.md
featured: false
---

# NMS Block Entity

## 目的

把方塊原本的方塊實體換成它的子類別（範本用木桶），讓方塊有自己的伺服器端行為與資料：重啟後資料仍在、每秒執行邏輯，容器功能照常。

插件無法使用自己的 `BlockEntityType`：註冊表在插件載入前就凍結，原版客戶端收到不認識的類型也會斷線。所以方塊與類型維持原版，自訂資料放在會隨原版一起存檔的 `PersistentDataContainer`，區塊載入時再換回自定義類別。只需要存資料時，Bukkit 的 `TileState#getPersistentDataContainer` 就夠了。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證；版本差異以行尾 `// @1.21.11:` 標註）
- Paperweight userdev 2.0.0-beta.24+
- Mojang 官方名稱（Minecraft 26.1 起不再混淆）
- Java 21（1.21.11）／25（26.3）
- **Spigot**：僅 Paper——建立在只有 Paper 提供的 Paperweight dev bundle 上

---

## 產生的代碼

### CustomBlockEntity.java

```java
public class CustomBlockEntity extends BarrelBlockEntity {

    static final NamespacedKey ENERGY = new NamespacedKey("myplugin", "stored_energy");

    public CustomBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public int getStoredEnergy() {
        return persistentDataContainer.getOrDefault(ENERGY, PersistentDataType.INTEGER, 0);
    }

    public void setStoredEnergy(int energy) {
        persistentDataContainer.set(ENERGY, PersistentDataType.INTEGER, Math.clamp(energy, 0, MAX_ENERGY));
        setChanged();   // 否則區塊可能不會存檔
    }
}
```

### CustomBlockEntities.java

```java
CustomBlockEntities generators = new CustomBlockEntities(plugin);
generators.start();                              // 註冊事件、換回已載入區塊中的方塊、每秒 tick
generators.place(block, player.getName());       // 已是木桶時保留內容物
```

### BlockEntityHelper.java

```java
Optional<CustomBlockEntity> be = BlockEntityHelper.getCustom(location);
```

---

## 規則

- 自訂欄位與額外的 NBT key 都會遺失，因為重啟後是以原版類別載入
- 客戶端只認得木桶：要顯示自訂資料用 Display 實體、動作列或選單
- 破壞方塊會丟棄方塊實體，需要時在 `BlockBreakEvent` 把資料複製到掉落物
- 在 Paper 26.3 與 1.21.11 實機驗證：保留木桶內容物、每秒 tick、重啟後擁有者／能量／內容物都在並繼續 tick

---

## 執行緒安全

- 所有 BlockEntity 操作**必須在主執行緒呼叫**
