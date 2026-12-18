---
id: paper-dialog-ui
title: Paper Dialog UI
titleZh: Paper 對話框介面
description: Paper Dialog API UI patterns - a thin Dialogs helper, notice/confirm/multi-action/input dialogs, customClick callbacks that re-fetch the player by UUID, confirm button on the right, and pause-screen registration from a bootstrapper.
descriptionZh: Paper Dialog API 介面模式：薄 Dialogs 包裝、通知／確認／多按鈕／輸入表單、customClick 回呼只帶 UUID 並重新取玩家、確認鍵在右，以及由 bootstrapper 註冊暫停選單頁面。
version: "1.1.0"
status: active
category: paper-ui
categoryLabel: Paper 介面
categoryLabelEn: Paper UI
tags: [paper-api, dialog, ui, bootstrap, pause-screen]
triggerKeywords:
  - "Dialog"
  - "對話框"
  - "Paper Dialog API"
  - "showDialog"
  - "確認視窗"
  - "輸入表單"
  - "暫停選單"
  - "pause_screen_additions"
updatedAt: "2026-12-18"
githubPath: Skills/paper/paper-dialog-ui/SKILL.md
featured: false
---

# Paper Dialog UI

## 目的

用 Paper Dialog API（1.21.7+）做通知、確認、多按鈕與輸入表單，並可由 bootstrapper 把頁面掛到 ESC 暫停選單。薄 `Dialogs` 包裝統一處理玩家在線與插件啟用檢查（回呼在伺服器執行緒執行）。

---

## 平台需求

- Paper 1.21.11 / 26.3（兩版皆經編譯驗證，範本兩版相同）
- 純 Paper API，不需要 Paperweight
- `api-version` 至少 `1.21.7`
- **Spigot**：僅 Paper——Dialog API（`io.papermc.paper.dialog`、registry 事件）不存在於 Spigot-API 26.3

---

## 產生的代碼

### Dialogs.java（回呼只帶 UUID，重新取玩家）

```java
builder.action(DialogAction.customClick(
    (response, audience) -> dispatch(playerId, player -> click.accept(player, response)), options));

// The callback already runs on the server thread (Paper sources), so no scheduler hop
private void dispatch(UUID playerId, Consumer<Player> action) {
    if (!plugin.isEnabled()) return;
    Player player = plugin.getServer().getPlayer(playerId);
    if (player == null || !player.isOnline()) return;
    try {
        action.accept(player);
    } catch (RuntimeException e) {
        plugin.getLogger().log(Level.WARNING, "Dialog button action failed for " + player.getName(), e);
    }
}
```

### ConfirmDialog.java（確認鍵在右）

```java
Dialogs.Button cancel = dialogs.close(Component.text("Cancel"));
Dialogs.Button confirm = dialogs.button(MINI.deserialize("<green>Confirm"), onConfirm);
Dialogs.Page page = Dialogs.Page.of(title, List.of(cancel, confirm)).withColumns(2);
```

### PreferencesDialog.java（輸入欄位）

```java
DialogInput.text("nickname", Component.text("Nickname")).maxLength(16).build();
DialogInput.bool("notify", Component.text("Notifications")).initial(true).build();
DialogInput.numberRange("radius", Component.text("Radius"), 1f, 10f).step(1f).build();
// 讀取：getText / getBoolean / getFloat（單選用 getText 取得選項 id）
```

### PauseMenuBootstrap.java（暫停選單）

```java
RegistryEvents.DIALOG.compose().newHandler(event ->
    event.registry().register(DialogKeys.create(MENU_KEY), b -> b.base(base).type(type)));
LifecycleEvents.TAGS.postFlatten(RegistryKey.DIALOG), event ->
    event.registrar().addToTag(DialogTagKeys.PAUSE_SCREEN_ADDITIONS, Set.of(DialogKeys.create(MENU_KEY)));
```

---

## 規則

- 回呼只攜帶 UUID；重新 `getPlayer` 並確認在線、`plugin.isEnabled()`；動作拋出的例外要記錄，不要丟進封包處理
- `afterAction = NONE` 的頁面每次點擊都重建按鈕回呼，這類頁面的 `lifetime` 用 2 分鐘
- 確認鍵在右：`multiAction([取消, 確認])`，不用 `DialogType.confirmation`；不設 `exitAction` 讓 Esc 純關閉
- `afterAction`：`CLOSE` 一次性動作、`NONE` 原地重繪（按鍵須自行 `closeDialog()`）、`WAIT_FOR_RESPONSE` 非同步等待
- `customClick` 的 `uses` / `lifetime` 會失效，每次開頁重建 Dialog
- bootstrap 不拋例外、不在 `bootstrap()` 本體碰 Dialog API，錯誤收集後在 `onEnable` 印出

---

## 執行緒安全

- Dialog 回呼在伺服器執行緒執行（Paper 26.3 與 1.21.11 原始碼：`handleCustomClickAction` 先 `ensureRunningOnSameThread`），Paper 上不需要 `runTask`；Folia 未驗證，改用 `player.getScheduler()`
- 回呼內若再轉到非同步，回來時要回到伺服器執行緒才能碰 Bukkit API
- 資料庫／HTTP 走非同步，完成後回主執行緒重新驗證再顯示結果
