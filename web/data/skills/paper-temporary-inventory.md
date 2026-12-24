---
id: paper-temporary-inventory
title: Paper Temporary Inventory
titleZh: Paper 暫時背包
description: "Lend a player other items for a while and give the real ones back safely: kit editors, arena and minigame loadouts. The real items wait in the player's own PDC, so quit, death, shutdown and crash neither lose nor duplicate them. Runtime-verified on 26.3 and 1.21.11."
descriptionZh: "暫時換掉玩家背包並安全歸還：Kit 編輯器、競技場與小遊戲發裝。真實物品存進玩家自己的 PDC，斷線、死亡、關服、當機都不會失去或複製物品。已在 26.3 與 1.21.11 實機驗證。"
version: "1.0.0"
status: active
category: paper-data
categoryLabel: Paper 資料
categoryLabelEn: Paper Data
tags: [paper-api, inventory, pdc, kit, minigame]
triggerKeywords:
  - "Kit 編輯器"
  - "暫存背包"
  - "背包快照"
  - "還原背包"
  - "競技場發裝"
  - "kit editor"
  - "temporary inventory"
  - "inventory snapshot"
  - "save and restore inventory"
updatedAt: "2026-12-24"
githubPath: Skills/paper/paper-temporary-inventory/SKILL.md
featured: false
---

# Paper Temporary Inventory

## 目的

任何會暫時拿走玩家物品、換成別的物品的功能：Kit 編輯器、對戰或小遊戲發裝、觀戰、管理員模式。困難的不是交換背包，而是中途發生意外時不遺失、不複製物品。

**原則：真實物品存進玩家自己的 `PersistentDataContainer`，不要另存檔案、資料庫或 Map。** 伺服器會把背包和 PDC 一次寫進同一個玩家檔，兩者不會對不上。

| 真實物品放在哪裡 | 借用中自動存檔後當機 | 剛結束借用就當機 |
|------|------|------|
| 記憶體的 `Map` | 物品消失 | 物品消失 |
| 另外的檔案，結束時刪除 | 可還原 | **物品消失**：備份已刪除，玩家檔裡還是借來的物品 |
| 玩家的 PDC（本範本） | 可還原 | 可還原 |

---

## 平台需求

- Paper 1.21.11 / 26.3：程式碼完全相同，皆經編譯與實機驗證
- **Folia**：必須在玩家所在區域的執行緒執行，未在 Folia 測試
- **Spigot**：沒有 `serializeItemsAsBytes`

---

## 產生的代碼

| 檔案 | 職責 |
|------|------|
| `InventoryLoan.java` | 存放與歸還；處理斷線、登入、死亡、停用 |
| `LoanGuard.java` | 編輯期間防止撿取、丟棄、開箱子、放置與使用 |
| `LoanPlugin.java` | 組裝 |

### 借出

```java
player.closeInventory();                             // cursor and crafting grid go back first
byte[] real = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
player.getPersistentDataContainer().set(key, PersistentDataType.BYTE_ARRAY, real);
player.getInventory().setContents(borrowed);
```

---

## 規則

- 借用中不可再借一次，否則借來的物品會蓋掉真實物品
- 游標與 2x2 合成格不在 `getContents()` 裡，歸還前要先清掉
- 死亡時真實物品只掉落一次，借來的物品從掉落物移除
- 儲存 Kit 時依允許的物品重新組出排列，不直接相信玩家手上的內容
- 遊戲模式、位置、血量等狀態也用同樣方式存放；斷線事件中的傳送無效，要在登入後 1 tick 再傳送

---

## 執行緒安全

- 全部在主執行緒執行
- 先載入 Kit，再開始借用；中間不可等待資料庫
