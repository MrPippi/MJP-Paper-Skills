
# Paper Dialog UI

## Purpose

Use the Paper Dialog API (1.21.7+) for notices, confirmations, multi-button and input forms, and let the bootstrapper attach pages to the ESC pause menu. A thin `Dialogs` wrapper handles the player-online check and the plugin-enabled check in one place (callbacks run on the server thread).

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (compile-verified on both, templates identical on both)
- Pure Paper API, no Paperweight needed
- `api-version` at least `1.21.7`
- **Spigot**: Paper only — the Dialog API (`io.papermc.paper.dialog`, registry events) does not exist in Spigot-API 26.3

---

## Generated Code

### Dialogs.java (callbacks carry a UUID, re-fetch the player)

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

### ConfirmDialog.java (confirm button on the right)

```java
Dialogs.Button cancel = dialogs.close(Component.text("Cancel"));
Dialogs.Button confirm = dialogs.button(MINI.deserialize("<green>Confirm"), onConfirm);
Dialogs.Page page = Dialogs.Page.of(title, List.of(cancel, confirm)).withColumns(2);
```

### PreferencesDialog.java (input fields)

```java
DialogInput.text("nickname", Component.text("Nickname")).maxLength(16).build();
DialogInput.bool("notify", Component.text("Notifications")).initial(true).build();
DialogInput.numberRange("radius", Component.text("Radius"), 1f, 10f).step(1f).build();
// Read: getText / getBoolean / getFloat (for single choice, use getText to get the option id)
```

### PauseMenuBootstrap.java (pause menu)

```java
RegistryEvents.DIALOG.compose().newHandler(event ->
    event.registry().register(DialogKeys.create(MENU_KEY), b -> b.base(base).type(type)));
LifecycleEvents.TAGS.postFlatten(RegistryKey.DIALOG), event ->
    event.registrar().addToTag(DialogTagKeys.PAUSE_SCREEN_ADDITIONS, Set.of(DialogKeys.create(MENU_KEY)));
```

---

## Rules

- Callbacks carry only the UUID; call `getPlayer` again and confirm the player is online and `plugin.isEnabled()`; log exceptions thrown by the action instead of letting them reach packet handling
- `afterAction = NONE` pages register new callbacks for every button on each click, so they use a 2-minute `lifetime`
- Confirm button on the right: `multiAction([cancel, confirm])`, do not use `DialogType.confirmation`; do not set `exitAction` so Esc simply closes
- `afterAction`: `CLOSE` for one-shot actions, `NONE` to redraw in place (the button must call `closeDialog()` itself), `WAIT_FOR_RESPONSE` for async waiting
- `uses` / `lifetime` of `customClick` expire, so rebuild the Dialog every time the page is opened
- bootstrap must not throw and must not touch the Dialog API in the `bootstrap()` body itself; collect errors and print them in `onEnable`

---

## Thread Safety

- Dialog callbacks run on the server thread (Paper 26.3 and 1.21.11 sources: `handleCustomClickAction` starts with `ensureRunningOnSameThread`), so Paper needs no `runTask`; Folia was not checked, use `player.getScheduler()` there
- If the action moves to an async task, return to the server thread before touching the Bukkit API
- Database / HTTP work goes async; when done, return to the main thread, revalidate, and then show the result
