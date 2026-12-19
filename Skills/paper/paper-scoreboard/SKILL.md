---
name: paper-scoreboard
description: "Paper 計分板（純 Bukkit API，不用 NMS）：每位玩家獨立的側邊欄，固定行＋customName 不閃爍、只送有變的行、隱藏右側紅字；名牌前綴與顏色、Tab 排序與頁首頁尾；不和其他插件搶計分板、不寫進 scoreboard.dat / Paper scoreboards with the plain Bukkit API, no NMS: per-player sidebars with fixed lines and customName that never flicker and send only changed lines, hidden score numbers; name tag prefixes and colors, tab list order, header and footer; no fighting with other scoreboard plugins and nothing saved to scoreboard.dat"
---

# Paper Scoreboard

## Skill Name

`paper-scoreboard`

## Purpose

Sidebars, name tag prefixes and tab list order with the normal Bukkit API. Since 1.20.3 every score has its own display name and number format, and Paper exposes both (`Score#customName`, `NumberFormat`), so the old tricks (invisible `§` entries, one team per line, NMS packets) are no longer needed.

| Problem | Approach in this template |
|------|------|
| Sidebar flickers on every refresh | The objective is never re-registered. 15 fixed entries, the visible text is each score's `customName` |
| Two lines with the same text collapse into one | The entry (`line_0` …) is the identity, the text is only its display name |
| Red numbers on the right | `objective.numberFormat(NumberFormat.blank())`, once per objective |
| Wasted packets | Only changed lines are written; an unchanged refresh sends nothing |
| Other players see my lines | One `Scoreboard` per player (`getNewScoreboard()`) |
| Prefixes disappear for players with a sidebar | Name tags come from the **viewer's** scoreboard, so the rank teams are created on every board |
| Another plugin sets its own scoreboard | The board stops updating for that player instead of fighting over it |
| `scoreboard.dat` fills with plugin teams | Nothing is written to the main scoreboard |

Observed at runtime (Paper 26.3 and 1.21.11, two simulated clients, packets counted):

| Behavior | Result |
|------|------|
| `update` with the same title and lines | 0 packets |
| One line changed | exactly 1 score packet, only to that viewer |
| Two fewer lines | 2 reset packets, the other lines untouched |
| `numberFormat(...)` or `displayName(...)` with the value already set | a packet every time, so set them only when they change |
| 20 lines passed | 15 shown (the client draws no more) |
| `getNewScoreboard()` off the main thread | `IllegalStateException: Asynchronous scoreboard creation!` |
| Vanilla `/team` with friendly fire off on the main scoreboard | works while the attacker uses the main scoreboard; stops working once the attacker has their own board |

## Paper Version Requirements

- Paper 1.21.11 / 26.3: `Score#customName`, `Objective#numberFormat`, `Team#prefix(Component)`, `Player#setPlayerListOrder` have the same signatures on both; compile-verified on both
- **Folia**: not supported. Scoreboards are global state, and Folia does not implement `getNewScoreboard` / `setScoreboard`
- **Spigot**: Core portable. Spigot has no `Score#customName(Component)` or `NumberFormat`

## Triggers

- 「側邊欄」「Bukkit 計分板」「個人計分板」「per-player scoreboard」「sidebar 閃爍」「計分板閃爍」
- 「名牌前綴」「nametag」「tab 排序」「tab header」「隱藏計分板數字」「NumberFormat」「Score customName」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `title` / `lines` | server name, coins, online count | What the sidebar shows, as Components |
| `ranks` | admin, vip, default | Tab order, prefix and name color |
| `refresh_ticks` | `20` | How often the lines are computed |

## Outputs

- `PlayerBoard.java` — one player's scoreboard: sidebar lines with diffing, rank teams
- `Rank.java` — immutable rank: tab order, prefix, name color
- `Boards.java` — creates a board on join, keeps every board's teams in sync, releases it on quit
- `ScoreboardPlugin.java` — wiring, refresh task, tab list header and footer

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). Only `paper-api` (`compileOnly`).

