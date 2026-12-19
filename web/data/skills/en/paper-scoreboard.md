# Paper Scoreboard

## Purpose

Since 1.20.3 every score has its own display name and number format, and Paper exposes both. Invisible characters, one team per line and NMS packets are no longer needed.

| Problem | Approach |
|------|------|
| The sidebar flickers on every refresh | The objective is never re-registered; 15 fixed entries, the text is their `customName` |
| Two lines with the same text collapse | The entry `line_0`… is the identity, the text is only a display name |
| Red numbers on the right | `objective.numberFormat(NumberFormat.blank())` |
| Prefixes disappear for players with a sidebar | Name tags come from the **viewer's** scoreboard, so every board gets the rank teams |
| Another plugin sets its own scoreboard | Updates stop for that player instead of fighting over it |

Measured with two simulated clients: 0 packets when nothing changed; one changed line sends 1 packet, only to that player.

---

## Platform Requirements

- Paper 1.21.11 / 26.3: same signatures, compile- and runtime-verified on both
- **Folia**: not supported, `getNewScoreboard` and `setScoreboard` are not implemented
- **Spigot**: Core portable, but there is no `Score#customName(Component)` or `NumberFormat`

---

## Generated Code

| File | Role |
|------|------|
| `PlayerBoard.java` | One player's scoreboard: line diffing, rank teams |
| `Boards.java` | Create on join, drop on quit, refresh |
| `Rank.java` | Order, prefix and color |
| `ScoreboardPlugin.java` | Wiring |

### One line

```java
Score score = objective.getScore("line_" + index);   // fixed entry, never shown
score.setScore(MAX_LINES - index);
score.customName(line);                              // the visible text
```

---

## Rules

- Set title, number format and lines only when they change: setting the same value sends a packet too
- At most 15 lines; the client draws no more
- Friendly fire of vanilla `/team` uses the **attacker's** scoreboard. Once players have their own board it no longer applies, so handle it in the plugin

---

## Thread Safety

- Create and change scoreboards on the main thread only; `getNewScoreboard()` throws an `IllegalStateException` elsewhere
- Run database queries asynchronously, cache the result and let the refresh task read it
