# Paper Scoreboard — Examples

## Example 1: Arena sidebar shared by all players of a match

**Input:**
```
in my arena game everyone in the match sees the same sidebar: time left, red and blue score. Team mates have coloured names and cannot hurt each other
```

**Output — one shared scoreboard per match, because every viewer sees the same:**

```java
package com.example.board.match;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The scoreboard of one match. Main thread only. */
public final class MatchBoard {

    public enum Side {
        RED(NamedTextColor.RED), BLUE(NamedTextColor.BLUE);

        private final NamedTextColor color;

        Side(NamedTextColor color) {
            this.color = color;
        }
    }

    private static final int LINES = 4;

    private final Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
    private final Objective sidebar = board.registerNewObjective("match", Criteria.DUMMY, Component.text("Arena", NamedTextColor.GOLD));
    private final Map<UUID, Scoreboard> previous = new HashMap<>();

    public MatchBoard() {
        for (Side side : Side.values()) {
            Team team = board.registerNewTeam(side.name());
            team.color(side.color);
            team.setAllowFriendlyFire(false);            // works because the players of the match use this board
            team.setCanSeeFriendlyInvisibles(true);
        }
        sidebar.numberFormat(NumberFormat.blank());
        update(0, 0, 0);
        for (int i = 0; i < LINES; i++) {
            sidebar.getScore("line_" + i).setScore(LINES - i);
        }
        sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
    }

    public void join(Player player, Side side) {
        previous.putIfAbsent(player.getUniqueId(), player.getScoreboard());
        board.getTeam(side.name()).addEntry(player.getName());
        player.setScoreboard(board);
    }

    /** Gives the player the scoreboard they had before the match, for example their lobby sidebar. */
    public void leave(Player player) {
        Team team = board.getEntryTeam(player.getName());
        if (team != null) {
            team.removeEntry(player.getName());
        }
        Scoreboard before = previous.remove(player.getUniqueId());
        if (before != null && player.isOnline() && player.getScoreboard() == board) {
            player.setScoreboard(before);
        }
    }

    /** Call once per second. {@code customName} sends a packet only if the text changed. */
    public void update(int secondsLeft, int red, int blue) {
        line(0, Component.text("Time  %d:%02d".formatted(secondsLeft / 60, secondsLeft % 60)));
        line(1, Component.empty());
        line(2, Component.text("Red   " + red, NamedTextColor.RED));
        line(3, Component.text("Blue  " + blue, NamedTextColor.BLUE));
    }

    private void line(int index, Component text) {
        sidebar.getScore("line_" + index).customName(text);
    }
}
```

Points:
- One board for the whole match: each change is written once, however many players watch
- `setAllowFriendlyFire(false)` is checked on the attacker's scoreboard; it works here because every player of the match uses this one
- `leave` returns to the scoreboard the player had before. While a player is in a match, the lobby's `PlayerBoard` sees `isShown() == false` and stays quiet; afterwards it continues

---

## Example 2: Health below the name

**Input:**
```
show each player's health as a number with a heart under their name tag
```

**Output — a DUMMY objective that the plugin fills:**

```java
package com.example.board.health;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import com.example.board.Boards;
import com.example.board.PlayerBoard;

/** Run {@link #refresh} from a task every 10 ticks on the main thread. */
public final class HealthBelowName {

    private static final String OBJECTIVE = "health";

    private final Boards boards;

    public HealthBelowName(Boards boards) {
        this.boards = boards;
    }

    public void refresh() {
        for (PlayerBoard viewer : boards.all()) {
            Objective objective = objective(viewer.scoreboard());
            for (Player target : Bukkit.getOnlinePlayers()) {
                // sends a packet only when the number changed
                objective.getScore(target.getName()).setScore((int) Math.ceil(target.getHealth()));
            }
        }
    }

    private static Objective objective(Scoreboard board) {
        Objective existing = board.getObjective(OBJECTIVE);
        if (existing != null) {
            return existing;
        }
        Objective created = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, Component.text("❤", NamedTextColor.RED));
        created.numberFormat(NumberFormat.noStyle());
        created.setDisplaySlot(DisplaySlot.BELOW_NAME);
        return created;
    }
}
```

Points:
- `Criteria.HEALTH` looks like the obvious choice, but a new objective starts empty and the server writes a value only when a player's health changes. It is also read-only: `setScore` throws `IllegalStateException: Cannot modify read-only score`
- The objective must exist on every viewer's board, like the rank teams
- The number and the title are drawn under the name only within about 10 blocks