## Code Template

### `Rank.java`

```java
package com.example.board;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * How a player's name looks. {@code order} sorts the tab list: higher is further up.
 * Only the 16 named colors work for names above the head; the prefix can use any color.
 */
public record Rank(String id, int order, Component prefix, NamedTextColor nameColor) {

    public Rank {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Rank id must not be blank");
        }
        if (order < 0) {
            throw new IllegalArgumentException("Rank order must not be negative: " + order);   // setPlayerListOrder rejects it
        }
    }
}
```

### `PlayerBoard.java`

```java
package com.example.board;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;

/**
 * The scoreboard one player looks at. The lines are fixed entries whose visible text is the score's custom name, so a line
 * changes in place: no flicker, and two lines may have the same text. Main thread only.
 */
public final class PlayerBoard {

    /** The client draws at most 15 lines. */
    public static final int MAX_LINES = 15;

    private static final String OBJECTIVE = "sidebar";

    private final Player viewer;
    private final Scoreboard board;
    private Objective sidebar;
    private Component title = Component.empty();
    private List<Component> lines = List.of();

    /** Creates the scoreboard and shows it to the player. Not possible before PlayerJoinEvent. */
    public PlayerBoard(Player viewer) {
        this.viewer = viewer;
        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
    }

    void show() {
        viewer.setScoreboard(board);
    }

    /** False when another plugin has given the player a different scoreboard. */
    public boolean isShown() {
        return viewer.getScoreboard() == board;
    }

    /** Shows these lines, top to bottom. Sends only what changed; an empty list hides the sidebar. */
    public void update(Component newTitle, List<Component> newLines) {
        if (!isShown()) {
            return;                                  // another plugin owns the player's scoreboard now: do not fight over it
        }
        List<Component> next = List.copyOf(newLines.size() > MAX_LINES ? newLines.subList(0, MAX_LINES) : newLines);
        if (next.isEmpty()) {
            hideSidebar();
            return;
        }
        boolean created = sidebar == null;
        if (created) {
            sidebar = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, newTitle);
            sidebar.numberFormat(NumberFormat.blank());          // hides the numbers of every line
        } else if (!newTitle.equals(title)) {
            sidebar.displayName(newTitle);                       // sends a packet even if the title is the same
        }
        for (int i = 0; i < next.size(); i++) {
            if (i >= lines.size()) {
                Score score = sidebar.getScore(entry(i));
                score.customName(next.get(i));                   // first, so the entry name is never visible
                score.setScore(MAX_LINES - i);                   // the client sorts by score, highest on top
            } else if (!next.get(i).equals(lines.get(i))) {
                sidebar.getScore(entry(i)).customName(next.get(i));
            }
        }
        for (int i = next.size(); i < lines.size(); i++) {
            sidebar.getScore(entry(i)).resetScore();
        }
        if (created) {
            sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);         // last: the client gets the finished sidebar
        }
        title = newTitle;
        lines = next;
    }

    public void hideSidebar() {
        if (sidebar != null) {
            sidebar.unregister();
            sidebar = null;
            lines = List.of();
        }
    }

    /** Puts {@code name} into the team of its rank on this board; null removes it. A name is in at most one team per board. */
    void tag(String name, Rank rank) {
        Team current = board.getEntryTeam(name);
        if (rank == null) {
            if (current != null) {
                current.removeEntry(name);
            }
            return;
        }
        Team team = board.getTeam(rank.id());
        if (team == null) {
            team = board.registerNewTeam(rank.id());
            team.prefix(rank.prefix());
            team.color(rank.nameColor());
        }
        if (!team.equals(current)) {
            team.addEntry(name);                                 // also leaves the previous team
        }
    }

    /** Back to the server's main scoreboard, unless another plugin has replaced this one. */
    void release() {
        if (viewer.isOnline() && isShown()) {
            viewer.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    public Scoreboard scoreboard() {
        return board;
    }

    private static String entry(int line) {
        return "line_" + line;
    }
}
```

