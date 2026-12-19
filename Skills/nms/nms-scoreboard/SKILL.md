---
name: nms-scoreboard
description: "透過 NMS Scoreboard/Objective/Team API 操作 sidebar、tablist 顯示名稱與計分板（Paper NMS + Mojang-mapped）/ Operate sidebar, tablist, and scoreboard via NMS Scoreboard/Objective/Team API"
---

# NMS Scoreboard

## Skill Name

`nms-scoreboard`

## Purpose

Operate the sidebar scoreboard, tablist display names, and player prefix/suffix directly through NMS `Scoreboard`, `Objective`, and `Team`, with packets only (no scoreboard state on the server for the sidebar).

### Alternatives

The Paper API covers sidebars too: per-player scoreboards (`Player#setScoreboard`), `Objective#displayName(Component)`, `Objective#numberFormat`, `Score#customName(Component)`, and `Score#numberFormat`. `paper-scoreboard` is a complete template for that. Prefer it unless you want packet-only boards that leave no server-side state.

## NMS Version Requirements

- Paper 1.21.11 / 26.3 (both versions compile-verified; version differences are marked with a trailing `// @1.21.11:`)
- Paperweight userdev 2.0.0-beta.24+
- Mojang official names (Minecraft is no longer obfuscated since 26.1)
- **Spigot**: Paper only — built on the Paperweight dev bundle, which exists only for Paper (see `references/paper-nms-platform.md` §9)

## Triggers

- 「scoreboard」「sidebar」「tablist」「Objective NMS」「Team NMS」
- 「計分板」「nms scoreboard」「player list name」「prefix suffix」
- 「顯示板」「nms sidebar」「分數顯示」

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `package_name` | `com.example.display` | Package of the generated classes |
| `manager_class_name` | `ScoreboardManager` | Name of the manager class |
| `display_slot` | `sidebar` / `list` / `below_name` | Display position |
| `per_player` | `true` | Whether each player gets an independent scoreboard |

## Outputs

- `ScoreboardManager.java` — scoreboard creation and update utility
- `SidebarDisplay.java` — sidebar line content management
- `TeamManager.java` — team prefix/suffix/tablist management

## Build Setup

See [`references/paper-nms-platform.md`](references/paper-nms-platform.md). Key dependency:

```groovy
dependencies {
    paperweight.paperDevBundle('26.3.build.277-stable')
}
```

## Code Template

### `ScoreboardManager.java`

```java
package com.example.display;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-player sidebar that exists only in packets: the objective is never registered on the server scoreboard.
 *
 * <p>Every line has a fixed id ("coins") that is sent as the score's owner; the visible text goes into the separate display field.
 * Using the text itself as the owner adds a new line on every change and merges two lines with the same text.
 */
@SuppressWarnings("UnstableApiUsage")
public class ScoreboardManager {

    private static final String OBJECTIVE_NAME = "mps_sidebar";
    private static final String DEFAULT_TITLE = "§6§lMy Server";

    /** Objectives the client currently has. Adding the same name twice makes a client fail, so it is sent only once. */
    private final Map<UUID, Objective> shown = new HashMap<>();

    /** Shows the sidebar if needed and sets its title. */
    public void setTitle(Player player, String title) {
        Objective objective = shown.get(player.getUniqueId());
        if (objective == null) {
            show(player, title);
            return;
        }
        objective.setDisplayName(Component.literal(title));
        send(player, new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_CHANGE));
    }

    /**
     * Creates or updates one line. Lines are sorted by score, the highest at the top; a client shows at most 15.
     * The last packet argument is the number format: empty shows the red score number on the right,
     * {@code Optional.of(net.minecraft.network.chat.numbers.BlankFormat.INSTANCE)} hides it.
     */
    public void setLine(Player player, String lineId, String text, int score) {
        if (!shown.containsKey(player.getUniqueId())) {
            show(player, DEFAULT_TITLE);
        }
        send(player, new ClientboundSetScorePacket(
            lineId, OBJECTIVE_NAME, score, Optional.of(Component.literal(text)), Optional.empty()));
    }

    /** Removes one line; does nothing when the line does not exist. */
    public void removeLine(Player player, String lineId) {
        if (shown.containsKey(player.getUniqueId())) {
            send(player, new ClientboundResetScorePacket(lineId, OBJECTIVE_NAME));
        }
    }

    /** Removes the sidebar with all its lines. Also call it in PlayerQuitEvent, or a rejoining player sees nothing. */
    public void remove(Player player) {
        Objective objective = shown.remove(player.getUniqueId());
        if (objective != null && player.isOnline()) {
            send(player, new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_REMOVE));
        }
    }

    private void show(Player player, String title) {
        Objective objective = new Scoreboard().addObjective(
            OBJECTIVE_NAME, ObjectiveCriteria.DUMMY, Component.literal(title), ObjectiveCriteria.RenderType.INTEGER, true, null);
        shown.put(player.getUniqueId(), objective);
        send(player, new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_ADD));
        send(player, new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
    }

    private static void send(Player player, Packet<?> packet) {
        ((CraftPlayer) player).getHandle().connection.send(packet);
    }
}
```

