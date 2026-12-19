---
id: paper-item-storage
title: Paper Item Storage
titleZh: Paper 物品儲存
description: "Item serialization and player vaults: serializeItemsAsBytes into a database with slots and every component kept, upgraded across versions. One shared inventory per vault, failed writes retried, damaged data refused instead of wiped. Runtime-verified on 26.3 and 1.21.11."
descriptionZh: "物品序列化與個人倉庫：以 serializeItemsAsBytes 存進資料庫，保留格子與全部元件並跨版本升級。每個倉庫只有一個介面、寫入失敗會重試、資料損壞時拒絕開啟而不是清空。已在 26.3 與 1.21.11 實機驗證。"
version: "1.0.0"
status: active
category: paper-data
categoryLabel: Paper 資料
categoryLabelEn: Paper Data
tags: [paper-api, itemstack, serialization, vault, backpack]
triggerKeywords:
  - "物品序列化"
  - "ItemStack 存資料庫"
  - "serializeAsBytes"
  - "serializeItemsAsBytes"
  - "item serialization"
  - "個人倉庫"
  - "player vault"
  - "背包插件"
  - "backpack"
  - "物品複製漏洞"
  - "BukkitObjectOutputStream"
updatedAt: "2026-12-19"
githubPath: Skills/paper/paper-item-storage/SKILL.md
featured: false
---

# Paper Item Storage

## 目的

把物品存到世界以外：個人倉庫、背包、信箱、拍賣。轉成位元組只要一行，範本處理的是前後如何不遺失、不複製物品。

| 問題 | 做法 |
|------|------|
| 資料損壞時開出空倉庫，關閉後蓋掉真正的物品 | 解碼失敗丟出受檢例外，倉庫不開啟、資料不動 |
| 兩個人同時開同一個倉庫各拿一份 | 每個倉庫 ID 只有一個 `Inventory`，所有人共用 |
| 馬上重開看到舊內容 | 讀寫都在同一條執行緒，尚未寫入的從記憶體讀 |
| 資料庫暫時失敗 | 物品留在記憶體，下次重試 |
| 關服時開著的倉庫沒存到 | `close()` 直接存檔；停用中的插件收不到 `InventoryCloseEvent` |
| 當機後物品複製或消失 | 存完倉庫馬上存玩家資料 |

---

## 平台需求

- Paper 1.21.11 / 26.3：兩版簽名與格式相同，皆經編譯與實機驗證；1.21.11 寫出的物品 26.3 可讀，反過來會丟例外
- **Folia**：需修改，不同區域的玩家不能共用一個介面
- **Spigot**：沒有這套位元組格式

---

## 產生的代碼

| 檔案 | 職責 |
|------|------|
| `ItemCodec.java` | 物品陣列與位元組互轉 |
| `VaultStore.java`、`SqliteVaultStore.java` | 每個倉庫一個 BLOB |
| `VaultSaver.java` | 單一儲存執行緒、保留與重試 |
| `VaultMenu.java` | 倉庫唯一的介面 |
| `VaultService.java` | 開啟、關閉、自動存檔 |
| `VaultPlugin.java` | 組裝與 `/vault` |

### 編碼與解碼

```java
byte[] data = ItemStack.serializeItemsAsBytes(inventory.getContents());

try {
    return ItemStack.deserializeItemsFromBytes(stored.data());
} catch (RuntimeException e) {
    throw new ItemDataException("Stored items cannot be read", e);   // never continue with an empty inventory
}
```

---

## 規則

- 讀不出來的資料絕不以空物品欄取代
- 背包物品只存 ID，內容放資料庫；內容放在物品裡會越來越大，最後讓玩家一登入就斷線
- 資料版本存在位元組旁邊，降版時先擋下
- 不要解碼來自客戶端的位元組，解析器沒有大小限制
- 要手動編輯的少量物品（禮包）用 YAML：`config.set("item", stack)`

---

## 執行緒安全

- 在主執行緒編碼，只把位元組交給儲存執行緒
- 多台伺服器共用資料庫時，另外用 `paper-mysql-pool` 的鎖避免同一倉庫被開兩次