### `Boards.java`

```java
package com.example.board;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * One {@link PlayerBoard} per online player. A name tag is read from the scoreboard of whoever looks at it, so each player's
 * rank is written to every board. Main thread only.
 */
public final class Boards implements Listener {

    private final Function<Player, Rank> ranks;
    private final Map<UUID, PlayerBoard> boards = new HashMap<>();

    /** @param ranks the rank of an online player, from a cache: it is called on the main thread */
    public Boards(Function<Player, Rank> ranks) {
        this.ranks = ranks;
    }

    @EventHandler(priority = EventPriority.LOW)          // before plugins that want to replace the scoreboard on join
    public void onJoin(PlayerJoinEvent event) {
        add(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
        boards.values().forEach(board -> board.tag(event.getPlayer().getName(), null));
    }

    /** Also call it for every online player in onEnable, for a plugin loaded while players are online. */
    public void add(Player player) {
        PlayerBoard board = new PlayerBoard(player);
        for (Player other : Bukkit.getOnlinePlayers()) {
            board.tag(other.getName(), ranks.apply(other));
        }
        boards.put(player.getUniqueId(), board);
        board.show();                                    // after the teams: the client gets them in one go
        refreshRank(player);
    }

    /** Call after a player's rank changed. */
    public void refreshRank(Player player) {
        Rank rank = ranks.apply(player);
        player.setPlayerListOrder(rank.order());
        boards.values().forEach(board -> board.tag(player.getName(), rank));
    }

    public Optional<PlayerBoard> of(Player player) {
        return Optional.ofNullable(boards.get(player.getUniqueId()));
    }

    public Collection<PlayerBoard> all() {
        return List.copyOf(boards.values());
    }

    /** Call from onDisable: players go back to the main scoreboard, otherwise the frozen sidebar stays until they rejoin. */
    public void releaseAll() {
        boards.values().forEach(PlayerBoard::release);
        boards.clear();
        Bukkit.getOnlinePlayers().forEach(player -> player.setPlayerListOrder(0));
    }
}
```

### `ScoreboardPlugin.java`

```java
package com.example.board;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class ScoreboardPlugin extends JavaPlugin implements Listener {

    private static final long REFRESH_TICKS = 20L;

    private static final Rank ADMIN = new Rank("admin", 100, Component.text("[Admin] ", NamedTextColor.RED), NamedTextColor.RED);
    private static final Rank MEMBER = new Rank("member", 0, Component.empty(), NamedTextColor.GRAY);

    private static final Component TITLE = Component.text("My Server", NamedTextColor.GOLD, TextDecoration.BOLD);

    private Boards boards;

    @Override
    public void onEnable() {
        boards = new Boards(player -> player.hasPermission("example.admin") ? ADMIN : MEMBER);
        getServer().getPluginManager().registerEvents(boards, this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getOnlinePlayers().forEach(boards::add);
        getServer().getScheduler().runTaskTimer(this, this::refresh, 1L, REFRESH_TICKS);
    }

    @Override
    public void onDisable() {
        if (boards != null) {
            boards.releaseAll();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // The tab list header and footer do not belong to a scoreboard; once per join is enough for static text
        event.getPlayer().sendPlayerListHeaderAndFooter(TITLE, Component.text("play.example.com", NamedTextColor.GRAY));
    }

    private void refresh() {
        int online = getServer().getOnlinePlayers().size();
        for (Player player : getServer().getOnlinePlayers()) {
            boards.of(player).ifPresent(board -> board.update(TITLE, lines(player, online)));
        }
    }

    /** Cheap values only: this runs every second for every player. Read balances and statistics from a cache. */
    private static List<Component> lines(Player player, int online) {
        return List.of(
                Component.empty(),
                Component.text("Online: ", NamedTextColor.GRAY).append(Component.text(online, NamedTextColor.WHITE)),
                Component.text("World: ", NamedTextColor.GRAY).append(Component.text(player.getWorld().getName(), NamedTextColor.WHITE)),
                Component.text("Ping: ", NamedTextColor.GRAY).append(Component.text(player.getPing() + " ms", NamedTextColor.WHITE)),
                Component.empty(),
                Component.text("play.example.com", NamedTextColor.YELLOW));
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/board/
├── Rank.java              <- tab order, prefix, name color
├── PlayerBoard.java       <- one viewer's sidebar and teams
├── Boards.java            <- join / quit, keeps all boards in sync
└── ScoreboardPlugin.java  <- refresh task, header and footer
```