### `SidebarDisplay.java` (a complete sidebar, replaced as a whole)

```java
package com.example.display;

import org.bukkit.entity.Player;

import java.util.List;

/** A fixed set of lines, from top to bottom. Shown through ScoreboardManager, so its remove() and setLine() work on it. */
public record SidebarDisplay(String title, List<String> lines) {

    public SidebarDisplay {
        lines = List.copyOf(lines);
    }

    /** Id of the line at {@code index} (0 = top), for updating it later with {@link ScoreboardManager#setLine}. */
    public static String lineId(int index) {
        return "line_" + index;
    }

    /** Replaces whatever sidebar the player had. */
    public void show(ScoreboardManager manager, Player player) {
        manager.remove(player);
        manager.setTitle(player, title);
        for (int i = 0; i < lines.size(); i++) {
            manager.setLine(player, lineId(i), lines.get(i), lines.size() - i);
        }
    }
}
```

### `TeamManager.java` (prefix/suffix/tablist)

```java
package com.example.display;

import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.entity.Player;

@SuppressWarnings("UnstableApiUsage")
public class TeamManager {

    private final Scoreboard scoreboard;

    public TeamManager() {
        this.scoreboard = ((CraftServer) Bukkit.getServer()).getServer().getScoreboard();
    }

    /** Creates or gets a Team and sets its prefix and suffix. */
    public PlayerTeam setTeam(String teamName, String prefix, String suffix) {
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
        }
        team.setPlayerPrefix(Component.literal(prefix));
        team.setPlayerSuffix(Component.literal(suffix));
        return team;
    }

    /** Adds a player to a Team. */
    public void addPlayer(Player player, String teamName) {
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) team = scoreboard.addPlayerTeam(teamName);
        scoreboard.addPlayerToTeam(player.getName(), team);
    }

    /**
     * Removes the player's Team membership; does nothing when the player is in no team. These teams live on the main server scoreboard,
     * which is saved to disk: remove the membership (and unused teams) when players quit.
     */
    public void removePlayer(Player player) {
        scoreboard.removePlayerFromTeam(player.getName());
    }
}
```

## Recommended Directory Structure

```
src/main/java/com/example/
├── MyNmsPlugin.java
└── display/
    ├── ScoreboardManager.java
    ├── SidebarDisplay.java
    └── TeamManager.java
```

## Thread Safety

- ⚠️ All Scoreboard/Objective/Team operations **must be called on the main thread**
- ✅ `connection.send()` may be called from any thread, but packet construction must be completed on the main thread
- See [`references/nms-threading.md`](references/nms-threading.md)

## Fallback

| Error | Cause | Fix |
|------|------|------|
| Sidebar is not displayed | The client never received the objective and the SIDEBAR slot packet before the scores | `setLine` / `setTitle` send them on first use |
| Sidebar is missing after a player rejoins | The manager still thinks the client has the objective | Call `remove()` in PlayerQuitEvent |
| Old values stay below the new one | The text was used as the score's owner, so each change is a new line | Use a fixed line id and put the text in the packet's display field (`setLine`) |
| Two equal lines (dividers) show only once | Both have the same owner | Give each line its own id |
| Client disconnects with `An objective with the name '...' already exists!` | The objective was added twice | Remove it first, or change it with `METHOD_CHANGE` |
| Team prefix has no effect | The player has another scoreboard (`Player#setScoreboard`) than the main one | Use the main scoreboard, or add the team to that one |
