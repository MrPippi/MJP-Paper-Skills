# examples — nms-boss-event

## Example 1: Show a quest progress Boss Bar

**Input:**
```
package_name: com.example.display
per_player: true
```

**Output — show a Boss Bar when a player enters the quest zone:**
```java
private final BossBarManager bossBarManager = new BossBarManager(plugin);

@EventHandler
public void onMove(PlayerMoveEvent event) {
    if (!event.hasChangedBlock()) return;   // ignore head rotation and tiny moves
    Player player = event.getPlayer();

    if (isInQuestZone(player.getLocation())) {
        NmsBossBar bar = bossBarManager.getOrCreate(
            player,
            "§6§lMain Quest: Find the Artifact",
            BossEvent.BossBarColor.YELLOW,
            BossEvent.BossBarOverlay.PROGRESS
        );
        bar.setProgress(getQuestProgress(player)); // 0.0 - 1.0
    } else {
        bossBarManager.remove(player);   // does nothing when the player has no bar
    }
}
```

---

## Example 2: Update Boss Bar progress every second

**Input:**
```
package_name: com.example.display
```

**Output — RaceCountdown.java:**
```java
package com.example.display;

import net.minecraft.world.BossEvent;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

/** A countdown bar for everyone online, also for players who join while it runs. Give it its own BossBarManager: it removes all bars at the end. */
public final class RaceCountdown extends BukkitRunnable {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final BossBarManager bars;
    private final int durationSeconds;
    private int remaining;

    public RaceCountdown(Plugin plugin, BossBarManager bars, int durationSeconds) {
        this.plugin = plugin;
        this.bars = bars;
        this.durationSeconds = durationSeconds;
        this.remaining = durationSeconds;
    }

    /** A BukkitRunnable is started through its own method; BukkitScheduler#runTaskTimer throws UnsupportedOperationException for it. */
    public void start() {
        runTaskTimer(plugin, 0L, TICKS_PER_SECOND);
    }

    @Override
    public void run() {
        if (remaining <= 0) {
            bars.removeAll();
            cancel();
            return;
        }
        String title = "§c⏱ Time left: §f" + remaining + "§c s";
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            bars.getOrCreate(player, title, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS); // update() ignores players without a bar
            bars.update(player, title, (float) remaining / durationSeconds);
        }
        remaining--;
    }
}
```

**Usage:**
```java
new RaceCountdown(plugin, new BossBarManager(plugin), 60).start();
```

---

## Example 3: Boss fight HP display

**Input:**
```
package_name: com.example.display
per_player: false
```

**Output — server-wide shared boss HP display (a single ServerBossEvent for many players):**
```java
// Create the shared Boss Bar
NmsBossBar bossBar = new NmsBossBar(
    "§4§lAbyssal Dragon — 100%",
    BossEvent.BossBarColor.RED,
    BossEvent.BossBarOverlay.NOTCHED_20
);
bossBar.setDarkenScreen(true);    // Darken the screen
bossBar.setPlayBossMusic(true);   // Play boss music

// Show to all players on the server
for (Player p : Bukkit.getOnlinePlayers()) {
    bossBar.addPlayer(p);
}

// The bar holds its players strongly: add joiners, and remove quitters or the ServerPlayer objects leak
@EventHandler
public void onJoin(PlayerJoinEvent event) {
    bossBar.addPlayer(event.getPlayer());
}

@EventHandler
public void onQuit(PlayerQuitEvent event) {
    bossBar.removePlayer(event.getPlayer());
}

// Update when the boss takes damage
void onBossDamage(double currentHp, double maxHp) {
    float progress = (float) (currentHp / maxHp);
    int percent = (int) (progress * 100);
    bossBar.setProgress(progress);
    bossBar.setTitle("§4§lAbyssal Dragon — " + percent + "%");

    // Turn yellow when HP drops below 50%
    if (progress < 0.5f) {
        bossBar.setColor(BossEvent.BossBarColor.YELLOW);
    }
    // Turn white when HP drops below 20% (flashing effect; in practice this just changes the bar color)
    if (progress < 0.2f) {
        bossBar.setColor(BossEvent.BossBarColor.WHITE);
    }
}

// Remove when the boss dies (and in onDisable)
void onBossDeath() {
    bossBar.removeAllPlayers();
}
```

---

## Example 4: Multi-quest system with per-player progress

**Input:**
```
package_name: com.example.display
per_player: true
```

**Output — each player sees different quest progress:**
```java
// Refresh every player's personal quest progress
public void refreshAllBars() {
    for (Player player : Bukkit.getOnlinePlayers()) {
        Quest quest = questManager.getActiveQuest(player);
        if (quest == null) {
            bossBarManager.remove(player);
            continue;
        }

        String title = "§b§l" + quest.getName() + " §7(" +
            quest.getCompleted() + "/" + quest.getTotal() + ")";
        float progress = quest.getTotal() == 0 ? 0f : (float) quest.getCompleted() / quest.getTotal();

        bossBarManager.getOrCreate(player, title, BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
        bossBarManager.update(player, title, progress); // does nothing for a player without a bar
    }
}
```