## Thread Safety

- All scoreboard calls belong on the main thread. Creating a scoreboard off it throws; other calls do not check and can corrupt the maps behind them
- `ranks` and `lines` run on the main thread for every player: load permissions, balances and statistics asynchronously, cache them, and read the cache here
- See [`references/paper-threading.md`](references/paper-threading.md)

### Key Techniques

| Topic | Approach |
|------|------|
| Update without flicker | Keep the objective and its entries; change only `customName` |
| Line order | Fixed scores 15, 14, 13 …; a line never changes its score |
| Show and fill | Register, fill, then `setDisplaySlot`: an objective without a slot sends nothing |
| Name tags | `Team#prefix`, `Team#color` on **every viewer's** board; the entry is the player name, for a non-player entity its UUID string |
| Tab list order | `Player#setPlayerListOrder(int)`, higher first. Only when it is equal does the client sort by team name |
| Tab list name | `Player#playerListName(Component)` replaces the whole name, including the team prefix |
| Same content for everyone | One shared `Scoreboard` for all viewers instead of one per player (see `examples.md`) |
| Cost | Each changed line loops over all online players on the server to find the viewers. With hundreds of players keep fast-changing lines (timers with tenths, coordinates) out of per-player boards |

### What a personal scoreboard replaces

A player sees exactly one scoreboard. While they have their own, for them:

- objectives and teams of the main scoreboard (`/scoreboard`, `/team`, data packs) are not displayed
- the client takes name colors, collision rules and friendly invisibility from the personal board
- friendly fire between players is decided by the **attacker's** board (`Player#getScoreboard()`), so a vanilla team with friendly fire off no longer protects its members from them. If you need it, call `setAllowFriendlyFire(false)` on the team on every board, or cancel the damage event

## Fallback

| Error | Cause | Fix |
|------|------|------|
| Sidebar flickers | Objective unregistered and registered on each refresh | Keep it, change `customName` only (this template) |
| A line is missing when two lines are equal | The text was used as the entry | Fixed entries plus `customName` |
| Prefix shows for some viewers only | Team created on one board (or only on the main one) | Write the team to every viewer's board |
| `IllegalStateException: Cannot set scoreboard yet (invalid player connection)` | `setScoreboard` before the player joined (login or spawn location events) | Wait for `PlayerJoinEvent` |
| `IllegalStateException: Asynchronous scoreboard creation!` | `getNewScoreboard()` from an async task | Compute async, touch the scoreboard on the main thread |
| `IllegalStateException: Unregistered scoreboard component` | An `Objective` or `Team` kept after `unregister()` | Drop the reference when unregistering |
| Sidebar freezes after another plugin is installed | That plugin called `setScoreboard` | Use one scoreboard plugin, or let the other one own the sidebar (`isShown()` tells you) |
| Health below the name shows 0 for everyone | `Criteria.HEALTH` only changes when the health changes | See example 2 in `examples.md` |
| Folia: `UnsupportedOperationException` | Scoreboard API not implemented there | No sidebar on Folia with this API |
