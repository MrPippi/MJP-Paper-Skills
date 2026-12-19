# Paper Mob Goals — Examples

## Example 1: An escort that follows its owner

**Input:**
```
summon an iron golem that follows me for five minutes; it stays a few blocks behind me and teleports if I get too far away
```

**Output — one `MOVE` goal; a temporary mob needs no PDC because it is not saved:**

```java
package com.example.guard.escort;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.EnumSet;
import java.util.UUID;

/** Follows one player: walks when far, stands when near, teleports when very far. */
public final class FollowPlayerGoal implements Goal<Mob> {

    private static final double START_DISTANCE = 6;
    private static final double STOP_DISTANCE = 3;
    private static final double TELEPORT_DISTANCE = 24;
    private static final int REPATH_CALLS = 5;               // 10 ticks

    private final GoalKey<Mob> key;
    private final Mob mob;
    private final UUID owner;                                // not the Player: it would stay in memory after a quit
    private int calls;

    public FollowPlayerGoal(Plugin plugin, Mob mob, UUID owner) {
        this.key = GoalKey.of(Mob.class, new NamespacedKey(plugin, "follow_player"));
        this.mob = mob;
        this.owner = owner;
    }

    public static IronGolem summon(Plugin plugin, Player owner, long lifetimeTicks) {
        IronGolem golem = owner.getWorld().spawn(owner.getLocation(), IronGolem.class, g -> {
            g.setPersistent(false);                          // never saved, so nothing is left after a crash
            g.setPlayerCreated(true);                        // does not attack players
        });
        // 2: below the golem's own melee goal (1), so it still defends; above strolling
        Bukkit.getMobGoals().addGoal((Mob) golem, 2, new FollowPlayerGoal(plugin, golem, owner.getUniqueId()));
        golem.getScheduler().runDelayed(plugin, task -> golem.remove(), null, lifetimeTicks);
        return golem;
    }

    @Override
    public boolean shouldActivate() {
        return distance() > START_DISTANCE;
    }

    @Override
    public boolean shouldStayActive() {
        return distance() > STOP_DISTANCE;
    }

    @Override
    public void start() {
        calls = 0;
    }

    @Override
    public void tick() {
        Player player = Bukkit.getPlayer(owner);
        if (player == null) {
            return;
        }
        Location destination = player.getLocation();
        if (distance() > TELEPORT_DISTANCE) {
            if (!player.isFlying() && !player.isGliding()) {
                mob.teleportAsync(destination);
            }
        } else if (calls++ % REPATH_CALLS == 0) {
            mob.getPathfinder().moveTo(destination, 1.1);
        }
    }

    @Override
    public void stop() {
        mob.getPathfinder().stopPathfinding();
    }

    @Override
    public GoalKey<Mob> getKey() {
        return key;
    }

    @Override
    public EnumSet<GoalType> getTypes() {
        return EnumSet.of(GoalType.MOVE, GoalType.LOOK);
    }

    /** 0 when the owner is offline or in another world: the goal then stays inactive. */
    private double distance() {
        Player player = Bukkit.getPlayer(owner);
        return player == null || !player.getWorld().equals(mob.getWorld()) ? 0 : player.getLocation().distance(mob.getLocation());
    }
}
```

Points:
- Different start and stop distances; with one number the goal would switch on and off all the time
- A new path every 10 ticks, not on every call: path finding is the expensive part
- `lifetimeTicks` is counted by the entity scheduler, which stops by itself if the golem dies first
- If the plugin can be disabled while golems exist, remove them in `onDisable`

---

## Example 2: Make a vanilla mob harmless, or look up its goals

**Input:**
```
zombies in our tutorial world must not attack players but should still walk around. How do I find out which goals a mob has?
```

**Output — remove one category and print the rest:**

```java
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.logging.Logger;

final class TutorialMobs implements Listener {

    /** Runs for every way a zombie enters the world, so nothing has to be stored. */
    @EventHandler
    public void onAdd(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Zombie zombie && event.getWorld().getName().equals("tutorial")) {
            Bukkit.getMobGoals().removeAllGoals(zombie, GoalType.TARGET);
            zombie.setTarget(null);
        }
    }

    /** One line per goal: its key and its types. */
    static void print(Mob mob, Logger logger) {
        Bukkit.getMobGoals().getAllGoals(mob).forEach(goal ->
                logger.info(goal.getKey().getNamespacedKey() + " " + goal.getTypes()));
    }
}
```

Points:
- Without `TARGET` goals the zombie never picks a target, so its attack goal has nothing to do. Strolling, swimming and looking around still work
- The rule depends only on the world and the type, so no PDC tag is needed
- Another plugin can still call `setTarget(player)`; cancel `EntityTargetLivingEntityEvent` as well if that must not happen
