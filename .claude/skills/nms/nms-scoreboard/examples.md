# examples — nms-scoreboard

## Example 1: Show a player stats sidebar

**Input:**
```
package_name: com.example.display
manager_class_name: ScoreboardManager
display_slot: sidebar
per_player: true
```

**Output — StatsSidebar.java, shown on join and forgotten on quit:**
```java
package com.example.display;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;

public final class StatsSidebar implements Listener {

    private static final String DIVIDER = "§7─────────────";

    private final ScoreboardManager sidebars;

    public StatsSidebar(ScoreboardManager sidebars) {
        this.sidebars = sidebars;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        new SidebarDisplay("§6§lMyServer", List.of(
            DIVIDER,
            "§fPlayer: §e" + player.getName(),
            "§fLevel: §a" + player.getLevel(),
            DIVIDER,                              // equal text is fine: every line has its own id
            "§7play.example.com"
        )).show(sidebars, player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sidebars.remove(event.getPlayer());
    }
}
```

---

## Example 2: Dynamically update sidebar scores

**Input:**
```
package_name: com.example.display
per_player: true
```

**Output — update the player's coin display every 5 seconds, sending a packet only when the value changed:**
```java
private final ScoreboardManager sidebars = new ScoreboardManager();
private final Map<UUID, Integer> lastCoins = new HashMap<>();

// Start the repeating task in onEnable
Bukkit.getScheduler().runTaskTimer(plugin, () -> {
    for (Player player : Bukkit.getOnlinePlayers()) {
        int coins = economy.getBalance(player);
        Integer previous = lastCoins.put(player.getUniqueId(), coins);
        if (previous == null || previous != coins) {
            sidebars.setLine(player, "coins", "§fCoins: §6" + coins, 12); // same id: replaces the old text
        }
    }
}, 0L, 100L); // Every 100 ticks (5 seconds)

// Clean up when the player leaves
@EventHandler
public void onQuit(PlayerQuitEvent event) {
    lastCoins.remove(event.getPlayer().getUniqueId());
    sidebars.remove(event.getPlayer());
}
```

---

## Example 3: Team prefix/suffix for rank display

**Input:**
```
package_name: com.example.display
```

**Output — set the tablist prefix by player rank:**
```java
private final TeamManager teamManager = new TeamManager();

public void setPlayerRank(Player player, String rank, String color) {
    String teamName = "rank_" + rank;
    // Create the team and set the prefix
    teamManager.setTeam(teamName, color + "[" + rank + "] ", "");
    // Add the player to the team
    teamManager.addPlayer(player, teamName);
}

// Usage
setPlayerRank(player, "VIP", "§6");    // Gold [VIP]
setPlayerRank(player, "Admin", "§c");  // Red [Admin]
setPlayerRank(player, "Member", "§7"); // Gray [Member]
```

---

## Example 4: Hide the sidebar on death, show another one after respawning

**Input:**
```
package_name: com.example.display
```

**Output:**
```java
@EventHandler
public void onDeath(PlayerDeathEvent event) {
    sidebars.remove(event.getEntity());
}

@EventHandler
public void onRespawn(PlayerPostRespawnEvent event) {
    new SidebarDisplay("§6§lMyServer", List.of("§cYou have died!")).show(sidebars, event.getPlayer());
}
```
