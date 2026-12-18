# NMS Scoreboard

## Purpose

Manipulate the sidebar scoreboard, tablist display names, and player prefix/suffix directly through NMS `Scoreboard`, `Objective`, and `Team`, with packets only (no scoreboard state left on the server). The Paper API also has per-player scoreboards (`Player#setScoreboard`); prefer it in the general case.

---

## Platform Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with trailing `// @1.21.11:` comments)
- Paperweight userdev 2.0.0-beta.24+
- Official Mojang names (no longer obfuscated since Minecraft 26.1)
- Java 21 (1.21.11) / 25 (26.3)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper

---

## Generated Code

### ScoreboardManager.java (fixed line ids)

```java
ScoreboardManager sidebars = new ScoreboardManager();
sidebars.setLine(player, "coins", "§fCoins: §6" + coins, 12);   // same id: replaces the old text instead of adding a line
sidebars.remove(player);                                        // also call it in PlayerQuitEvent
```

### SidebarDisplay.java (a whole sidebar)

```java
new SidebarDisplay("§6§lMyServer", List.of(
    "§7---------",
    "§fPlayer: §e" + player.getName(),
    "§7---------"                      // equal text is fine, every line has its own id
)).show(sidebars, player);
```

The line id is the owner in the score packet and the text goes into its display field; with the text as the owner, every update would leave the old line behind.

### TeamManager.java (prefix/suffix)

```java
teamManager.setTeam("vip", "§6[VIP] ", "");
teamManager.addPlayer(player, "vip");
```

---

## Thread Safety

- All Scoreboard/Team operations **must be called on the main thread**
